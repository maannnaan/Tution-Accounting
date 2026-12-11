package com.batchledger.app.domain

import com.batchledger.app.domain.engine.FeeAllocator
import com.batchledger.app.domain.model.ChargeLine
import com.batchledger.app.domain.model.DueStatus
import com.batchledger.app.domain.model.FeeKind
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FeeAllocatorTest {

    private fun m(period: String, net: Long, id: String = "m-$period") =
        ChargeLine(id, period, FeeKind.MONTHLY, "Monthly $period", 0, net)

    private val jan = m("2026-01", 100_000)
    private val feb = m("2026-02", 100_000)
    private val mar = m("2026-03", 100_000)
    private val charges = listOf(mar, jan, feb) // deliberately unsorted

    @Test fun `oldest dues are paid first`() {
        val a = FeeAllocator.allocate(charges, 150_000)
        assertThat(a.charges.map { it.charge.period }).containsExactly("2026-01", "2026-02", "2026-03").inOrder()
        assertThat(a.charges.map { it.paidPaisa }).containsExactly(100_000L, 50_000L, 0L).inOrder()
        assertThat(a.duePaisa).isEqualTo(150_000)
        assertThat(a.status).isEqualTo(DueStatus.PARTIAL)
    }

    @Test fun `statuses`() {
        assertThat(FeeAllocator.allocate(charges, 0).status).isEqualTo(DueStatus.DUE)
        assertThat(FeeAllocator.allocate(charges, 100_000).status).isEqualTo(DueStatus.DUE)
        assertThat(FeeAllocator.allocate(charges, 300_000).status).isEqualTo(DueStatus.PAID)
        val adv = FeeAllocator.allocate(charges, 350_000)
        assertThat(adv.status).isEqualTo(DueStatus.ADVANCE)
        assertThat(adv.advancePaisa).isEqualTo(50_000)
        assertThat(FeeAllocator.allocate(emptyList(), 0).status).isEqualTo(DueStatus.NO_CHARGES)
    }

    @Test fun `waivers and discounts reduce what is owed`() {
        val waived = jan.copy(discountPaisa = 20_000, waiverPaisa = 80_000)
        val a = FeeAllocator.allocate(listOf(waived, feb), 50_000)
        assertThat(a.totalChargedPaisa).isEqualTo(100_000)
        assertThat(a.charges.first().paidPaisa).isEqualTo(0) // nothing owed for January
        assertThat(a.charges.last().paidPaisa).isEqualTo(50_000)
    }

    @Test fun `preview shows what a new payment clears`() {
        val p = FeeAllocator.preview(charges, existingCreditPaisa = 50_000, amountPaisa = 200_000)
        assertThat(p.lines.map { it.charge.period to it.appliedPaisa })
            .containsExactly("2026-01" to 50_000L, "2026-02" to 100_000L, "2026-03" to 50_000L).inOrder()
        assertThat(p.lines.map { it.clears }).containsExactly(true, true, false).inOrder()
        assertThat(p.toAdvancePaisa).isEqualTo(0)
        assertThat(p.dueAfterPaisa).isEqualTo(50_000)
    }

    @Test fun `overpayment goes to advance`() {
        val p = FeeAllocator.preview(listOf(jan), 0, 150_000)
        assertThat(p.toAdvancePaisa).isEqualTo(50_000)
        assertThat(p.advanceAfterPaisa).isEqualTo(50_000)
    }

    @Test fun `amount to clear through a month`() {
        assertThat(FeeAllocator.amountToClearThrough(charges, 50_000, "2026-02")).isEqualTo(150_000)
        assertThat(FeeAllocator.amountToClearThrough(charges, 0, "2026-01")).isEqualTo(100_000)
        assertThat(FeeAllocator.amountToClearThrough(charges, 300_000, "2026-03")).isEqualTo(0)
    }

    @Test fun `course fee in the same month is settled before the monthly fee`() {
        val course = ChargeLine("c", "2026-01", FeeKind.COURSE, "Course", 5, 30_000)
        val a = FeeAllocator.allocate(listOf(jan, course), 30_000)
        assertThat(a.charges.first().charge.id).isEqualTo("c")
        assertThat(a.charges.first().isSettled).isTrue()
    }
}
