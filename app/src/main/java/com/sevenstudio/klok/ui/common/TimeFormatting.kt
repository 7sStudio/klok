package com.sevenstudio.klok.ui.common

import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.GroupWithAlarms
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

data class FormattedTimeParts(
    val clockText: String,
    val meridiem: String?,
) {
    val fullText: String get() = if (meridiem != null) "$clockText $meridiem" else clockText
}

object TimeFormatting {
    private val formatter24 = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
    private val formatter12Clock = DateTimeFormatter.ofPattern("h:mm", Locale.getDefault())
    private val formatter12Meridiem = DateTimeFormatter.ofPattern("a", Locale.getDefault())
    private val dayOfWeekFormatter = DateTimeFormatter.ofPattern("EEE", Locale.getDefault())
    private val shortDateFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())

    fun formatTimeParts(time: LocalTime, use24Hour: Boolean): FormattedTimeParts {
        return if (use24Hour) {
            FormattedTimeParts(clockText = time.format(formatter24), meridiem = null)
        } else {
            FormattedTimeParts(
                clockText = time.format(formatter12Clock),
                meridiem = time.format(formatter12Meridiem).lowercase(Locale.getDefault()),
            )
        }
    }

    fun formatTime(time: LocalTime, use24Hour: Boolean): String =
        formatTimeParts(time, use24Hour).fullText

    fun formatTime(hour: Int, minute: Int, use24Hour: Boolean): String =
        formatTime(LocalTime.of(hour, minute), use24Hour)

    fun formatCompactTimeRange(alarms: List<AlarmItem>, use24Hour: Boolean): String {
        if (alarms.isEmpty()) return "No alarms"
        var minAlarm = alarms[0]
        var maxAlarm = alarms[0]
        for (i in 1 until alarms.size) {
            val item = alarms[i]
            if (item.totalMinutesOfDay < minAlarm.totalMinutesOfDay) minAlarm = item
            if (item.totalMinutesOfDay > maxAlarm.totalMinutesOfDay) maxAlarm = item
        }
        val first = minAlarm.localTime
        val last = maxAlarm.localTime
        return if (alarms.size == 1 || first == last) {
            formatTime(first, use24Hour)
        } else {
            val firstParts = formatTimeParts(first, use24Hour)
            val lastParts = formatTimeParts(last, use24Hour)
            if (!use24Hour && firstParts.meridiem == lastParts.meridiem && lastParts.meridiem != null) {
                "${firstParts.clockText}\u2013${lastParts.clockText} ${lastParts.meridiem}"
            } else {
                "${firstParts.fullText}\u2013${lastParts.fullText}"
            }
        }
    }

    /**
     * Clean, decluttered group metadata without truncated time ranges: e.g. "6 alarms · Mon–Fri".
     */
    fun formatGroupCountSubtitle(groupWithAlarms: GroupWithAlarms): String {
        val count = groupWithAlarms.totalAlarmCount
        val countLabel = when (count) {
            0 -> "No alarms"
            1 -> "1 alarm"
            else -> "$count alarms"
        }
        return "$countLabel \u00B7 ${groupWithAlarms.group.defaultSchedule.shortLabel()}"
    }

    /**
     * Formats countdown like "in 6h 42m", "in 14m", "in < 1m", or "in 2d 4h".
     */
    fun formatCountdown(triggerEpochMillis: Long, nowEpochMillis: Long): String {
        val diffMillis = max(0L, triggerEpochMillis - nowEpochMillis)
        val totalMinutes = (diffMillis + 59_999L) / 60_000L
        if (diffMillis < 60_000L) return "in < 1m"
        val days = totalMinutes / (24 * 60)
        val hours = (totalMinutes % (24 * 60)) / 60
        val minutes = totalMinutes % 60
        return when {
            days > 0 && hours > 0 -> "in ${days}d ${hours}h"
            days > 0 -> "in ${days}d"
            hours > 0 && minutes > 0 -> "in ${hours}h ${minutes}m"
            hours > 0 -> "in ${hours}h"
            else -> "in ${minutes}m"
        }
    }

    /** The same countdown in words that read aloud well: "in 8 h 12 min". */
    fun spellCountdown(triggerEpochMillis: Long, nowEpochMillis: Long): String {
        val totalMinutes = (max(0L, triggerEpochMillis - nowEpochMillis) + 59_999L) / 60_000L
        val days = totalMinutes / 1440
        val hours = totalMinutes % 1440 / 60
        val minutes = totalMinutes % 60
        return when {
            totalMinutes <= 1L -> "in a minute"
            days > 0 -> "in $days ${if (days == 1L) "day" else "days"}" + if (hours > 0) " $hours h" else ""
            hours > 0 -> "in $hours h" + if (minutes > 0) " $minutes min" else ""
            else -> "in $minutes min"
        }
    }

    /** "Today", "Tomorrow" or the full name of the day. */
    fun dayName(epochMillis: Long, nowEpochMillis: Long, zoneId: ZoneId): String {
        val today = Instant.ofEpochMilli(nowEpochMillis).atZone(zoneId).toLocalDate()
        val date = Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate()
        return when {
            date == today -> "Today"
            date == today.plusDays(1) -> "Tomorrow"
            date.isBefore(today.plusDays(7)) -> date.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))
            else -> date.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))
        }
    }

    fun formatRelativeDayAndTime(
        triggerEpochMillis: Long,
        nowEpochMillis: Long,
        zoneId: ZoneId,
        use24Hour: Boolean,
    ): String {
        val nowDate = Instant.ofEpochMilli(nowEpochMillis).atZone(zoneId).toLocalDate()
        val triggerZdt = Instant.ofEpochMilli(triggerEpochMillis).atZone(zoneId)
        val triggerDate = triggerZdt.toLocalDate()
        val dayPrefix = when (triggerDate) {
            nowDate -> "Today"
            nowDate.plusDays(1) -> "Tomorrow"
            else -> triggerZdt.format(dayOfWeekFormatter)
        }
        return "$dayPrefix \u00B7 ${formatTime(triggerZdt.toLocalTime(), use24Hour)}"
    }

    /**
     * Formats the real resume day for a skipped/paused group (never lies "Resumes tomorrow" on Friday).
     */
    fun formatResumeLabel(
        nextTriggerEpochMillis: Long?,
        skippedUntilEpochMillis: Long?,
        nowEpochMillis: Long,
        zoneId: ZoneId,
    ): String {
        val nowDate = Instant.ofEpochMilli(nowEpochMillis).atZone(zoneId).toLocalDate()
        val targetMillis = nextTriggerEpochMillis ?: skippedUntilEpochMillis ?: return "Skipped today"
        val targetZdt = Instant.ofEpochMilli(targetMillis).atZone(zoneId)
        val targetDate = targetZdt.toLocalDate()
        return when {
            targetDate == nowDate.plusDays(1) -> "Resumes tomorrow"
            targetDate.isAfter(nowDate.plusDays(6)) -> "Resumes ${targetZdt.format(shortDateFormatter)}"
            targetDate.isAfter(nowDate) -> "Resumes ${targetZdt.format(dayOfWeekFormatter)}"
            else -> "Skipped today"
        }
    }

    fun formatShortDate(epochMillis: Long, zoneId: ZoneId): String =
        Instant.ofEpochMilli(epochMillis).atZone(zoneId).format(shortDateFormatter)

    fun formatCrescendoLabel(seconds: Int): String = when {
        seconds <= 0 -> "Off"
        seconds < 60 -> "${seconds}s"
        seconds % 60 == 0 -> "${seconds / 60}m"
        else -> "${seconds}s"
    }

    fun formatSnoozeLabel(minutes: Int): String = "$minutes min"

    fun formatAutoSilenceLabel(minutes: Int): String = if (minutes <= 0) "Never" else "$minutes min"

    fun formatPreAlarmLabel(minutes: Int): String = when {
        minutes <= 0 -> "Off"
        minutes < 60 -> "${minutes}m before"
        minutes % 60 == 0 -> "${minutes / 60}h before"
        else -> "${minutes}m before"
    }

    fun formatRingsInLabel(
        triggerEpochMillis: Long,
        nowEpochMillis: Long,
        zoneId: ZoneId,
        prefix: String = "Rings in",
    ): String {
        val raw = formatCountdown(triggerEpochMillis, nowEpochMillis).removePrefix("in ")
        val nowDate = Instant.ofEpochMilli(nowEpochMillis).atZone(zoneId).toLocalDate()
        val triggerZdt = Instant.ofEpochMilli(triggerEpochMillis).atZone(zoneId)
        val triggerDate = triggerZdt.toLocalDate()
        return if (triggerDate.isAfter(nowDate.plusDays(1))) {
            "$prefix $raw \u00B7 ${triggerZdt.format(dayOfWeekFormatter)}"
        } else {
            "$prefix $raw"
        }
    }

    fun formatDecreasingSnoozePreview(baseMinutes: Int): String {
        val steps = (0..2).map { step ->
            (baseMinutes * (1.0 - 0.30 * step)).roundToInt().coerceAtLeast(1)
        }
        return steps.joinToString(" \u2192 ") { "${it}m" }
    }

    fun formatFileSize(bytes: Long): String = when {
        bytes <= 0L -> ""
        bytes >= 1_048_576L -> String.format(Locale.getDefault(), "%.1f MB", bytes / 1_048_576f)
        bytes >= 1024L -> String.format(Locale.getDefault(), "%.0f KB", bytes / 1024f)
        else -> "$bytes B"
    }
}
