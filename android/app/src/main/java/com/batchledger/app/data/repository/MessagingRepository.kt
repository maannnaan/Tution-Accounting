package com.batchledger.app.data.repository

import com.batchledger.app.core.Ids
import com.batchledger.app.core.Phone
import com.batchledger.app.data.local.dao.BatchDao
import com.batchledger.app.data.local.dao.OutboxDao
import com.batchledger.app.data.local.dao.StudentDao
import com.batchledger.app.data.local.dao.TransactionDao
import com.batchledger.app.data.local.entity.OutboxMessageEntity
import com.batchledger.app.data.prefs.SettingsRepository
import com.batchledger.app.data.remote.ApiProvider
import com.batchledger.app.data.remote.SmsBulkRequest
import com.batchledger.app.data.remote.SmsMessageDto
import com.batchledger.app.data.remote.SmsSendRequest
import com.batchledger.app.data.remote.SmsSendResponse
import com.batchledger.app.domain.model.MessageKind
import com.batchledger.app.domain.model.OutboxStatus
import com.batchledger.app.work.WorkScheduler
import kotlinx.coroutines.flow.Flow
import retrofit2.HttpException
import java.io.IOException
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

data class DispatchReport(val sent: Int, val failed: Int, val shouldRetry: Boolean)

data class ReminderTarget(val studentId: String, val duePaisa: Long)

