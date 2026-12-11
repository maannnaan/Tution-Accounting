package com.batchledger.app.core

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CoreTest {
    @Test fun `money parsing and formatting`() {
        assertThat(Money.parseTaka("1,500")).isEqualTo(150_000)
        assertThat(Money.parseTaka("Tk 1,500.50")).isEqualTo(150_050)
        assertThat(Money.parseTaka("৳ 2,00,000")).isEqualTo(20_000_000)
        assertThat(Money.parseTaka("abc")).isNull()
        assertThat(Money.parseTaka("-5")).isNull()
        assertThat(Money.plain(150_000)).isEqualTo("1,500")
        assertThat(Money.plain(10_000_000)).isEqualTo("1,00,000")
        assertThat(Money.plain(150_050)).isEqualTo("1,500.5")
        assertThat(Money.format(-20_000)).isEqualTo("-৳200")
        assertThat(Money.sms(150_000)).isEqualTo("Tk 1,500")
        assertThat(Money.editable(150_050)).isEqualTo("1500.5")
    }

    @Test fun `bangladeshi phone normalisation`() {
        assertThat(Phone.normalize("+880 1712-345678")).isEqualTo("01712345678")
        assertThat(Phone.normalize("8801712345678")).isEqualTo("01712345678")
        assertThat(Phone.normalize("1712345678")).isEqualTo("01712345678")
        assertThat(Phone.normalize("01212345678")).isNull()
        assertThat(Phone.normalize("0171234")).isNull()
        assertThat(Phone.toInternational("01712345678")).isEqualTo("8801712345678")
    }

    @Test fun `csv round trip`() {
        val rows = listOf(listOf("name", "note"), listOf("Rahim, Jr.", "said \"hi\""), listOf("Karim", "line1\nline2"))
        val parsed = Csv.parse(Csv.write(rows))
        assertThat(parsed).isEqualTo(rows)
    }

    @Test fun `academic year`() {
        val months = Periods.academicYear(java.time.YearMonth.of(2026, 2), startMonth = 7)
        assertThat(months.first()).isEqualTo(java.time.YearMonth.of(2025, 7))
        assertThat(months.last()).isEqualTo(java.time.YearMonth.of(2026, 6))
    }
}

class MoneyGroupingTest {
    @Test fun `lakh and crore grouping`() {
        assertThat(Money.plain(0)).isEqualTo("0")
        assertThat(Money.plain(99_900)).isEqualTo("999")
        assertThat(Money.plain(1_234_567_800)).isEqualTo("1,23,45,678")
        assertThat(Money.plain(150_005)).isEqualTo("1,500.05")
        assertThat(Money.plain(-150_000)).isEqualTo("-1,500")
    }
}
