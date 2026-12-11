package com.batchledger.app.data.repository

import androidx.room.withTransaction
import com.batchledger.app.core.Ids
import com.batchledger.app.core.Money
import com.batchledger.app.core.Periods
import com.batchledger.app.core.Phone
import com.batchledger.app.data.local.AppDatabase
import com.batchledger.app.data.local.dao.BatchDao
import com.batchledger.app.data.local.dao.FeeRecordDao
import com.batchledger.app.data.local.dao.MetaDao
import com.batchledger.app.data.local.dao.OutboxDao
import com.batchledger.app.data.local.dao.StudentDao
import com.batchledger.app.data.local.dao.TransactionDao
import com.batchledger.app.data.local.entity.BatchEntity
import com.batchledger.app.data.local.entity.FeeRecordEntity
import com.batchledger.app.data.local.entity.MetaEntity
import com.batchledger.app.data.local.entity.OutboxMessageEntity
import com.batchledger.app.data.local.entity.StudentEntity
import com.batchledger.app.data.local.entity.TransactionEntity
import com.batchledger.app.data.prefs.SettingsRepository
import com.batchledger.app.domain.engine.AccrualInput
import com.batchledger.app.domain.engine.FeeAccrualPlanner
import com.batchledger.app.domain.engine.FeeAllocator
import com.batchledger.app.domain.engine.PaymentPreview
import com.batchledger.app.domain.model.FeeKind
import com.batchledger.app.domain.model.FeeModel
import com.batchledger.app.domain.model.MessageKind
import com.batchledger.app.domain.model.PaymentChannel
import com.batchledger.app.domain.model.Verification
import com.batchledger.app.work.WorkScheduler
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

data class PaymentRequest(
    val studentId: String,
    val amountPaisa: Long,
    val channel: PaymentChannel,
    val verification: Verification,
    val trxId: String? = null,
    val senderPhone: String? = null,
    val rawSms: String? = null,
    val smsMessageId: String? = null,
    val receivedAt: Long = System.currentTimeMillis(),
    val note: String = "",
    val sendConfirmation: Boolean = true,
    /** Seconds to hold the confirmation SMS, giving the teacher an "Undo" window. */
    val dispatchDelaySeconds: Long = 0,
)

class DuplicateTransactionException(trxId: String) : IllegalStateException("Transaction $trxId is already recorded")

/**
 * The ledger's write side. Every money movement goes through here inside a Room transaction,
 * so a payment, its receipt number and its confirmation message are written together or not at all.
 */
