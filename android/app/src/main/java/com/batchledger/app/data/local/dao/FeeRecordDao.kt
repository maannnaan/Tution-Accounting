package com.batchledger.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.batchledger.app.data.local.entity.FeeRecordEntity
import com.batchledger.app.data.local.relation.PeriodTotal
import kotlinx.coroutines.flow.Flow

@Dao
interface FeeRecordDao {
    /** Idempotent accrual: rows whose deterministic id already exists are left untouched. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(records: List<FeeRecordEntity>): List<Long>

    @Upsert
    suspend fun upsert(record: FeeRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replaceAll(records: List<FeeRecordEntity>)

    @Query("SELECT * FROM monthly_fee_records WHERE id = :id")
    suspend fun getById(id: String): FeeRecordEntity?

    @Query("SELECT * FROM monthly_fee_records WHERE studentId = :studentId AND deleted = 0")
    suspend fun getForStudent(studentId: String): List<FeeRecordEntity>

    @Query("SELECT * FROM monthly_fee_records WHERE batchId = :batchId AND deleted = 0")
    fun observeForBatch(batchId: String): Flow<List<FeeRecordEntity>>

    @Query("SELECT * FROM monthly_fee_records WHERE batchId = :batchId AND deleted = 0")
    suspend fun getForBatch(batchId: String): List<FeeRecordEntity>

    @Query("SELECT * FROM monthly_fee_records WHERE deleted = 0")
    suspend fun getAllLive(): List<FeeRecordEntity>

    @Query(
        "SELECT period, COALESCE(SUM(MAX(grossPaisa - discountPaisa - waiverPaisa, 0)), 0) AS totalPaisa " +
            "FROM monthly_fee_records WHERE deleted = 0 AND period BETWEEN :fromPeriod AND :toPeriod GROUP BY period ORDER BY period",
    )
    suspend fun billedByPeriod(fromPeriod: String, toPeriod: String): List<PeriodTotal>

    @Query("SELECT * FROM monthly_fee_records WHERE dirty = 1")
    suspend fun getDirty(): List<FeeRecordEntity>

    @Query("UPDATE monthly_fee_records SET dirty = 0 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markClean(id: String, updatedAt: Long)
}
