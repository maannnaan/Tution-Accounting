package com.batchledger.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.batchledger.app.data.local.entity.OutboxMessageEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface OutboxDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: OutboxMessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(messages: List<OutboxMessageEntity>)

    @Query("SELECT * FROM sms_outbox WHERE id = :id")
    suspend fun getById(id: String): OutboxMessageEntity?

    /** Messages the dispatcher should try now: new ones, and failures still within the retry budget. */
    @Query(
        "SELECT * FROM sms_outbox WHERE status = 'QUEUED' OR (status = 'FAILED' AND attempts < :maxAttempts) " +
            "ORDER BY createdAt LIMIT :limit",
    )
    suspend fun getDispatchable(maxAttempts: Int, limit: Int): List<OutboxMessageEntity>

    @Query("SELECT COUNT(*) FROM sms_outbox WHERE status = 'FAILED'")
    fun observeFailedCount(): Flow<Int>

    @Query("SELECT * FROM sms_outbox WHERE status = 'FAILED' ORDER BY updatedAt DESC")
    fun observeFailed(): Flow<List<OutboxMessageEntity>>

    @Query("SELECT * FROM sms_outbox WHERE transactionId = :transactionId ORDER BY createdAt DESC LIMIT 1")
    fun observeLatestForTransaction(transactionId: String): Flow<OutboxMessageEntity?>

    @Query("UPDATE sms_outbox SET status = 'SENT', sentAt = :at, updatedAt = :at, gatewayRef = :gatewayRef, lastError = NULL, attempts = attempts + 1 WHERE id = :id")
    suspend fun markSent(id: String, at: Long, gatewayRef: String?)

    @Query("UPDATE sms_outbox SET status = 'FAILED', lastError = :error, updatedAt = :at, attempts = attempts + 1 WHERE id = :id")
    suspend fun markFailed(id: String, error: String, at: Long)

    @Query("UPDATE sms_outbox SET status = 'QUEUED', attempts = 0, lastError = NULL, updatedAt = :at WHERE id = :id")
    suspend fun requeue(id: String, at: Long)

    @Query("DELETE FROM sms_outbox WHERE transactionId = :transactionId AND status != 'SENT'")
    suspend fun cancelUnsentForTransaction(transactionId: String): Int

    @Query("UPDATE sms_outbox SET status = 'QUEUED', attempts = 0, lastError = NULL, updatedAt = :at WHERE status = 'FAILED'")
    suspend fun requeueAllFailed(at: Long): Int
}
