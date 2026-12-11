package com.batchledger.app.core

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * All money in the app is stored as [Long] poisha (1 Taka = 100 poisha) so that no
 * floating point error ever reaches the ledger. These helpers convert at the edges.
 */
object Money {
    const val POISHA_PER_TAKA = 100L

    fun fromTaka(taka: Long): Long = taka * POISHA_PER_TAKA

    /** Parses "1,500", "1500.5", "Tk 1,500.00" → poisha. Returns null when not a number. */
    fun parseTaka(text: String): Long? {
        val cleaned = text.replace(Regex("(?i)tk\\.?|৳|bdt|,|\\s"), "")
        if (cleaned.isEmpty()) return null
        return cleaned.toBigDecimalOrNull()
            ?.takeIf { it.signum() >= 0 }
            ?.multiply(BigDecimal(POISHA_PER_TAKA))
            ?.setScale(0, RoundingMode.HALF_UP)
            ?.toLong()
    }

    /**
     * "1,500", "1,00,000" or "1,500.5": Bangladeshi (South Asian) digit grouping, written by
     * hand so it is identical on every device and in JVM tests (java.text does not do it).
     */
    fun plain(poisha: Long): String {
        val a = abs(poisha)
        val whole = a / POISHA_PER_TAKA
        val fraction = a % POISHA_PER_TAKA
        val digits = whole.toString()
        val grouped = if (digits.length <= 3) {
            digits
        } else {
            val head = digits.dropLast(3)
            val tail = digits.takeLast(3)
            head.reversed().chunked(2).joinToString(",").reversed() + "," + tail
        }
        val frac = when {
            fraction == 0L -> ""
            fraction % 10 == 0L -> "." + (fraction / 10)
            else -> "." + fraction.toString().padStart(2, '0')
        }
        return (if (poisha < 0) "-" else "") + grouped + frac
    }

    /** "৳1,500" for UI. */
    fun format(poisha: Long): String = (if (poisha < 0) "-৳" else "৳") + plain(abs(poisha))

    /** "Tk 1,500" for SMS (GSM-7 safe: the ৳ glyph would force a Unicode SMS at 70 chars/part). */
    fun sms(poisha: Long): String = "Tk " + plain(poisha)

    /** Editable value for text fields: "1500" / "1500.5". */
    fun editable(poisha: Long): String {
        if (poisha == 0L) return ""
        val taka = BigDecimal(poisha).divide(BigDecimal(POISHA_PER_TAKA), 2, RoundingMode.HALF_UP)
        return taka.stripTrailingZeros().toPlainString()
    }
}
