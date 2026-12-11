package com.batchledger.app.domain.engine

import com.batchledger.app.core.Money
import com.batchledger.app.domain.model.ChargeLine
import com.batchledger.app.domain.model.PaymentChannel
import com.batchledger.app.domain.model.PaymentLine

enum class LedgerType(val sortOrder: Int) { CHARGE(0), DISCOUNT(1), WAIVER(2), PAYMENT(3) }

data class LedgerEntry(
    val key: String,
    /** Id of the fee record or transaction behind this line. */
    val sourceId: String,
    val type: LedgerType,
    val at: Long,
    val title: String,
    val subtitle: String,
    val debitPaisa: Long,
    val creditPaisa: Long,
    /** Running balance after this line: + due, − advance. */
    val balanceAfterPaisa: Long,
    val voided: Boolean = false,
    val channel: PaymentChannel? = null,
)

/** Builds the chronological audit trail with a running balance after each event. */
object LedgerBuilder {

    fun build(charges: List<ChargeLine>, payments: List<PaymentLine>): List<LedgerEntry> {
        val raw = ArrayList<LedgerEntry>()
        for (c in charges) {
            raw += LedgerEntry("c:${c.id}", c.id, LedgerType.CHARGE, c.accruedAt, c.title, "Charged", c.grossPaisa, 0, 0)
            if (c.discountPaisa > 0) {
                raw += LedgerEntry("d:${c.id}", c.id, LedgerType.DISCOUNT, c.accruedAt, "Discount", c.title, 0, minOf(c.discountPaisa, c.grossPaisa), 0)
            }
            if (c.waiverPaisa > 0) {
                val waivable = (c.grossPaisa - c.discountPaisa).coerceAtLeast(0)
                raw += LedgerEntry(
                    "w:${c.id}", c.id, LedgerType.WAIVER, c.waivedAt ?: c.accruedAt,
                    "Waiver", listOfNotNull(c.title, c.waiverReason).joinToString(" · "),
                    0, minOf(c.waiverPaisa, waivable), 0,
                )
            }
        }
        for (p in payments) {
            val title = when (p.channel) {
                PaymentChannel.CASH -> "Cash payment"
                else -> "${p.channel.label} payment"
            }
            val subtitle = buildList {
                add("Receipt ${p.receiptNo}")
                p.trxId?.let { add("TrxID $it") }
                if (p.voided) add("VOIDED")
            }.joinToString(" · ")
            raw += LedgerEntry(
                "p:${p.id}", p.id, LedgerType.PAYMENT, p.receivedAt, title, subtitle,
                0, p.amountPaisa, 0, voided = p.voided, channel = p.channel,
            )
        }

        raw.sortWith(compareBy<LedgerEntry>({ it.at }, { it.type.sortOrder }, { it.key }))
        var balance = 0L
        return raw.map { e ->
            if (!e.voided) balance += e.debitPaisa - e.creditPaisa
            e.copy(balanceAfterPaisa = balance)
        }
    }

    fun describeBalance(balancePaisa: Long): String = when {
        balancePaisa > 0 -> "Due ${Money.format(balancePaisa)}"
        balancePaisa < 0 -> "Advance ${Money.format(-balancePaisa)}"
        else -> "Settled"
    }
}
