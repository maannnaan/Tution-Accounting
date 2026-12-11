package com.batchledger.app.domain

import com.batchledger.app.domain.sms.MatchCandidate
import com.batchledger.app.domain.sms.SmartMatcher
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SmartMatcherTest {

    private fun c(id: String, name: String, ref: String, roll: Int, phone: String, due: Long = 0) =
        MatchCandidate(id, name, ref, ref.substringBefore('-'), roll, phone, null, due, 100_000)

    private val roster = listOf(
        c("1", "Rahim Uddin", "M10-04", 4, "01712345678", due = 100_000),
        c("2", "Karim Hasan", "M10-14", 14, "01812345678"),
        c("3", "Nusrat Jahan", "M11-04", 4, "01912345678"),
        c("4", "Tanvir Ahmed", "PHY-07", 7, "01612345678"),
    )

    @Test fun `guardian phone is the strongest signal`() {
        val s = SmartMatcher.suggest(150_000, "8801812345678", null, roster)
        assertThat(s.first().candidate.studentId).isEqualTo("2")
        assertThat(s.first().reasons).contains("Sender number is the guardian's")
    }

    @Test fun `one-character typo in ref is suggested`() {
        val s = SmartMatcher.suggest(100_000, null, "M10-O4", roster)
        assertThat(s.map { it.candidate.studentId }).contains("1")
        assertThat(s.first().candidate.studentId).isEqualTo("1")
    }

    @Test fun `name in reference is recognised`() {
        val s = SmartMatcher.suggest(50_000, null, "tanvir fee", roster)
        assertThat(s.first().candidate.studentId).isEqualTo("4")
    }

    @Test fun `no signal yields no suggestions`() {
        assertThat(SmartMatcher.suggest(12_300, "01300000000", "xyz", roster)).isEmpty()
    }

    @Test fun `levenshtein`() {
        assertThat(SmartMatcher.levenshtein("M1004", "M1004")).isEqualTo(0)
        assertThat(SmartMatcher.levenshtein("M1O04", "M1004")).isEqualTo(1)
        assertThat(SmartMatcher.levenshtein("M104", "M1004")).isEqualTo(1)
        assertThat(SmartMatcher.levenshtein("", "abc")).isEqualTo(3)
    }
}
