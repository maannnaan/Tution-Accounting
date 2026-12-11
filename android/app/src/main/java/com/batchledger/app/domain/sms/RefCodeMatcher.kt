package com.batchledger.app.domain.sms

import java.util.Locale

/** Identity of a student as seen by the payment matcher. */
data class StudentKey(
    val studentId: String,
    val refCode: String,
    val batchCode: String,
    val roll: Int,
)

sealed interface RefMatch {
    data class Exact(val studentId: String, val normalizedRef: String) : RefMatch
    data class Ambiguous(val studentIds: List<String>, val normalizedRef: String) : RefMatch
    data class None(val normalizedRef: String?) : RefMatch
}

object RefCodes {
    /** "m10 - 04" → "M10-04": upper case, any run of separators collapsed to a single hyphen. */
    fun canonical(raw: String): String =
        raw.uppercase(Locale.US).replace(Regex("[^A-Z0-9]+"), "-").trim('-')

    /** "M10-04" → "M1004": letters and digits only. */
    fun compact(raw: String): String = raw.uppercase(Locale.US).filter { it in 'A'..'Z' || it in '0'..'9' }

    /** The reference code printed for parents: batch code + two-digit roll, e.g. M10-04. */
    fun build(batchCode: String, roll: Int): String =
        canonical(batchCode) + "-" + roll.toString().padStart(2, '0')

    fun normalizeBatchCode(raw: String): String = canonical(raw)
}

/**
 * Resolves the free-text "Ref" a guardian typed into a single student.
 *
 * 1. Exact match on the canonical form ("m10-04", "M10 04", "m10_04" → "M10-04").
 * 2. Batch-aware match: knowing the real batch codes lets us read "M1004", "m-10/4" or
 *    "M10-04 Rahim" as batch M10, roll 4. Roll leading zeros are ignored.
 *
 * Only a single unambiguous student is ever returned as [RefMatch.Exact]. If two students
 * could be meant (batch codes M1 and M10 both exist and the guardian wrote "M104"), the
 * payment is quarantined instead of guessed.
 */
class RefCodeMatcher(keys: Collection<StudentKey>) {

    private val byCanonical: Map<String, StudentKey> = keys.associateBy { RefCodes.canonical(it.refCode) }
    private val byBatchRoll: Map<Pair<String, Int>, StudentKey> =
        keys.associateBy { RefCodes.compact(it.batchCode) to it.roll }

    private val batchPatterns: List<Pair<String, Regex>> = keys
        .map { RefCodes.compact(it.batchCode) }
        .filter { it.isNotEmpty() }
        .distinct()
        .sortedByDescending { it.length }
        .map { code ->
            val body = code.toCharArray().joinToString("-?") { Regex.escape(it.toString()) }
            code to Regex("(?<![A-Z0-9])$body-?0*(\\d{1,4})(?![0-9])")
        }

    fun match(rawRef: String?): RefMatch {
        if (rawRef.isNullOrBlank()) return RefMatch.None(null)
        val canonical = RefCodes.canonical(rawRef)
        if (canonical.isEmpty()) return RefMatch.None(null)

        byCanonical[canonical]?.let { return RefMatch.Exact(it.studentId, RefCodes.canonical(it.refCode)) }

        val hits = LinkedHashMap<String, StudentKey>()
        for ((code, regex) in batchPatterns) {
            for (m in regex.findAll(canonical)) {
                val roll = m.groupValues[1].toIntOrNull() ?: continue
                byBatchRoll[code to roll]?.let { hits[it.studentId] = it }
            }
        }
        return when (hits.size) {
            0 -> RefMatch.None(canonical)
            1 -> hits.values.first().let { RefMatch.Exact(it.studentId, RefCodes.canonical(it.refCode)) }
            else -> RefMatch.Ambiguous(hits.keys.toList(), canonical)
        }
    }
}
