package com.batchledger.app.domain.engine

import com.batchledger.app.domain.model.ChargeLine
import com.batchledger.app.domain.model.DueStatus
import kotlin.math.max
import kotlin.math.min

data class AllocatedCharge(val charge: ChargeLine, val paidPaisa: Long) {
    val remainingPaisa: Long get() = charge.netPaisa - paidPaisa
    val isSettled: Boolean get() = remainingPaisa <= 0
}

data class Allocation(
    val charges: List<AllocatedCharge>,
    val totalChargedPaisa: Long,
    val totalCreditPaisa: Long,
) {
    /** Positive when the student owes money. */
    val duePaisa: Long get() = max(0L, totalChargedPaisa - totalCreditPaisa)
    /** Positive when the student has paid ahead. */
    val advancePaisa: Long get() = max(0L, totalCreditPaisa - totalChargedPaisa)
    /** Signed balance: + due, − advance. */
    val balancePaisa: Long get() = totalChargedPaisa - totalCreditPaisa

    val status: DueStatus
        get() = when {
            totalChargedPaisa == 0L && totalCreditPaisa == 0L -> DueStatus.NO_CHARGES
            advancePaisa > 0 -> DueStatus.ADVANCE
            duePaisa == 0L -> DueStatus.PAID
            charges.firstOrNull { !it.isSettled }?.let { it.paidPaisa > 0 } == true -> DueStatus.PARTIAL
            else -> DueStatus.DUE
        }
}

data class PreviewLine(val charge: ChargeLine, val appliedPaisa: Long, val clears: Boolean)

data class PaymentPreview(
    val lines: List<PreviewLine>,
    val toAdvancePaisa: Long,
    val dueAfterPaisa: Long,
    val advanceAfterPaisa: Long,
)

/**
 * FIFO allocation: every taka received pays the oldest unpaid charge first. Allocation is
 * derived (replayed from charges + payments) rather than stored, so it can never drift
 * after an edit, a void, a waiver or a sync merge.
 */
object FeeAllocator {

    private val ORDER = compareBy<ChargeLine>({ it.period }, { it.kind.sortOrder }, { it.accruedAt }, { it.id })

    fun sorted(charges: List<ChargeLine>): List<ChargeLine> = charges.sortedWith(ORDER)

    fun allocate(charges: List<ChargeLine>, totalCreditPaisa: Long): Allocation {
        var pool = max(0L, totalCreditPaisa)
        val out = sorted(charges).map { c ->
            val applied = min(pool, c.netPaisa)
            pool -= applied
            AllocatedCharge(c, applied)
        }
        return Allocation(out, charges.sumOf { it.netPaisa }, max(0L, totalCreditPaisa))
    }

    /** What a new payment of [amountPaisa] would clear, on top of what is already paid. */
    fun preview(charges: List<ChargeLine>, existingCreditPaisa: Long, amountPaisa: Long): PaymentPreview {
        val before = allocate(charges, existingCreditPaisa)
        val after = allocate(charges, existingCreditPaisa + amountPaisa)
        val lines = before.charges.zip(after.charges).mapNotNull { (b, a) ->
            val applied = a.paidPaisa - b.paidPaisa
            if (applied > 0) PreviewLine(a.charge, applied, a.isSettled) else null
        }
        val toAdvance = amountPaisa - lines.sumOf { it.appliedPaisa }
        return PaymentPreview(lines, toAdvance, after.duePaisa, after.advancePaisa)
    }

    /** Total needed to fully clear every charge up to and including [periodKey]. */
    fun amountToClearThrough(charges: List<ChargeLine>, existingCreditPaisa: Long, periodKey: String): Long {
        val alloc = allocate(charges, existingCreditPaisa)
        return alloc.charges.filter { it.charge.period <= periodKey }.sumOf { max(0L, it.remainingPaisa) }
    }
}