@Singleton
class MessagingRepository @Inject constructor(
    private val outboxDao: OutboxDao,
    private val txDao: TransactionDao,
    private val studentDao: StudentDao,
    private val batchDao: BatchDao,
    private val settingsRepository: SettingsRepository,
    private val apiProvider: ApiProvider,
    private val scheduler: WorkScheduler,
) {
    companion object {
        const val MAX_AUTO_ATTEMPTS = 5
        private const val CHUNK = 50
    }

    fun observeLatestForTransaction(transactionId: String): Flow<OutboxMessageEntity?> =
        outboxDao.observeLatestForTransaction(transactionId)

    fun observeFailedCount(): Flow<Int> = outboxDao.observeFailedCount()
    fun observeFailed(): Flow<List<OutboxMessageEntity>> = outboxDao.observeFailed()

    /** "Resend Confirmation": re-queue the last message, or build one if none was ever queued. */
    suspend fun resendConfirmation(transactionId: String) {
        val now = System.currentTimeMillis()
        val existing = outboxDao.getDispatchable(Int.MAX_VALUE, Int.MAX_VALUE).firstOrNull { it.transactionId == transactionId }
        if (existing != null) {
            outboxDao.requeue(existing.id, now)
        } else {
            val row = txDao.getWithStudent(transactionId) ?: return
            val student = studentDao.getById(row.tx.studentId) ?: return
            val phone = Phone.normalize(student.guardianPhone) ?: error("Guardian phone number is not valid")
            val settings = settingsRepository.current()
            outboxDao.insert(
                OutboxMessageEntity(
                    id = Ids.new(), kind = MessageKind.PAYMENT_CONFIRMATION, toPhone = phone,
                    body = MessageFactory.confirmation(settings, student, batchDao.getById(student.batchId), row.tx),
                    studentId = student.id, transactionId = transactionId, createdAt = now, updatedAt = now,
                ),
            )
        }
        scheduler.dispatchOutbox()
    }

    suspend fun retryAllFailed(): Int {
        val n = outboxDao.requeueAllFailed(System.currentTimeMillis())
        scheduler.dispatchOutbox()
        return n
    }

    suspend fun queueReminders(targets: List<ReminderTarget>, through: YearMonth): Int {
        val settings = settingsRepository.current()
        val now = System.currentTimeMillis()
        val batches = batchDao.getAll().associateBy { it.id }
        val rows = targets.mapNotNull { t ->
            val student = studentDao.getById(t.studentId) ?: return@mapNotNull null
            val phone = Phone.normalize(student.guardianPhone) ?: return@mapNotNull null
            if (t.duePaisa <= 0) return@mapNotNull null
            OutboxMessageEntity(
                id = Ids.new(), kind = MessageKind.DUE_REMINDER, toPhone = phone,
                body = MessageFactory.reminder(settings, student, batches[student.batchId], t.duePaisa, through),
                studentId = student.id, createdAt = now, updatedAt = now,
            )
        }
        outboxDao.insertAll(rows)
        scheduler.dispatchOutbox()
        return rows.size
    }

    /** Renders the reminder text without queueing (preview / WhatsApp share). */
    suspend fun renderReminder(studentId: String, duePaisa: Long, through: YearMonth): String {
        val student = studentDao.getById(studentId) ?: return ""
        return MessageFactory.reminder(settingsRepository.current(), student, batchDao.getById(student.batchId), duePaisa, through)
    }

    suspend fun renderInstructions(studentId: String): String {
        val student = studentDao.getById(studentId) ?: return ""
        return MessageFactory.instructions(settingsRepository.current(), student, batchDao.getById(student.batchId))
    }

    suspend fun queueInstructions(studentId: String): Boolean {
        val student = studentDao.getById(studentId) ?: return false
        val phone = Phone.normalize(student.guardianPhone) ?: return false
        val now = System.currentTimeMillis()
        outboxDao.insert(
            OutboxMessageEntity(
                id = Ids.new(), kind = MessageKind.PAYMENT_INSTRUCTIONS, toPhone = phone,
                body = renderInstructions(studentId), studentId = studentId, createdAt = now, updatedAt = now,
            ),
        )
        scheduler.dispatchOutbox()
        return true
    }

    /**
     * Sends everything dispatchable through the backend. Each outbox id doubles as the
     * idempotency key, so a retry after a timeout can never text a guardian twice.
     */
    suspend fun dispatchPending(): DispatchReport {
        val pending = outboxDao.getDispatchable(MAX_AUTO_ATTEMPTS, 200).filter { it.status != OutboxStatus.SENT }
        if (pending.isEmpty()) return DispatchReport(0, 0, false)
        val settings = settingsRepository.current()
        val now = System.currentTimeMillis()
        if (!settings.backendConfigured) {
            pending.forEach { outboxDao.markFailed(it.id, "SMS gateway not set up (Settings → Cloud & SMS)", now) }
            return DispatchReport(0, pending.size, false)
        }
        val api = apiProvider.get(settings, settingsRepository.deviceId())
        var sent = 0
        var failed = 0
        var retry = false
        val (reminders, direct) = pending.partition { it.kind == MessageKind.DUE_REMINDER }

        suspend fun handle(chunk: List<OutboxMessageEntity>, call: suspend (List<SmsMessageDto>) -> SmsSendResponse) {
            val dtos = chunk.map { SmsMessageDto(it.id, Phone.toInternational(it.toPhone) ?: it.toPhone, it.body, it.kind.name) }
            try {
                val results = call(dtos).results.associateBy { it.id }
                val at = System.currentTimeMillis()
                for (m in chunk) {
                    val r = results[m.id]
                    if (r != null && r.status.equals("SENT", ignoreCase = true)) {
                        outboxDao.markSent(m.id, at, r.gatewayRef); sent++
                    } else {
                        outboxDao.markFailed(m.id, r?.error ?: "No result returned by server", at); failed++
                    }
                }
            } catch (e: IOException) {
                val at = System.currentTimeMillis()
                chunk.forEach { outboxDao.markFailed(it.id, "Network error: ${e.message ?: "unreachable"}", at) }
                failed += chunk.size; retry = true
            } catch (e: HttpException) {
                val at = System.currentTimeMillis()
                val msg = if (e.code() == 401 || e.code() == 403) "Server rejected the API key" else "Server error ${e.code()}"
                chunk.forEach { outboxDao.markFailed(it.id, msg, at) }
                failed += chunk.size; retry = retry || e.code() >= 500 || e.code() == 429
            }
        }

        direct.chunked(CHUNK).forEach { chunk -> handle(chunk) { api.sendSms(SmsSendRequest(it)) } }
        reminders.chunked(CHUNK).forEach { chunk ->
            handle(chunk) { api.sendBulk(SmsBulkRequest(campaignId = "reminder-" + chunk.first().createdAt, messages = it)) }
        }
        return DispatchReport(sent, failed, retry)
    }
}
