package com.batchledger.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.batchledger.app.data.local.entity.StudentEntity
import com.batchledger.app.data.local.relation.DueTotals
import com.batchledger.app.data.local.relation.StudentAccount
import com.batchledger.app.data.local.relation.StudentBalanceRow
import com.batchledger.app.data.local.relation.StudentWithBatch
import kotlinx.coroutines.flow.Flow

@Dao
interface StudentDao {
    @Upsert
    suspend fun upsert(student: StudentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replaceAll(students: List<StudentEntity>)

    @Query("SELECT * FROM students WHERE id = :id")
    suspend fun getById(id: String): StudentEntity?

    @Query("SELECT * FROM students WHERE refCode = :refCode LIMIT 1")
    suspend fun getByRefCode(refCode: String): StudentEntity?

    @Query("SELECT * FROM students WHERE deleted = 0")
    suspend fun getAllLive(): List<StudentEntity>

    @Query("SELECT * FROM students WHERE deleted = 0 AND batchId = :batchId ORDER BY rollNumber")
    suspend fun getForBatch(batchId: String): List<StudentEntity>

    @Query("SELECT COALESCE(MAX(rollNumber), 0) FROM students WHERE batchId = :batchId")
    suspend fun maxRoll(batchId: String): Int

    @Transaction
    @Query("SELECT * FROM students WHERE id = :id")
    fun observeWithBatch(id: String): Flow<StudentWithBatch?>

    @Transaction
    @Query("SELECT * FROM students WHERE id = :id")
    fun observeAccount(id: String): Flow<StudentAccount?>

    @Transaction
    @Query("SELECT * FROM students WHERE id = :id")
    suspend fun getAccount(id: String): StudentAccount?

    @Query(BALANCE_SELECT + "WHERE s.deleted = 0 AND s.batchId = :batchId ORDER BY s.rollNumber")
    fun observeBalancesForBatch(batchId: String): Flow<List<StudentBalanceRow>>

    @Query(BALANCE_SELECT + "WHERE s.deleted = 0 AND s.batchId = :batchId ORDER BY s.rollNumber")
    suspend fun getBalancesForBatch(batchId: String): List<StudentBalanceRow>

    @Query(BALANCE_SELECT + "WHERE s.deleted = 0 ORDER BY s.name COLLATE NOCASE")
    suspend fun getAllBalances(): List<StudentBalanceRow>

    @Query(BALANCE_SELECT + "WHERE s.deleted = 0 AND s.id = :id")
    suspend fun getBalance(id: String): StudentBalanceRow?

    @Query(
        BALANCE_SELECT + "WHERE s.deleted = 0 AND (" + CHARGED_EXPR + " - " + PAID_EXPR + ") > 0 " +
            "AND (:batchId IS NULL OR s.batchId = :batchId) ORDER BY (" + CHARGED_EXPR + " - " + PAID_EXPR + ") DESC",
    )
    fun observeDefaulters(batchId: String?): Flow<List<StudentBalanceRow>>

    @Query(
        BALANCE_SELECT + "WHERE s.deleted = 0 AND (s.name LIKE '%' || :q || '%' OR s.refCode LIKE '%' || :q || '%' " +
            "OR s.guardianPhone LIKE '%' || :q || '%' OR s.guardianName LIKE '%' || :q || '%' OR CAST(s.rollNumber AS TEXT) = :q) " +
            "ORDER BY CASE WHEN s.refCode LIKE :q || '%' THEN 0 WHEN s.name LIKE :q || '%' THEN 1 ELSE 2 END, s.name COLLATE NOCASE LIMIT 40",
    )
    fun search(q: String): Flow<List<StudentBalanceRow>>

    @Query(
        "SELECT COALESCE(SUM(MAX(" + CHARGED_EXPR + " - " + PAID_EXPR + ", 0)), 0) AS totalDuePaisa, " +
            "COALESCE(SUM(CASE WHEN " + CHARGED_EXPR + " - " + PAID_EXPR + " > 0 THEN 1 ELSE 0 END), 0) AS defaulterCount " +
            "FROM students s WHERE s.deleted = 0",
    )
    fun observeDueTotals(): Flow<DueTotals>

    @Query("SELECT * FROM students WHERE dirty = 1")
    suspend fun getDirty(): List<StudentEntity>

    @Query("UPDATE students SET dirty = 0 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markClean(id: String, updatedAt: Long)
}
