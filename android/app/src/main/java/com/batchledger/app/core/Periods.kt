package com.batchledger.app.core

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Date helpers. Billing periods are [YearMonth]s stored as "yyyy-MM" strings (sortable). */
object Periods {
    val zone: ZoneId get() = ZoneId.systemDefault()
    private val periodKey = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)
    private val periodLabel = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)
    private val shortMonth = DateTimeFormatter.ofPattern("MMM", Locale.US)
    private val dateLabel = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.US)
    private val dateTimeLabel = DateTimeFormatter.ofPattern("dd MMM yyyy, h:mm a", Locale.US)
    private val smsDate = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.US)

    fun key(ym: YearMonth): String = ym.format(periodKey)
    fun parse(key: String): YearMonth = YearMonth.parse(key, periodKey)
    fun label(ym: YearMonth): String = ym.format(periodLabel)
    fun label(key: String): String = label(parse(key))
    fun shortLabel(ym: YearMonth): String = ym.format(shortMonth)

    fun current(): YearMonth = YearMonth.now(zone)
    fun today(): LocalDate = LocalDate.now(zone)

    fun months(from: YearMonth, toInclusive: YearMonth): List<YearMonth> {
        if (from > toInclusive) return emptyList()
        val out = ArrayList<YearMonth>()
        var m = from
        while (m <= toInclusive) { out += m; m = m.plusMonths(1) }
        return out
    }

    /** The 12 months of the academic year that contains [ym], given the start month (1..12). */
    fun academicYear(ym: YearMonth, startMonth: Int): List<YearMonth> {
        val startYear = if (ym.monthValue >= startMonth) ym.year else ym.year - 1
        val start = YearMonth.of(startYear, startMonth)
        return (0L until 12L).map { start.plusMonths(it) }
    }

    fun startOfDayMillis(date: LocalDate): Long = date.atStartOfDay(zone).toInstant().toEpochMilli()
    fun startOfMonthMillis(ym: YearMonth): Long = startOfDayMillis(ym.atDay(1))
    fun toDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    fun formatDate(millis: Long): String = toDate(millis).format(dateLabel)
    fun formatDate(date: LocalDate): String = date.format(dateLabel)
    fun formatDateTime(millis: Long): String = Instant.ofEpochMilli(millis).atZone(zone).format(dateTimeLabel)
    fun formatSmsDate(millis: Long): String = Instant.ofEpochMilli(millis).atZone(zone).format(smsDate)
}
