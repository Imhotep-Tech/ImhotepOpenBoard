package com.imhoteptech.openboard.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

object DateUtils {
    private val isoFmt = DateTimeFormatter.ISO_LOCAL_DATE
    private val fullDateFmt = DateTimeFormatter.ofPattern("EEEE, MMM d, yyyy", Locale.getDefault())
    private val shortDateFmt = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())
    private val shortWithYearFmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())
    private val timeFmt = DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.getDefault())

    fun todayIso(): String = LocalDate.now().format(isoFmt)

    fun daysFromTodayIso(offsetDays: Long): String = LocalDate.now().plusDays(offsetDays).format(isoFmt)

    fun parseIso(iso: String): LocalDate? = runCatching { LocalDate.parse(iso, isoFmt) }.getOrNull()

    fun fullTodayLabel(): String = LocalDate.now().format(fullDateFmt)

    fun fullTomorrowLabel(): String = LocalDate.now().plusDays(1).format(fullDateFmt)

    fun friendlyLabel(iso: String): String {
        val date = parseIso(iso) ?: return iso
        val today = LocalDate.now()
        return when (date) {
            today -> "Today"
            today.plusDays(1) -> "Tomorrow"
            today.minusDays(1) -> "Yesterday"
            else -> if (date.year == today.year) date.format(shortDateFmt) else date.format(shortWithYearFmt)
        }
    }

    fun isOverdue(iso: String): Boolean {
        val date = parseIso(iso) ?: return false
        return date.isBefore(LocalDate.now())
    }

    /** Material 3 DatePicker uses UTC midnight milliseconds. */
    fun isoToUtcMillis(iso: String): Long {
        val date = parseIso(iso) ?: LocalDate.now()
        return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }

    fun utcMillisToIso(millis: Long): String {
        return Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().format(isoFmt)
    }

    fun formatTimestampMillis(millis: Long): String {
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(timeFmt)
    }
}
