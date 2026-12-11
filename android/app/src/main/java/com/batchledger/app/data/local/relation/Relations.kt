package com.batchledger.app.data.local.relation

import androidx.room.Embedded
import androidx.room.Relation
import com.batchledger.app.data.local.entity.BatchEntity
import com.batchledger.app.data.local.entity.FeeRecordEntity
import com.batchledger.app.data.local.entity.StudentEntity
import com.batchledger.app.data.local.entity.TransactionEntity
import com.batchledger.app.domain.model.ExpenseCategory
import com.batchledger.app.domain.model.PaymentChannel

/** A student with their batch. */
data class StudentWithBatch(
    @Embedded val student: StudentEntity,
    @Relation(parentColumn = "batchId", entityColumn = "id")
    val batch: BatchEntity?,
)

/** A batch with its full roster (tombstones included; filter on [StudentEntity.deleted]). */
data class BatchWithStudents(
    @Embedded val batch: BatchEntity,
    @Relation(parentColumn = "id", entityColumn = "batchId")
    val students: List<StudentEntity>,
)

/** Everything needed to render the 360° profile in one reactive query. */
data class StudentAccount(
    @Embedded val student: StudentEntity,
    @Relation(parentColumn = "batchId", entityColumn = "id")
    val batch: BatchEntity?,
    @Relation(parentColumn = "id", entityColumn = "studentId")
    val feeRecords: List<FeeRecordEntity>,
    @Relation(parentColumn = "id", entityColumn = "studentId")
    val transactions: List<TransactionEntity>,
) {
    val liveFees: List<FeeRecordEntity> get() = feeRecords.filterNot { it.deleted }
    val liveTransactions: List<TransactionEntity> get() = transactions.filterNot { it.deleted }
    val creditPaisa: Long get() = liveTransactions.filterNot { it.voided }.sumOf { it.amountPaisa }
}

/** Roster row: a student plus live balance figures computed in SQL. */
data class StudentBalanceRow(
    @Embedded val student: StudentEntity,
    val batchCode: String,
    val batchName: String,
    val batchFeePaisa: Long,
    val chargedPaisa: Long,
    val paidPaisa: Long,
    val lastPaidAt: Long?,
) {
    /** + due, − advance. */
    val balancePaisa: Long get() = chargedPaisa - paidPaisa
}

data class BatchSummaryRow(
    @Embedded val batch: BatchEntity,
    val studentCount: Int,
    val duePaisa: Long,
    val defaulterCount: Int,
)

data class DueTotals(val totalDuePaisa: Long, val defaulterCount: Int)

data class TransactionWithStudent(
    @Embedded val tx: TransactionEntity,
    val studentName: String,
    val refCode: String,
    val batchCode: String,
    val guardianPhone: String,
)

data class ChannelTotal(val channel: PaymentChannel, val totalPaisa: Long, val count: Int)

data class CategoryTotal(val category: ExpenseCategory, val totalPaisa: Long, val count: Int)

data class PeriodTotal(val period: String, val totalPaisa: Long)
