package com.batchledger.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.batchledger.app.data.local.entity.TransactionEntity
import com.batchledger.app.data.local.relation.ChannelTotal
import com.batchledger.app.data.local.relation.TransactionWithStudent
import kotlinx.coroutines.flow.Flow

private const val TX_WITH_STUDENT =
    "SELECT t.*, COALESCE(s.name, 'Unknown student') AS studentName, COALESCE(s.refCode, '') AS refCode, " +
        "COALESCE(b.batchCode, '') AS batchCode, COALESCE(s.guardianPhone, '') AS guardianPhone " +
        "FROM transactions t LEFT JOIN students s ON s.id = t.studentId LEFT JOIN batches b ON b.id = t.batchId "

@Dao
interface TransactionDao {
    /** ABORT: a second row with the same trxId throws and rolls back the whole booking. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(tx: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replaceAll(txs: List<TransactionEntity>)

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getById(id: String): TransactionEntity?

    @Query(TX_WITH_STUDENT + "WHERE t.id = :id")
    fun observeWithStudent(id: String): Flow<TransactionWithStudent?>

    @Query(TX_WITH_STUDENT + "WHERE t.id = :id")
    suspend fun getWithStudent(id: String): TransactionWithStudent?

    @Query("SELECT EXISTS(SELECT 1 FROM transactions WHERE trxId = :trxId)")
    suspend fun existsTrxId(trxId: String): Boolean

    @Query("SELECT * FROM transactions WHERE trxId = :trxId LIMIT 1")
    suspend fun getByTrxId(trxId: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE studentId = :studentId AND deleted = 0 ORDER BY receivedAt")
    suspend fun getForStudent(studentId: String): List<TransactionEntity>

    @Query("SELECT COALESCE(SUM(amountPaisa), 0) FROM transactions WHERE studentId = :studentId AND voided = 0 AND deleted = 0")
    suspend fun creditForStudent(studentId: String): Long

    @Query(TX_WITH_STUDENT + "WHERE t.deleted = 0 ORDER BY t.receivedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<TransactionWithStudent>>

    @Query(TX_WITH_STUDENT + "WHERE t.deleted = 0 AND t.receivedAt >= :from AND t.receivedAt < :to ORDER BY t.receivedAt")
    suspend fun getBetween(from: Long, to: Long): List<TransactionWithStudent>

    @Query("SELECT COALESCE(SUM(amountPaisa), 0) FROM transactions WHERE voided = 0 AND deleted = 0 AND receivedAt >= :from AND receivedAt < :to")
    fun observeSumBetween(from: Long, to: Long): Flow<Long>

    @Query("SELECT COALESCE(SUM(amountPaisa), 0) FROM transactions WHERE voided = 0 AND deleted = 0 AND receivedAt >= :from AND receivedAt < :to")
    suspend fun sumBetween(from: Long, to: Long): Long

    @Query(
        "SELECT channel, COALESCE(SUM(amountPaisa), 0) AS totalPaisa, COUNT(*) AS count FROM transactions " +
            "WHERE voided = 0 AND deleted = 0 AND receivedAt >= :from AND receivedAt < :to GROUP BY channel ORDER BY totalPaisa DESC",
    )
    suspend fun channelTotals(from: Long, to: Long): List<ChannelTotal>

    @Query("UPDATE transactions SET voided = 1, voidReason = :reason, voidedAt = :at, updatedAt = :at, dirty = 1 WHERE id = :id")
    suspend fun void(id: String, reason: String, at: Long)

    @Query("SELECT * FROM transactions WHERE dirty = 1")
    suspend fun getDirty(): List<TransactionEntity>

    @Query("UPDATE transactions SET dirty = 0 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markClean(id: String, updatedAt: Long)
}
