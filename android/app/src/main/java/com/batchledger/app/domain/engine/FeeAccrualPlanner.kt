package com.batchledger.app.domain.engine

import com.batchledger.app.core.Periods
import com.batchledger.app.domain.model.FeeKind
import com.batchledger.app.domain.model.FeeModel
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.max
import kotlin.math.min

data class AccrualInput(
    val studentId: String,
    val batchId: String,
    val admissionDate: LocalDate,
    val leftDate: LocalDate?,
    val customDiscountPaisa: Long,
    val feeModel: FeeModel,
    val defaultFeePaisa: Long,
    val sessionStart: YearMonth,
)

data class PlannedCharge(
    val id: String,
    val studentId: String,
    val batchId: String,
    val period: String,
    val kind: FeeKind,
    val title: String,
    val grossPaisa: Long,
    val discountPaisa: Long,
    val accruedAt: Long,
)

/**
 * Decides which charges must exist for a student up to a month. IDs are deterministic
 * ("fee:<student>:<yyyy-MM>:M"), so the same month accrued on two phones, or twice on one,
 * is the same row: inserts are idempotent and sync never duplicates a month's fee.
 */
object FeeAccrualPlanner {

    fun monthlyId(studentId: String, period: String) = "fee:$studentId:$period:M"
    fun courseId(studentId: String) = "fee:$studentId:COURSE"
    fun perClassId(studentId: String, period: String) = "fee:$studentId:$period:PC"

    fun plan(input: AccrualInput, upTo: YearMonth): List<PlannedCharge> = when (input.feeModel) {
        FeeModel.MONTHLY -> planMonthly(input, upTo)
        FeeModel.COURSE_LUMP_SUM -> planCourse(input, upTo)
        FeeModel.PER_CLASS -> emptyList() // charged as classes are logged
    }

    private fun planMonthly(input: AccrualInput, upTo: YearMonth): List<PlannedCharge> {
        if (input.defaultFeePaisa <= 0) return emptyList()
        val admission = YearMonth.from(input.admissionDate)
        val from = maxOf(admission, input.sessionStart)
        val until = input.leftDate?.let { minOf(upTo, YearMonth.from(it)) } ?: upTo
        return Periods.months(from, until).map { ym ->
            val key = Periods.key(ym)
            val accruedAt = if (ym == admission) Periods.startOfDayMillis(input.admissionDate) else Periods.startOfMonthMillis(ym)
            PlannedCharge(
                id = monthlyId(input.studentId, key),
                studentId = input.studentId,
                batchId = input.batchId,
                period = key,
                kind = FeeKind.MONTHLY,
                title = "Monthly fee · ${Periods.label(ym)}",
                grossPaisa = input.defaultFeePaisa,
                discountPaisa = min(max(0L, input.customDiscountPaisa), input.defaultFeePaisa),
                accruedAt = accruedAt,
            )
        }
    }

    private fun planCourse(input: AccrualInput, upTo: YearMonth): List<PlannedCharge> {
        if (input.defaultFeePaisa <= 0) return emptyList()
        val admission = YearMonth.from(input.admissionDate)
        if (admission > upTo) return emptyList()
        return listOf(
            PlannedCharge(
                id = courseId(input.studentId),
                studentId = input.studentId,
                batchId = input.batchId,
                period = Periods.key(admission),
                kind = FeeKind.COURSE,
                title = "Course fee",
                grossPaisa = input.defaultFeePaisa,
                discountPaisa = min(max(0L, input.customDiscountPaisa), input.defaultFeePaisa),
                accruedAt = Periods.startOfDayMillis(input.admissionDate),
            ),
        )
    }
}
