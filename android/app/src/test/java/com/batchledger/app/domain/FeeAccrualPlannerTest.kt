package com.batchledger.app.domain

import com.batchledger.app.domain.engine.AccrualInput
import com.batchledger.app.domain.engine.FeeAccrualPlanner
import com.batchledger.app.domain.model.FeeKind
import com.batchledger.app.domain.model.FeeModel
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class FeeAccrualPlannerTest {

    private val base = AccrualInput(
        studentId = "s1",
        batchId = "b1",
        admissionDate = LocalDate.of(2026, 3, 18),
        leftDate = null,
        customDiscountPaisa = 20_000,
        feeModel = FeeModel.MONTHLY,
        defaultFeePaisa = 150_000,
        sessionStart = YearMonth.of(2026, 1),
    )

    @Test fun `monthly accrues from admission to the current month with deterministic ids`() {
        val plan = FeeAccrualPlanner.plan(base, YearMonth.of(2026, 6))
        assertThat(plan.map { it.period }).containsExactly("2026-03", "2026-04", "2026-05", "2026-06").inOrder()
        assertThat(plan.first().id).isEqualTo("fee:s1:2026-03:M")
        assertThat(plan.all { it.grossPaisa == 150_000L && it.discountPaisa == 20_000L }).isTrue()
        // Re-planning yields the same ids: inserts are idempotent.
        assertThat(FeeAccrualPlanner.plan(base, YearMonth.of(2026, 6)).map { it.id }).isEqualTo(plan.map { it.id })
    }

    @Test fun `session start later than admission`() {
        val plan = FeeAccrualPlanner.plan(base.copy(sessionStart = YearMonth.of(2026, 5)), YearMonth.of(2026, 6))
        assertThat(plan.map { it.period }).containsExactly("2026-05", "2026-06")
    }

    @Test fun `leaving stops accrual`() {
        val plan = FeeAccrualPlanner.plan(base.copy(leftDate = LocalDate.of(2026, 4, 10)), YearMonth.of(2026, 8))
        assertThat(plan.map { it.period }).containsExactly("2026-03", "2026-04")
    }

    @Test fun `discount never exceeds the fee`() {
        val plan = FeeAccrualPlanner.plan(base.copy(customDiscountPaisa = 999_999), YearMonth.of(2026, 3))
        assertThat(plan.single().discountPaisa).isEqualTo(150_000)
    }

    @Test fun `course fee is a single charge at admission`() {
        val plan = FeeAccrualPlanner.plan(base.copy(feeModel = FeeModel.COURSE_LUMP_SUM, defaultFeePaisa = 900_000), YearMonth.of(2026, 9))
        assertThat(plan).hasSize(1)
        assertThat(plan.single().kind).isEqualTo(FeeKind.COURSE)
        assertThat(plan.single().id).isEqualTo("fee:s1:COURSE")
    }

    @Test fun `per class batches accrue only when classes are logged`() {
        assertThat(FeeAccrualPlanner.plan(base.copy(feeModel = FeeModel.PER_CLASS), YearMonth.of(2026, 9))).isEmpty()
    }

    @Test fun `future admission accrues nothing yet`() {
        assertThat(FeeAccrualPlanner.plan(base, YearMonth.of(2026, 2))).isEmpty()
    }
}
