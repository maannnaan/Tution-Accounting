package com.batchledger.app.domain

import com.batchledger.app.domain.engine.FeeAllocator
import com.batchledger.app.domain.engine.LedgerBuilder
import com.batchledger.app.domain.engine.LedgerType
import com.batchledger.app.domain.engine.MessageTemplates
import com.batchledger.app.domain.engine.MonthMatrixBuilder
import com.batchledger.app.domain.model.ChargeLine
import com.batchledger.app.domain.model.FeeKind
import com.batchledger.app.domain.model.MonthStatus
import com.batchledger.app.domain.model.PaymentChannel
import com.batchledger.app.domain.model.PaymentLine
import com.batchledger.app.domain.model.Verification
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.YearMonth

class LedgerAndMatrixTest {

    private val jan = ChargeLine("j", "2026-01", FeeKind.MONTHLY, "Jan", accruedAt = 100, grossPaisa = 100_000, discountPaisa = 10_000)
    private val feb = ChargeLine("f", "2026-02", FeeKind.MONTHLY, "Feb", accruedAt = 300, grossPaisa = 100_000, waiverPaisa = 90_000, waivedAt = 350, waiverReason = "Sick")
    private val pay1 = PaymentLine("p1", 90_000, 200, PaymentChannel.BKASH, Verification.AUTO_VERIFIED, "TRX1", "R1")
    private val voided = PaymentLine("p2", 50_000, 250, PaymentChannel.CASH, Verification.MANUAL_ENTRY, null, "R2", voided = true)

    @Test fun `running balance follows events and ignores voids`() {
        val ledger = LedgerBuilder.build(listOf(feb, jan), listOf(voided, pay1))
        assertThat(ledger.map { it.type }).containsExactly(
            LedgerType.CHARGE, LedgerType.DISCOUNT, LedgerType.PAYMENT, LedgerType.PAYMENT, LedgerType.CHARGE, LedgerType.WAIVER,
        ).inOrder()
        assertThat(ledger.map { it.balanceAfterPaisa }).containsExactly(100_000L, 90_000L, 0L, 0L, 100_000L, 10_000L).inOrder()
        assertThat(ledger[3].voided).isTrue()
    }

    @Test fun `month matrix colours and projects advance`() {
        val charges = listOf(
            ChargeLine("a", "2026-01", FeeKind.MONTHLY, "Jan", 0, 100_000),
            ChargeLine("b", "2026-02", FeeKind.MONTHLY, "Feb", 0, 100_000),
            ChargeLine("c", "2026-03", FeeKind.MONTHLY, "Mar", 0, 100_000, waiverPaisa = 100_000),
        )
        val months = (1..6).map { YearMonth.of(2026, it) }

        val partial = MonthMatrixBuilder.build(months, FeeAllocator.allocate(charges, 150_000), YearMonth.of(2026, 1), null, YearMonth.of(2026, 3), 100_000)
        assertThat(partial.map { it.status }).containsExactly(
            MonthStatus.PAID, MonthStatus.PARTIAL, MonthStatus.WAIVED, MonthStatus.UPCOMING, MonthStatus.UPCOMING, MonthStatus.UPCOMING,
        ).inOrder()

        val ahead = MonthMatrixBuilder.build(months, FeeAllocator.allocate(charges, 350_000), YearMonth.of(2026, 1), null, YearMonth.of(2026, 3), 100_000)
        assertThat(ahead.map { it.status }).containsExactly(
            MonthStatus.PAID, MonthStatus.PAID, MonthStatus.WAIVED, MonthStatus.ADVANCE, MonthStatus.ADVANCE, MonthStatus.UPCOMING,
        ).inOrder()
        assertThat(ahead[4].paidPaisa).isEqualTo(50_000) // ৳1,500 advance: April in full, half of May
    }

    @Test fun `months outside enrolment are marked`() {
        val months = (1..4).map { YearMonth.of(2026, it) }
        val cells = MonthMatrixBuilder.build(months, FeeAllocator.allocate(emptyList(), 0), YearMonth.of(2026, 3), null, YearMonth.of(2026, 4), 100_000)
        assertThat(cells.map { it.status }).containsExactly(
            MonthStatus.NOT_ENROLLED, MonthStatus.NOT_ENROLLED, MonthStatus.NO_FEE, MonthStatus.NO_FEE,
        ).inOrder()
    }

    @Test fun `confirmation template renders the spec wording`() {
        val text = MessageTemplates.render(
            MessageTemplates.DEFAULT_CONFIRMATION,
            mapOf("name" to "Rahim", "ref" to "M10-04", "batch" to "Math 10", "amount" to "1,500", "due" to "0", "trxid" to "9A7B6C5D4E", "date" to "15/03/2026"),
        )
        assertThat(text).isEqualTo(
            "Payment Received! Student: Rahim (ID: M10-04), Batch: Math 10, Paid: Tk 1,500, Due: Tk 0, TrxID: 9A7B6C5D4E, Date: 15/03/2026. Thank you.",
        )
        assertThat(MessageTemplates.smsParts(text)).isEqualTo(1)
        assertThat(MessageTemplates.smsParts("আপনার ".repeat(20))).isEqualTo(2)
    }
}
