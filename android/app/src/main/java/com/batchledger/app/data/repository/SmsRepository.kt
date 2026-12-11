package com.batchledger.app.data.repository

import androidx.room.withTransaction
import com.batchledger.app.core.Hashing
import com.batchledger.app.core.Ids
import com.batchledger.app.data.local.AppDatabase
import com.batchledger.app.data.local.dao.BatchDao
import com.batchledger.app.data.local.dao.OutboxDao
import com.batchledger.app.data.local.dao.SmsDao
import com.batchledger.app.data.local.dao.StudentDao
import com.batchledger.app.data.local.dao.TransactionDao
import com.batchledger.app.data.local.entity.SmsMessageEntity
import com.batchledger.app.data.local.entity.TransactionEntity
import com.batchledger.app.domain.model.MobileProvider
import com.batchledger.app.domain.model.PaymentChannel
import com.batchledger.app.domain.model.SmsStatus
import com.batchledger.app.domain.model.Verification
import com.batchledger.app.domain.sms.MatchCandidate
import com.batchledger.app.domain.sms.MatchSuggestion
import com.batchledger.app.domain.sms.MobileMoneyParser
import com.batchledger.app.domain.sms.ParseResult
import com.batchledger.app.domain.sms.RefCodeMatcher
import com.batchledger.app.domain.sms.RefMatch
import com.batchledger.app.domain.sms.SmartMatcher
import com.batchledger.app.domain.sms.StudentKey
import com.batchledger.app.work.WorkScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SmsOutcome {
    data class AutoVerified(val tx: TransactionEntity, val studentName: String, val refCode: String) : SmsOutcome
    data class Quarantined(val smsId: String, val provider: MobileProvider, val amountPaisa: Long, val reason: String) : SmsOutcome
    data class NeedsReview(val smsId: String, val reason: String) : SmsOutcome
    data object Duplicate : SmsOutcome
    data class Ignored(val reason: String) : SmsOutcome
}

/** Confirmation SMS are only sent for payments this recent; backfilled old SMS are booked silently. */
private const val CONFIRMATION_WINDOW_MS = 48L * 60 * 60 * 1000

/** Confirmation for a hand-assigned payment waits this long so "Undo" can cancel it. */
private const val UNDO_WINDOW_SECONDS = 12L

