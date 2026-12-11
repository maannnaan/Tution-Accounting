package com.batchledger.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.batchledger.app.data.local.entity.ExpenseEntity
import com.batchledger.app.data.local.relation.CategoryTotal
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Dao
interface ExpenseDao {
    @Upsert
    suspend fun upsert(expense: ExpenseEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replaceAll(expenses: List<ExpenseEntity>)

    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun getById(id: String): ExpenseEntity?

    @Query("SELECT * FROM expenses WHERE deleted = 0 AND spentOn BETWEEN :from AND :to ORDER BY spentOn DESC, createdAt DESC")
    fun observeBetween(from: LocalDate, to: LocalDate): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE deleted = 0 AND spentOn BETWEEN :from AND :to ORDER BY spentOn, createdAt")
    suspend fun getBetween(from: LocalDate, to: LocalDate): List<ExpenseEntity>

    @Query("SELECT COALESCE(SUM(amountPaisa), 0) FROM expenses WHERE deleted = 0 AND spentOn BETWEEN :from AND :to")
    fun observeSumBetween(from: LocalDate, to: LocalDate): Flow<Long>

    @Query(
        "SELECT category, COALESCE(SUM(amountPaisa), 0) AS totalPaisa, COUNT(*) AS count FROM expenses " +
            "WHERE deleted = 0 AND spentOn BETWEEN :from AND :to GROUP BY category ORDER BY totalPaisa DESC",
    )
    fun observeCategoryTotals(from: LocalDate, to: LocalDate): Flow<List<CategoryTotal>>

    @Query(
        "SELECT category, COALESCE(SUM(amountPaisa), 0) AS totalPaisa, COUNT(*) AS count FROM expenses " +
            "WHERE deleted = 0 AND spentOn BETWEEN :from AND :to GROUP BY category ORDER BY totalPaisa DESC",
    )
    suspend fun categoryTotals(from: LocalDate, to: LocalDate): List<CategoryTotal>

    @Query("SELECT * FROM expenses WHERE dirty = 1")
    suspend fun getDirty(): List<ExpenseEntity>

    @Query("UPDATE expenses SET dirty = 0 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markClean(id: String, updatedAt: Long)
}
