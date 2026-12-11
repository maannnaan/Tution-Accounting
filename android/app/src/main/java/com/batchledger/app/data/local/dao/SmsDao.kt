package com.batchledger.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.batchledger.app.data.local.entity.SmsMessageEntity
import com.batchledger.app.domain.model.SmsStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface SmsDao {
    /** Returns -1 when the trxId (or body hash) was already seen: the idempotency gate. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(sms: SmsMessageEntity): Long

    @Update
    suspend fun update(sms: SmsMessageEntity)

    @Query("SELECT * FROM sms_inbox WHERE id = :id")
    suspend fun getById(id: String): SmsMessageEntity?

    @Query("SELECT * FROM sms_inbox WHERE id = :id")
    fun observeById(id: String): Flow<SmsMessageEntity?>

    @Query("SELECT EXISTS(SELECT 1 FROM sms_inbox WHERE trxId = :trxId)")
    suspend fun existsTrxId(trxId: String): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM sms_inbox WHERE bodyHash = :hash)")
    suspend fun existsHash(hash: String): Boolean

    @Query("SELECT * FROM sms_inbox WHERE status IN (:statuses) ORDER BY receivedAt DESC")
    fun observeByStatus(statuses: List<SmsStatus>): Flow<List<SmsMessageEntity>>

    @Query("SELECT * FROM sms_inbox ORDER BY receivedAt DESC LIMIT :limit")
    fun observeAll(limit: Int): Flow<List<SmsMessageEntity>>

    @Query("SELECT COUNT(*) FROM sms_inbox WHERE status IN ('UNMATCHED', 'PARSE_FAILED')")
    fun observeNeedsReviewCount(): Flow<Int>
}