@Singleton
class SmsRepository @Inject constructor(
    private val db: AppDatabase,
    private val smsDao: SmsDao,
    private val studentDao: StudentDao,
    private val batchDao: BatchDao,
    private val txDao: TransactionDao,
    private val outboxDao: OutboxDao,
    private val accounting: AccountingRepository,
    private val scheduler: WorkScheduler,
) {
    /** Serialises SMS processing so two parts of a burst never race on the same trxId. */
    private val mutex = Mutex()

    fun observeNeedsReview(): Flow<List<SmsMessageEntity>> =
        smsDao.observeByStatus(listOf(SmsStatus.UNMATCHED, SmsStatus.PARSE_FAILED))

    fun observeAll(limit: Int = 300): Flow<List<SmsMessageEntity>> = smsDao.observeAll(limit)
    fun observeNeedsReviewCount(): Flow<Int> = smsDao.observeNeedsReviewCount()
    fun observe(id: String): Flow<SmsMessageEntity?> = smsDao.observeById(id)

    /**
     * The 3-step pipeline: (1) idempotency on trxId, (2) reference normalisation and match,
     * (3) auto-verify and credit FIFO, or quarantine for one-tap review.
     *
     * @param trusted false for text pasted by the user; such payments always wait for a tap.
     */
    suspend fun processIncoming(sender: String, body: String, receivedAt: Long, trusted: Boolean): SmsOutcome = mutex.withLock {
        val parsed = MobileMoneyParser.parse(sender, body)
        val hash = Hashing.sha256(sender.trim().lowercase() + "|" + body.trim())
        val now = System.currentTimeMillis()

        when (parsed) {
            is ParseResult.NotIncoming -> SmsOutcome.Ignored(parsed.reason)

            is ParseResult.Incomplete -> {
                if (parsed.trxId != null && (txDao.existsTrxId(parsed.trxId) || smsDao.existsTrxId(parsed.trxId))) {
                    return@withLock SmsOutcome.Duplicate
                }
                val id = Ids.new()
                val row = SmsMessageEntity(
                    id = id, provider = parsed.provider, sender = sender, body = body, bodyHash = hash,
                    receivedAt = receivedAt, amountPaisa = parsed.amountPaisa, trxId = parsed.trxId,
                    senderPhone = parsed.senderPhone, rawRef = parsed.rawRef, normalizedRef = null,
                    status = SmsStatus.PARSE_FAILED, note = parsed.reason, trustedSource = trusted, processedAt = now,
                )
                if (smsDao.insertIgnore(row) == -1L) SmsOutcome.Duplicate else SmsOutcome.NeedsReview(id, parsed.reason)
            }

            is ParseResult.Payment -> {
                // Step 1: idempotency. The unique index on trxId is the real guarantee; this is the fast path.
                if (txDao.existsTrxId(parsed.trxId) || smsDao.existsTrxId(parsed.trxId)) {
                    return@withLock SmsOutcome.Duplicate
                }

                // Step 2: normalise the reference and look for exactly one student.
                val match = buildMatcher().match(parsed.rawRef)
                val normalized = when (match) {
                    is RefMatch.Exact -> match.normalizedRef
                    is RefMatch.Ambiguous -> match.normalizedRef
                    is RefMatch.None -> match.normalizedRef
                }
                val smsId = Ids.new()
                val base = SmsMessageEntity(
                    id = smsId, provider = parsed.provider, sender = sender, body = body, bodyHash = hash,
                    receivedAt = receivedAt, amountPaisa = parsed.amountPaisa, trxId = parsed.trxId,
                    senderPhone = parsed.senderPhone, rawRef = parsed.rawRef, normalizedRef = normalized,
                    status = SmsStatus.UNMATCHED, trustedSource = trusted, processedAt = now,
                )

                // Step 3a: auto-verify.
                if (match is RefMatch.Exact && trusted) {
                    val outcome = db.withTransaction {
                        if (smsDao.insertIgnore(base.copy(status = SmsStatus.AUTO_VERIFIED, studentId = match.studentId)) == -1L) {
                            return@withTransaction SmsOutcome.Duplicate
                        }
                        val tx = accounting.recordPayment(
                            PaymentRequest(
                                studentId = match.studentId,
                                amountPaisa = parsed.amountPaisa,
                                channel = parsed.provider.toChannel(),
                                verification = Verification.AUTO_VERIFIED,
                                trxId = parsed.trxId,
                                senderPhone = parsed.senderPhone,
                                rawSms = body,
                                smsMessageId = smsId,
                                receivedAt = receivedAt,
                                sendConfirmation = now - receivedAt <= CONFIRMATION_WINDOW_MS,
                            ),
                        )
                        smsDao.update(base.copy(status = SmsStatus.AUTO_VERIFIED, studentId = match.studentId, transactionId = tx.id))
                        val student = studentDao.getById(match.studentId)
                        SmsOutcome.AutoVerified(tx, student?.name.orEmpty(), student?.refCode.orEmpty())
                    }
                    scheduler.dispatchOutbox() // after commit, so the worker sees the queued confirmation
                    return@withLock outcome
                }

                // Step 3b: quarantine with a reason the teacher can read.
                val reason = when {
                    !trusted -> "Pasted message: confirm the student before crediting"
                    match is RefMatch.Ambiguous -> "Reference \"${parsed.rawRef}\" fits more than one student"
                    parsed.rawRef.isNullOrBlank() -> "No reference written"
                    else -> "Reference \"${parsed.rawRef}\" did not match any student"
                }
                if (smsDao.insertIgnore(base.copy(note = reason)) == -1L) {
                    SmsOutcome.Duplicate
                } else {
                    SmsOutcome.Quarantined(smsId, parsed.provider, parsed.amountPaisa, reason)
                }
            }
        }
    }

    private suspend fun buildMatcher(): RefCodeMatcher {
        val batches = batchDao.getAll().associateBy { it.id }
        val keys = studentDao.getAllLive().mapNotNull { s ->
            val batch = batches[s.batchId] ?: return@mapNotNull null
            StudentKey(s.id, s.refCode, batch.batchCode, s.rollNumber)
        }
        return RefCodeMatcher(keys)
    }

    /** Ranked one-tap suggestions for an unmatched payment. */
    suspend fun suggestionsFor(sms: SmsMessageEntity): List<MatchSuggestion> {
        val candidates = studentDao.getAllBalances().map { row ->
            MatchCandidate(
                studentId = row.student.id,
                name = row.student.name,
                refCode = row.student.refCode,
                batchCode = row.batchCode,
                roll = row.student.rollNumber,
                guardianPhone = row.student.guardianPhone,
                studentPhone = row.student.studentPhone,
                duePaisa = row.balancePaisa.coerceAtLeast(0),
                monthlyFeePaisa = (row.batchFeePaisa - row.student.customDiscountPaisa).coerceAtLeast(0),
            )
        }
        return SmartMatcher.suggest(sms.amountPaisa, sms.senderPhone, sms.rawRef, candidates)
    }

    /** Credits a quarantined SMS to the chosen student (one tap from the queue). */
    suspend fun assign(smsId: String, studentId: String, amountOverridePaisa: Long? = null): TransactionEntity {
        val tx = mutex.withLock {
            db.withTransaction {
                val sms = smsDao.getById(smsId) ?: error("Message not found")
                check(sms.status == SmsStatus.UNMATCHED || sms.status == SmsStatus.PARSE_FAILED) { "Already handled" }
                val amount = amountOverridePaisa ?: sms.amountPaisa ?: error("Enter the amount")
                val tx = accounting.recordPayment(
                    PaymentRequest(
                        studentId = studentId,
                        amountPaisa = amount,
                        channel = sms.provider?.toChannel() ?: PaymentChannel.OTHER,
                        verification = Verification.MANUALLY_MATCHED,
                        trxId = sms.trxId,
                        senderPhone = sms.senderPhone,
                        rawSms = sms.body,
                        smsMessageId = sms.id,
                        receivedAt = sms.receivedAt,
                        sendConfirmation = System.currentTimeMillis() - sms.receivedAt <= CONFIRMATION_WINDOW_MS,
                        dispatchDelaySeconds = UNDO_WINDOW_SECONDS,
                    ),
                )
                smsDao.update(sms.copy(status = SmsStatus.MANUALLY_ASSIGNED, studentId = studentId, transactionId = tx.id))
                tx
            }
        }
        return tx
    }

    /** Reverses a one-tap assignment: voids the payment (keeping the audit trail), frees the TrxID, re-queues the SMS. */
    suspend fun undoAssign(smsId: String) = mutex.withLock {
        db.withTransaction {
            val sms = smsDao.getById(smsId) ?: return@withTransaction
            val txId = sms.transactionId ?: return@withTransaction
            val tx = txDao.getById(txId) ?: return@withTransaction
            val now = System.currentTimeMillis()
            outboxDao.cancelUnsentForTransaction(txId)
            txDao.replaceAll(
                listOf(
                    tx.copy(
                        trxId = tx.trxId?.let { "$it#UNDO-${tx.id.take(6)}" },
                        voided = true, voidReason = "Assignment undone", voidedAt = now, updatedAt = now, dirty = true,
                    ),
                ),
            )
            smsDao.update(
                sms.copy(
                    status = if (sms.trxId == null || sms.amountPaisa == null) SmsStatus.PARSE_FAILED else SmsStatus.UNMATCHED,
                    studentId = null, transactionId = null,
                ),
            )
        }
        scheduler.requestSync()
    }

    suspend fun dismiss(smsId: String, note: String) {
        val sms = smsDao.getById(smsId) ?: return
        smsDao.update(sms.copy(status = SmsStatus.DISMISSED, note = note.ifBlank { "Dismissed" }))
    }

    suspend fun restore(smsId: String) {
        val sms = smsDao.getById(smsId) ?: return
        if (sms.status == SmsStatus.DISMISSED) {
            smsDao.update(sms.copy(status = if (sms.trxId == null || sms.amountPaisa == null) SmsStatus.PARSE_FAILED else SmsStatus.UNMATCHED))
        }
    }
}
