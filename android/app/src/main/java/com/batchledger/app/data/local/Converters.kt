package com.batchledger.app.data.local

import androidx.room.TypeConverter
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** Room type converters. Enums are stored by name by Room itself. */
class Converters {
    @TypeConverter fun localDateToEpochDay(value: LocalDate?): Long? = value?.toEpochDay()
    @TypeConverter fun epochDayToLocalDate(value: Long?): LocalDate? = value?.let(LocalDate::ofEpochDay)

    @TypeConverter fun localTimeToString(value: LocalTime?): String? = value?.toString()
    @TypeConverter fun stringToLocalTime(value: String?): LocalTime? = value?.takeIf { it.isNotBlank() }?.let(LocalTime::parse)

    @TypeConverter
    fun daysToString(value: Set<DayOfWeek>?): String =
        value.orEmpty().sortedBy { it.value }.joinToString(",") { it.name }

    @TypeConverter
    fun stringToDays(value: String?): Set<DayOfWeek> =
        value.orEmpty().split(',').mapNotNull { s -> s.trim().takeIf { it.isNotEmpty() }?.let { runCatching { DayOfWeek.valueOf(it) }.getOrNull() } }.toSet()
}
