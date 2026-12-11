package com.batchledger.app.domain.sms

import com.batchledger.app.core.Money
import com.batchledger.app.core.Phone
import java.util.Locale

data class MatchCandidate(
    val studentId: String,
    val name: String,
    val refCode: String,
    val batchCode: String,
    val roll: Int,
    val guardianPhone: String,
    val studentPhone: String?,
    val duePaisa: Long,
    val monthlyFeePaisa: Long,
)

data class MatchSuggestion(
    val candidate: MatchCandidate,
    val score: Int,
    val reasons: List<String>,
)

/**
 * Ranks likely students for a payment that could not be matched exactly, so the teacher
 * can assign it with one tap. Signals, strongest first: guardian phone, near-miss ref code
 * (typo distance), a name written in the ref, roll number mentioned, amount equal to due.
 */
object SmartMatcher {

    private const val MIN_SCORE = 20

    fun suggest(
        amountPaisa: Long?,
        senderPhone: String?,
        rawRef: String?,
        candidates: List<MatchCandidate>,
        limit: Int = 5,
    ): List<MatchSuggestion> {
        val phone = Phone.normalize(senderPhone)
        val refCompact = rawRef?.let { RefCodes.compact(it) }.orEmpty()
        val refWords = rawRef.orEmpty().lowercase(Locale.US)
            .split(Regex("[^\\p{L}]+")).filter { it.length >= 3 }.toSet()
        val refNumbers = Regex("\\d+").findAll(rawRef.orEmpty()).mapNotNull { it.value.toIntOrNull() }.toSet()

        return candidates.mapNotNull { c ->
            var score = 0
            val reasons = mutableListOf<String>()

            if (phone != null && (phone == Phone.normalize(c.guardianPhone) || phone == Phone.normalize(c.studentPhone))) {
                score += 60; reasons += "Sender number is the guardian's"
            }

            if (refCompact.isNotEmpty()) {
                val target = RefCodes.compact(c.refCode)
                val d = levenshtein(refCompact, target)
                when {
                    d == 0 -> { score += 80; reasons += "Reference matches" }
                    d == 1 -> { score += 45; reasons += "Reference is 1 character off (${c.refCode})" }
                    d == 2 && target.length >= 4 -> { score += 25; reasons += "Reference is close to ${c.refCode}" }
                }
                if (d > 0 && c.roll in refNumbers) {
                    score += 15; reasons += "Roll ${c.roll} mentioned"
                }
                val batch = RefCodes.compact(c.batchCode)
                if (d > 0 && batch.length >= 2 && refCompact.contains(batch)) {
                    score += 10; reasons += "Batch ${c.batchCode} mentioned"
                }
            }

            val nameWords = c.name.lowercase(Locale.US).split(Regex("[^\\p{L}]+")).filter { it.length >= 3 }
            if (nameWords.any { it in refWords }) {
                score += 30; reasons += "Name mentioned in reference"
            }

            if (amountPaisa != null && amountPaisa > 0) {
                if (c.duePaisa > 0 && amountPaisa == c.duePaisa) {
                    score += 15; reasons += "Amount equals due ${Money.format(c.duePaisa)}"
                } else if (c.monthlyFeePaisa > 0 && amountPaisa % c.monthlyFeePaisa == 0L && score > 0) {
                    score += 5; reasons += "Amount is a multiple of the monthly fee"
                }
            }

            if (score >= MIN_SCORE) MatchSuggestion(c, score, reasons) else null
        }
            .sortedWith(compareByDescending<MatchSuggestion> { it.score }.thenBy { it.candidate.refCode })
            .take(limit)
    }

    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }
}
