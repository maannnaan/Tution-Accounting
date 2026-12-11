package com.batchledger.app.data.repository

import com.batchledger.app.core.Periods
import com.batchledger.app.data.local.dao.BatchDao
import com.batchledger.app.data.local.dao.ExpenseDao
import com.batchledger.app.data.local.dao.FeeRecordDao
import com.batchledger.app.data.local.dao.StudentDao
import com.batchledger.app.data.local.dao.TransactionDao
import com.batchledger.app.data.local.entity.BatchEntity
import com.batchledger.app.data.local.entity.ExpenseEntity
import com.batchledger.app.data.local.relation.CategoryTotal
import com.batchledger.app.data.local.relation.ChannelTotal
import com.batchledger.app.data.local.relation.DueTotals
import com.batchledger.app.data.local.relation.StudentBalanceRow
import com.batchledger.app.data.local.relation.TransactionWithStudent
import com.batchledger.app.domain.engine.FeeAllocator
import com.batchledger.app.domain.model.MonthStatus
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

enum class DashRange(val label: String) { TODAY("Today"), MONTH("This month"), ALL("All time") }

data class PnlReport(
    val month: YearMonth,
    val income: List<ChannelTotal>,
    val totalIncomePaisa: Long,
    val expenses: List<CategoryTotal>,
    val totalExpensePaisa: Long,
    val billedPaisa: Long,
    val expenseItems: List<ExpenseEntity>,
    val payments: List<TransactionWithStudent>,
) {
    val netPaisa: Long get() = totalIncomePaisa - totalExpensePaisa
    /** Share of this month's billing that has been collected (any month's dues count). */
    val collectionRate: Float get() = if (billedPaisa <= 0) 0f else (totalIncomePaisa.toFloat() / billedPaisa).coerceAtMost(9.99f)
}

data class SheetCell(val netPaisa: Long, val paidPaisa: Long, val status: MonthStatus) {
    val remainingPaisa: Long get() = (netPaisa - paidPaisa).coerceAtLeast(0)
}

data class BatchSheetRow(
    val student: StudentBalanceRow,
    val cells: List<SheetCell>,
)

data class BatchSheet(
    val batch: BatchEntity,
    val months: List<YearMonth>,
    val rows: List<BatchSheetRow>,
) {
    val totalDuePaisa: Long get() = rows.sumOf { it.student.balancePaisa.coerceAtLeast(0) }
    val totalPaidPaisa: Long get() = rows.sumOf { it.student.paidPaisa }
}

@Singleton
class ReportRepository @Inject constructor(
    private val txDao: TransactionDao,
    private val expenseDao: ExpenseDao,
    private val studentDao: StudentDao,
    private val feeDao: FeeRecordDao,
    private val batchDao: BatchDao,
) {
    private fun bounds(range: DashRange): Pair<Long, Long> {
        val today = Periods.today()
        return when (range) {
            DashRange.TODAY -> Periods.startOfDayMillis(today) to Periods.startOfDayMillis(today.plusDays(1))
            DashRange.MONTH -> Periods.startOfMonthMillis(YearMonth.from(today)) to Periods.startOfMonthMillis(YearMonth.from(today).plusMonths(1))
            DashRange.ALL -> 0L to Long.MAX_VALUE
        }
    }

    private fun dateBounds(range: DashRange): Pair<LocalDate, LocalDate> {
        val today = Periods.today()
        return when (range) {
            DashRange.TODAY -> today to today
            DashRange.MONTH -> today.withDayOfMonth(1) to YearMonth.from(today).atEndOfMonth()
            DashRange.ALL -> LocalDate.of(1970, 1, 1) to LocalDate.of(9999, 12, 31)
        }
    }

    fun observeCollections(range: DashRange): Flow<Long> = bounds(range).let { (a, b) -> txDao.observeSumBetween(a, b) }
    fun observeExpenses(range: DashRange): Flow<Long> = dateBounds(range).let { (a, b) -> expenseDao.observeSumBetween(a, b) }
    fun observeMonthExpenses(): Flow<Long> = dateBounds(DashRange.MONTH).let { (a, b) -> expenseDao.observeSumBetween(a, b) }
    fun observeDueTotals(): Flow<DueTotals> = studentDao.observeDueTotals()
    fun observeRecent(limit: Int = 10): Flow<List<TransactionWithStudent>> = txDao.observeRecent(limit)

    suspend fun profitAndLoss(month: YearMonth): PnlReport {
        val from = Periods.startOfMonthMillis(month)
        val to = Periods.startOfMonthMillis(month.plusMonths(1))
        val income = txDao.channelTotals(from, to)
        val expenses = expenseDao.categoryTotals(month.atDay(1), month.atEndOfMonth())
        val billed = feeDao.billedByPeriod(Periods.key(month), Periods.key(month)).sumOf { it.totalPaisa }
        return PnlReport(
            month = month,
            income = income,
            totalIncomePaisa = income.sumOf { it.totalPaisa },
            expenses = expenses,
            totalExpensePaisa = expenses.sumOf { it.totalPaisa },
            billedPaisa = billed,
            expenseItems = expenseDao.getBetween(month.atDay(1), month.atEndOfMonth()),
            payments = txDao.getBetween(from, to),
        )
    }

    /** Collection/due grid for one batch: students × months, computed with the same FIFO engine. */
    suspend fun batchSheet(batchId: String, months: List<YearMonth>): BatchSheet? {
        val batch = batchDao.getById(batchId) ?: return null
        val students = studentDao.getBalancesForBatch(batchId)
        val feesByStudent = feeDao.getForBatch(batchId).groupBy { it.studentId }
        val rows = students.map { row ->
            val charges = feesByStudent[row.student.id].orEmpty().map { it.toCharge() }
            val alloc = FeeAllocator.allocate(charges, row.paidPaisa)
            val byPeriod = alloc.charges.groupBy { it.charge.period }
            val cells = months.map { ym ->
                val lines = byPeriod[Periods.key(ym)].orEmpty()
                val net = lines.sumOf { it.charge.netPaisa }
                val paid = lines.sumOf { it.paidPaisa }
                val status = when {
                    lines.isEmpty() -> MonthStatus.NO_FEE
                    net == 0L -> MonthStatus.WAIVED
                    paid >= net -> MonthStatus.PAID
                    paid > 0 -> MonthStatus.PARTIAL
                    else -> MonthStatus.UNPAID
                }
                SheetCell(net, paid, status)
            }
            BatchSheetRow(row, cells)
        }
        return BatchSheet(batch, months, rows)
    }

    suspend fun allBatches(): List<BatchEntity> = batchDao.getAll().sortedBy { it.batchCode }

    /**
     * Students owing money for charges up to and including [through], with the FIFO amount
     * that clears them. Used by the defaulter list and bulk reminders.
     */
    suspend fun dueThrough(batchId: String?, through: YearMonth): List<DueRow> {
        val key = Periods.key(through)
        val fees = feeDao.getAllLive().groupBy { it.studentId }
        return studentDao.getAllBalances()
            .filter { batchId == null || it.student.batchId == batchId }
            .mapNotNull { row ->
                val charges = fees[row.student.id].orEmpty().map { it.toCharge() }
                val due = FeeAllocator.amountToClearThrough(charges, row.paidPaisa, key)
                if (due > 0) DueRow(row, due) else null
            }
            .sortedByDescending { it.dueThroughPaisa }
    }
}

data class DueRow(val row: StudentBalanceRow, val dueThroughPaisa: Long)
