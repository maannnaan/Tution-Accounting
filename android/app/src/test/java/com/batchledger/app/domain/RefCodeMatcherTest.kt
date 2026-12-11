package com.batchledger.app.domain

import com.batchledger.app.domain.sms.RefCodeMatcher
import com.batchledger.app.domain.sms.RefCodes
import com.batchledger.app.domain.sms.RefMatch
import com.batchledger.app.domain.sms.StudentKey
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RefCodeMatcherTest {

    private val keys = listOf(
        StudentKey("s-m10-04", "M10-04", "M10", 4),
        StudentKey("s-m10-12", "M10-12", "M10", 12),
        StudentKey("s-phy-12", "PHY-12", "PHY", 12),
        StudentKey("s-hsc-07", "HSC26-07", "HSC26", 7),
    )
    private val matcher = RefCodeMatcher(keys)

    private fun exact(raw: String?): String? = (matcher.match(raw) as? RefMatch.Exact)?.studentId

    @Test fun `canonical form`() {
        assertThat(RefCodes.canonical(" m10 - 04 ")).isEqualTo("M10-04")
        assertThat(RefCodes.canonical("m10_04")).isEqualTo("M10-04")
        assertThat(RefCodes.build("m10", 4)).isEqualTo("M10-04")
        assertThat(RefCodes.build("PHY", 123)).isEqualTo("PHY-123")
    }

    @Test fun `exact and case variations`() {
        assertThat(exact("M10-04")).isEqualTo("s-m10-04")
        assertThat(exact("m10-04")).isEqualTo("s-m10-04")
        assertThat(exact("m10 04")).isEqualTo("s-m10-04")
        assertThat(exact("M10/04")).isEqualTo("s-m10-04")
        assertThat(exact("m10.04")).isEqualTo("s-m10-04")
    }

    @Test fun `missing leading zero and missing separator`() {
        assertThat(exact("M10-4")).isEqualTo("s-m10-04")
        assertThat(exact("M104")).isEqualTo("s-m10-04")
        assertThat(exact("M1004")).isEqualTo("s-m10-04")
        assertThat(exact("m-10-04")).isEqualTo("s-m10-04")
        assertThat(exact("PHY12")).isEqualTo("s-phy-12")
        assertThat(exact("hsc26 7")).isEqualTo("s-hsc-07")
    }

    @Test fun `code embedded in a sentence`() {
        assertThat(exact("M10-04 Rahim")).isEqualTo("s-m10-04")
        assertThat(exact("Fee for M10-12 March")).isEqualTo("s-m10-12")
    }

    @Test fun `unknown or empty references do not match`() {
        assertThat(matcher.match(null)).isInstanceOf(RefMatch.None::class.java)
        assertThat(matcher.match("  ")).isInstanceOf(RefMatch.None::class.java)
        assertThat(matcher.match("M10-99")).isInstanceOf(RefMatch.None::class.java)
        assertThat(matcher.match("Rahim")).isInstanceOf(RefMatch.None::class.java)
        assertThat(matcher.match("M11-04")).isInstanceOf(RefMatch.None::class.java)
    }

    @Test fun `two possible students is ambiguous and never guessed`() {
        val m = RefCodeMatcher(
            listOf(
                StudentKey("a", "M10-04", "M10", 4),
                StudentKey("b", "M1-04", "M1", 4),
            ),
        )
        val r = m.match("M104")
        assertThat(r).isInstanceOf(RefMatch.Ambiguous::class.java)
        assertThat((r as RefMatch.Ambiguous).studentIds).containsExactly("a", "b")
        // Explicit separators remove the ambiguity.
        assertThat((m.match("M10-4") as RefMatch.Exact).studentId).isEqualTo("a")
        assertThat((m.match("M1-04") as RefMatch.Exact).studentId).isEqualTo("b")
    }

    @Test fun `two different refs in one message is ambiguous`() {
        assertThat(matcher.match("M10-04 and M10-12")).isInstanceOf(RefMatch.Ambiguous::class.java)
    }
}
