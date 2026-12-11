package com.batchledger.app.data.repository

import androidx.room.withTransaction
import com.batchledger.app.data.local.AppDatabase
import com.batchledger.app.data.local.dao.BatchDao
import com.batchledger.app.data.local.dao.ExpenseDao
import com.batchledger.app.data.local.dao.FeeRecordDao
import com.batchledger.app.data.local.dao.StudentDao
import com.batchledger.app.data.local.dao.TransactionDao
import com.batchledger.app.data.prefs.SettingsRepository
import com.batchledger.app.data.remote.ApiProvider
import com.batchledger.app.data.remote.BatchLedgerApi
import com.batchledger.app.data.remote.SyncPullResponse
import com.batchledger.app.data.remote.SyncPushRequest
import com.batchledger.app.data.remote.toDto
import com.batchledger.app.data.remote.toEntity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

data class SyncResult(val pushed: Int, val pulled: Int, val warnings: List<String>)

/**
 * Two-phase sync. Push: every dirty row is sent, the server applies it idempotently and acks
 * (id, updatedAt); a row is marked clean only if it has not changed again since. Pull: rows
 * changed on the server since our cursor are merged with last-write-wins, except that a void
 * on a payment always wins, and the server's view of trxId uniqueness is authoritative.
 */
@Singleton
class SyncRepository @Inject constructor(
    private val db: AppDatabase,
    private val batchDao: BatchDao,
    private val studentDao: StudentDao,
    private val feeDao: FeeRecordDao,
    private val txDao: TransactionDao,
    private val expenseDao: ExpenseDao,
    private val settingsRepository: SettingsRepository,
    private val apiProvider: ApiProvider,
) {
    private companion object {
        const val PUSH_CHUNK = 200
    }

    // The periodic worker and a manual "Sync now" must never interleave push/pull.
    private val lock = Mutex()

    suspend fun sync(): SyncResult = lock.withLock {
        val settings = settingsRepository.current()
        val deviceId = settingsRepository.deviceId()
        val api = apiProvider.get(settings, deviceId)
        val warnings = mutableListOf<String>()
        val pushed = push(api, deviceId, warnings)
        val pulled = pull(api, settings.syncCursor.ifBlank { null }, warnings)
        SyncResult(pushed, pulled, warnings)
    }

    private suspend fun push(api: BatchLedgerApi, deviceId: String, warnings: MutableList<String>): Int {
        var total = 0
        // Parents before children so the server can validate references.
        val batches = batchDao.getDirty()
        val students = studentDao.getDirty()
        val fees = feeDao.getDirty()
        val txs = txDao.getDirty()
        val expenses = expenseDao.getDirty()

        suspend fun send(req: SyncPushRequest) {
            val res = api.push(req)
            val acked = res.accepted.associate { it.id to it.updatedAt }
            for ((id, updatedAt) in acked) {
                batchDao.markClean(id, updatedAt)
                studentDao.markClean(id, updatedAt)
                feeDao.markClean(id, updatedAt)
                txDao.markClean(id, updatedAt)
                expenseDao.markClean(id, updatedAt)
            }
            for (c in res.conflicts) {
                if (c.collection == "transactions" && c.keptId != null) {
                    // Same provider trxId was already credited from another device: void ours.
                    val local = txDao.getById(c.id)
                    if (local != null && !local.voided) {
                        txDao.void(c.id, "Duplicate of payment synced from another device", System.currentTimeMillis())
                        warnings += "Payment ${local.receiptNo} was a duplicate (TrxID ${local.trxId}) and was voided"
                    }
                } else {
                    warnings += "${c.collection}/${c.id}: ${c.reason}"
                }
            }
            total += acked.size
        }

        batches.chunked(PUSH_CHUNK).forEach { send(SyncPushRequest(deviceId, batches = it.map { b -> b.toDto() })) }
        students.chunked(PUSH_CHUNK).forEach { send(SyncPushRequest(deviceId, students = it.map { s -> s.toDto() })) }
        fees.chunked(PUSH_CHUNK).forEach { send(SyncPushRequest(deviceId, feeRecords = it.map { f -> f.toDto() })) }
        txs.chunked(PUSH_CHUNK).forEach { send(SyncPushRequest(deviceId, transactions = it.map { t -> t.toDto() })) }
        expenses.chunked(PUSH_CHUNK).forEach { send(SyncPushRequest(deviceId, expenses = it.map { e -> e.toDto() })) }
        return total
    }

    private suspend fun pull(api: BatchLedgerApi, startCursor: String?, warnings: MutableList<String>): Int {
        var cursor = startCursor
        var total = 0
        do {
            val page = api.pull(cursor)
            db.withTransaction { total += apply(page, warnings) }
            cursor = page.nextCursor
            settingsRepository.setSyncState(page.nextCursor, System.currentTimeMillis())
        } while (page.hasMore)
        return total
    }

    private suspend fun apply(page: SyncPullResponse, warnings: MutableList<String>): Int {
        var n = 0
        for (dto in page.batches) {
            val local = batchDao.getById(dto.id)
            if (local != null && local.dirty && local.updatedAt > dto.updatedAt) continue
            val clash = batchDao.getByCode(dto.batchCode)
            if (clash != null && clash.id != dto.id) {
                warnings += "Batch code ${dto.batchCode} exists on two devices; kept this phone's copy"
                continue
            }
            batchDao.upsert(dto.toEntity()); n++
        }
        for (dto in page.students) {
            val local = studentDao.getById(dto.id)
            if (local != null && local.dirty && local.updatedAt > dto.updatedAt) continue
            val clash = studentDao.getByRefCode(dto.refCode)
            if (clash != null && clash.id != dto.id) {
                warnings += "Ref code ${dto.refCode} is used by two students; kept this phone's copy"
                continue
            }
            studentDao.upsert(dto.toEntity()); n++
        }
        for (dto in page.feeRecords) {
            val local = feeDao.getById(dto.id)
            if (local != null && local.dirty && local.updatedAt > dto.updatedAt) continue
            feeDao.upsert(dto.toEntity()); n++
        }
        for (dto in page.transactions) {
            val local = txDao.getById(dto.id)
            val remote = dto.toEntity()
            val merged = when {
                local == null -> remote
                // A void is irreversible: if either side voided, the merged row is voided.
                local.dirty && local.updatedAt > remote.updatedAt -> continue
                else -> remote.copy(
                    voided = remote.voided || local.voided,
                    voidReason = remote.voidReason ?: local.voidReason,
                    voidedAt = remote.voidedAt ?: local.voidedAt,
                    smsMessageId = local.smsMessageId,
                )
            }
            val trx = merged.trxId
            if (trx != null) {
                val holder = txDao.getByTrxId(trx)
                if (holder != null && holder.id != merged.id) {
                    // The server already decided which booking owns this trxId; release ours.
                    txDao.replaceAll(listOf(holder.copy(trxId = "$trx#DUP-${holder.id.take(6)}", voided = true,
                        voidReason = "Duplicate of payment synced from another device", voidedAt = System.currentTimeMillis())))
                    warnings += "Duplicate TrxID $trx resolved in favour of the synced payment"
                }
            }
            txDao.replaceAll(listOf(merged)); n++
        }
        for (dto in page.expenses) {
            val local = expenseDao.getById(dto.id)
            if (local != null && local.dirty && local.updatedAt > dto.updatedAt) continue
            expenseDao.upsert(dto.toEntity(local?.receiptPhotoPath)); n++
        }
        return n
    }
}
