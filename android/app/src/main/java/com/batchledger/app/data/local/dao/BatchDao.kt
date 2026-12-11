package com.batchledger.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.batchledger.app.data.local.entity.BatchEntity
import com.batchledger.app.data.local.relation.BatchSummaryRow
import com.batchledger.app.data.local.relation.BatchWithStudents
import kotlinx.coroutines.flow.Flow

@Dao
interface BatchDao {
    @Upsert
    suspend fun upsert(batch: BatchEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replaceAll(batches: List<BatchEntity>)

    @Query("SELECT * FROM batches WHERE id = :id")
    suspend fun getById(id: String): BatchEntity?

    @Query("SELECT * FROM batches WHERE id = :id")
    fun observeById(id: String): Flow<BatchEntity?>

    @Query("SELECT * FROM batches WHERE batchCode = :code LIMIT 1")
    suspend fun getByCode(code: String): BatchEntity?

    @Query("SELECT * FROM batches WHERE deleted = 0 ORDER BY archived, batchCode")
    fun observeAll(): Flow<List<BatchEntity>>

    @Query("SELECT * FROM batches WHERE deleted = 0 AND archived = 0 ORDER BY batchCode")
    suspend fun getActive(): List<BatchEntity>

    @Query("SELECT * FROM batches WHERE deleted = 0")
    suspend fun getAll(): List<BatchEntity>

    @Query(
        "SELECT b.*, " +
            "(SELECT COUNT(*) FROM students s WHERE s.batchId = b.id AND s.deleted = 0 AND s.status = 'ACTIVE') AS studentCount, " +
            "COALESCE((SELECT SUM(MAX(" + CHARGED_EXPR + " - " + PAID_EXPR + ", 0)) FROM students s WHERE s.batchId = b.id AND s.deleted = 0), 0) AS duePaisa, " +
            "COALESCE((SELECT SUM(CASE WHEN " + CHARGED_EXPR + " - " + PAID_EXPR + " > 0 THEN 1 ELSE 0 END) FROM students s WHERE s.batchId = b.id AND s.deleted = 0), 0) AS defaulterCount " +
            "FROM batches b WHERE b.deleted = 0 ORDER BY b.archived, b.batchCode",
    )
    fun observeSummaries(): Flow<List<BatchSummaryRow>>

    @Transaction
    @Query("SELECT * FROM batches WHERE id = :id")
    suspend fun getWithStudents(id: String): BatchWithStudents?

    @Query("SELECT COUNT(*) FROM students WHERE batchId = :batchId AND deleted = 0")
    suspend fun studentCount(batchId: String): Int

    @Query("SELECT * FROM batches WHERE dirty = 1")
    suspend fun getDirty(): List<BatchEntity>

    @Query("UPDATE batches SET dirty = 0 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markClean(id: String, updatedAt: Long)
}
