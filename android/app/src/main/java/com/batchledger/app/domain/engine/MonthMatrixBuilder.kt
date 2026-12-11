package com.batchledger.app.domain.engine

import com.batchledger.app.core.Periods
import com.batchledger.app.domain.model.MonthStatus
import java.time.YearMonth
import kotlin.math.min

data class MonthCell(
    val month: YearMonth,
    val status: MonthStatus,
    val netPaisa: Long,
    val paidPaisa: Long,
    val chargeIds: List<String>,
) {
    val remainingPaisa: Long get() = (netPaisa - paidPaisa).coerceAtLeast(0)
}

object MonthMatrixBuilder {

    /**
     * @param expectedMonthlyNetPaisa fee the student will owe each future month, used to show
     *        which upcoming months an advance already covers.
     */
    fun build(
        months: List<YearMonth>,
        allocation: Allocation,
        enrolledFrom: YearMonth,
        enrolledUntil: YearMonth?,
        currentMonth: YearMonth,
        expectedMonthlyNetPaisa: Long,
    ): List<MonthCell> {
        val byPeriod = allocation.charges.groupBy { it.charge.period }
        var advance = allocation.advancePaisa

        return months.map { ym ->
            val key = Periods.key(ym)
            val lines = byPeriod[key].orEmpty()
            val net = lines.sumOf { it.charge.netPaisa }
            val paid = lines.sumOf { it.paidPaisa }
            val ids = lines.map { it.charge.id }
            val enrolled = ym >= enrolledFrom && (enrolledUntil == null || ym <= enrolledUntil)

            when {
                lines.isNotEmpty() -> {
                    val status = when {
                        net == 0L && lines.any { it.charge.waiverPaisa > 0 || it.charge.discountPaisa > 0 } -> MonthStatus.WAIVED
                        paid >= net -> MonthStatus.PAID
                        paid > 0 -> MonthStatus.PARTIAL
                        else -> MonthStatus.UNPAID
                    }
                    MonthCell(ym, status, net, paid, ids)
                }
                !enrolled -> MonthCell(ym, MonthStatus.NOT_ENROLLED, 0, 0, ids)
                ym > currentMonth && expectedMonthlyNetPaisa > 0 && advance > 0 -> {
                    val covered = min(advance, expectedMonthlyNetPaisa)
                    advance -= covered
                    MonthCell(ym, MonthStatus.ADVANCE, expectedMonthlyNetPaisa, covered, ids)
                }
                ym > currentMonth -> MonthCell(ym, MonthStatus.UPCOMING, expectedMonthlyNetPaisa, 0, ids)
                else -> MonthCell(ym, MonthStatus.NO_FEE, 0, 0, ids)
            }
        }
    }
}