@Singleton
class AccountingRepository @Inject constructor(
    private val db: AppDatabase,
    private val batchDao: BatchDao,
    private val studentDao: StudentDao,
    private val feeDao: FeeRecordDao,
    private val txDao: TransactionDao,
    private val metaDao: MetaDao,
    private val outboxDao: OutboxDao,
    private val settingsRepository: SettingsRepository,
    private val scheduler: WorkScheduler,
) {

    // ---------------------------------------------------------------- accrual

    /** Creates every missing charge up to [upTo] for every student. Safe to run any number of times. */
    suspend fun accrueAll(upTo: YearMonth = Periods.current()): Int {
        val batches = batchDao.getAll().associateBy { it.id }
        var created = 0
        db.withTransaction {
            for (student in studentDao.getAllLive()) {
                val batch = batches[student.batchId] ?: continue
                created += accrue(student, batch, upTo)
            }
        }
        return created
    }

    suspend fun accrueStudent(studentId: String, upTo: YearMonth = Periods.current()): Int {
        val student = studentDao.getById(studentId) ?: return 0
        val batch = batchDao.getById(student.batchId) ?: return 0
        return accrue(student, batch, upTo)
    }

    private suspend fun accrue(student: StudentEntity, batch: BatchEntity, upTo: YearMonth): Int {
        if (student.deleted || batch.deleted) return 0
        val input = AccrualInput(
            studentId = student.id,
            batchId = batch.id,
            admissionDate = student.admissionDate,
            leftDate = student.leftDate,
            customDiscountPaisa = student.customDiscountPaisa,
            feeModel = batch.feeModel,
            defaultFeePaisa = batch.defaultFeePaisa,
            sessionStart = runCatching { Periods.parse(batch.sessionStart) }.getOrElse { YearMonth.from(student.admissionDate) },
        )
        val now = System.currentTimeMillis()
        val rows = FeeAccrualPlanner.plan(input, upTo).map {
            FeeRecordEntity(
                id = it.id, studentId = it.studentId, batchId = it.batchId, period = it.period, kind = it.kind,
                title = it.title, grossPaisa = it.grossPaisa, discountPaisa = it.discountPaisa,
                accruedAt = it.accruedAt, createdAt = now, updatedAt = now,
            )
        }
        if (rows.isEmpty()) return 0
        return feeDao.insertIgnore(rows).count { it != -1L }
    }

    // ---------------------------------------------------------------- payments

    fun observeTransaction(id: String) = txDao.observeWithStudent(id)
    suspend fun getTransaction(id: String) = txDao.getWithStudent(id)

    suspend fun previewPayment(studentId: String, amountPaisa: Long): PaymentPreview {
        val fees = feeDao.getForStudent(studentId).map { it.toCharge() }
        val credit = txDao.creditForStudent(studentId)
        return FeeAllocator.preview(fees, credit, amountPaisa)
    }

    /**
     * Books a payment: FIFO preview → receipt number → transaction row → confirmation SMS in the
     * outbox, all in one database transaction. Throws [DuplicateTransactionException] when the
     * provider trxId was already credited.
     */
    suspend fun recordPayment(req: PaymentRequest): TransactionEntity {
        require(req.amountPaisa > 0) { "Amount must be more than zero" }
        val settings = settingsRepository.current()
        val tx = db.withTransaction {
            val student = studentDao.getById(req.studentId)?.takeUnless { it.deleted }
                ?: error("Student not found")
            val batch = batchDao.getById(student.batchId)
            if (batch != null) accrue(student, batch, Periods.current())

            val trxId = req.trxId?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
            if (trxId != null && txDao.existsTrxId(trxId)) throw DuplicateTransactionException(trxId)

            val fees = feeDao.getForStudent(student.id).map { it.toCharge() }
            val credit = txDao.creditForStudent(student.id)
            val preview = FeeAllocator.preview(fees, credit, req.amountPaisa)
            val now = System.currentTimeMillis()
            val entity = TransactionEntity(
                id = Ids.new(),
                studentId = student.id,
                batchId = student.batchId,
                amountPaisa = req.amountPaisa,
                channel = req.channel,
                verification = req.verification,
                trxId = trxId,
                senderPhone = Phone.normalize(req.senderPhone) ?: req.senderPhone,
                rawSms = req.rawSms,
                smsMessageId = req.smsMessageId,
                receiptNo = nextReceiptNo(req.receivedAt),
                receivedAt = req.receivedAt,
                note = req.note.trim(),
                balanceAfterPaisa = fees.sumOf { it.netPaisa } - (credit + req.amountPaisa),
                allocationSummary = summarize(preview),
                createdAt = now,
                updatedAt = now,
            )
            txDao.insert(entity)

            if (req.sendConfirmation && settings.autoConfirm && Phone.isValid(student.guardianPhone)) {
                outboxDao.insert(
                    OutboxMessageEntity(
                        id = Ids.new(),
                        kind = MessageKind.PAYMENT_CONFIRMATION,
                        toPhone = Phone.normalize(student.guardianPhone)!!,
                        body = MessageFactory.confirmation(settings, student, batch, entity),
                        studentId = student.id,
                        transactionId = entity.id,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
            }
            entity
        }
        scheduler.dispatchOutbox(req.dispatchDelaySeconds)
        scheduler.requestSync()
        return tx
    }

    private fun summarize(preview: PaymentPreview): String {
        val parts = preview.lines.map { line ->
            val label = if (line.charge.kind == FeeKind.MONTHLY || line.charge.kind == FeeKind.PER_CLASS) {
                Periods.label(line.charge.period)
            } else {
                line.charge.title
            }
            label + " " + Money.format(line.appliedPaisa) + if (line.clears) "" else " (part)"
        }.toMutableList()
        if (preview.toAdvancePaisa > 0) parts += "Advance " + Money.format(preview.toAdvancePaisa)
        return parts.joinToString(" · ")
    }

    /** R2612-0007: per-month sequence, incremented atomically with the payment it numbers. */
    private suspend fun nextReceiptNo(at: Long): String {
        val ym = YearMonth.from(Periods.toDate(at))
        val prefix = "R" + "%02d%02d".format(ym.year % 100, ym.monthValue)
        val key = "receipt_seq_$prefix"
        val next = (metaDao.get(key)?.toIntOrNull() ?: 0) + 1
        metaDao.put(MetaEntity(key, next.toString()))
        return "$prefix-${next.toString().padStart(4, '0')}"
    }

    /** Payments are never deleted: a void keeps the audit trail and releases the amount. */
    suspend fun voidPayment(transactionId: String, reason: String) {
        val tx = txDao.getById(transactionId) ?: return
        if (tx.voided) return
        txDao.void(transactionId, reason.trim().ifEmpty { "Voided" }, System.currentTimeMillis())
        scheduler.requestSync()
    }

    // ---------------------------------------------------------------- charges

    suspend fun waive(feeId: String, waiverPaisa: Long, reason: String) {
        val fee = feeDao.getById(feeId) ?: return
        val max = (fee.grossPaisa - fee.discountPaisa).coerceAtLeast(0)
        val now = System.currentTimeMillis()
        feeDao.upsert(
            fee.copy(
                waiverPaisa = waiverPaisa.coerceIn(0, max),
                waiverReason = reason.trim().ifEmpty { null },
                waivedAt = if (waiverPaisa > 0) now else null,
                updatedAt = now,
                dirty = true,
            ),
        )
        scheduler.requestSync()
    }

    /** One-off charge such as an exam fee, book fee or admission fee. */
    suspend fun addCharge(studentId: String, title: String, amountPaisa: Long, period: YearMonth) {
        require(amountPaisa > 0) { "Amount must be more than zero" }
        val student = studentDao.getById(studentId) ?: return
        val now = System.currentTimeMillis()
        feeDao.upsert(
            FeeRecordEntity(
                id = Ids.new(),
                studentId = studentId,
                batchId = student.batchId,
                period = Periods.key(period),
                kind = FeeKind.OTHER,
                title = title.trim().ifEmpty { "Other charge" },
                grossPaisa = amountPaisa,
                accruedAt = now,
                createdAt = now,
                updatedAt = now,
            ),
        )
        scheduler.requestSync()
    }

    /** Soft-deletes a charge. Accrual will not recreate it because its id stays taken. */
    suspend fun deleteCharge(feeId: String) {
        val fee = feeDao.getById(feeId) ?: return
        feeDao.upsert(fee.copy(deleted = true, updatedAt = System.currentTimeMillis(), dirty = true))
        scheduler.requestSync()
    }

    /** PER_CLASS batches: one more class held on [date] → one more class fee for each active student. */
    suspend fun logClass(batchId: String, date: LocalDate = Periods.today(), delta: Int = 1): Int {
        val batch = batchDao.getById(batchId) ?: return 0
        if (batch.feeModel != FeeModel.PER_CLASS) return 0
        val ym = YearMonth.from(date)
        val key = Periods.key(ym)
        val now = System.currentTimeMillis()
        var touched = 0
        db.withTransaction {
            for (s in studentDao.getForBatch(batchId)) {
                if (s.leftDate != null && s.leftDate < date) continue
                if (s.admissionDate > date) continue
                val id = FeeAccrualPlanner.perClassId(s.id, key)
                val existing = feeDao.getById(id)
                val count = ((existing?.classCount ?: 0) + delta).coerceAtLeast(0)
                val gross = batch.defaultFeePaisa * count
                feeDao.upsert(
                    (existing ?: FeeRecordEntity(
                        id = id, studentId = s.id, batchId = batchId, period = key, kind = FeeKind.PER_CLASS,
                        title = "", grossPaisa = 0, accruedAt = Periods.startOfDayMillis(date), createdAt = now, updatedAt = now,
                    )).copy(
                        title = "Classes · ${Periods.label(ym)} ($count)",
                        classCount = count,
                        grossPaisa = gross,
                        discountPaisa = minOf(s.customDiscountPaisa, gross),
                        updatedAt = now,
                        dirty = true,
                    ),
                )
                touched++
            }
        }
        scheduler.requestSync()
        return touched
    }
}
