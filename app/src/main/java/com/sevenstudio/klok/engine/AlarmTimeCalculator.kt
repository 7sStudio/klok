package com.sevenstudio.klok.engine

import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.GroupWithAlarms
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.roundToInt

/**
 * Pure, deterministic alarm trigger calculation supporting one-shot, weekday repeat schedules,
 * DST transitions, midnight rollovers, active snoozes, per-alarm skips, group skips,
 * offline public holiday auto-skip, and group master toggles.
 */
object AlarmTimeCalculator {

    private const val MAX_SEARCH_DAYS = 35

    /**
     * Returns the start of tomorrow (00:00:00.000 local time) in epoch millis.
     * Used as the skip deadline for "Skip rest" so alarms
     * are silenced for the remainder of today and automatically arm again tomorrow.
     */
    fun endOfTodayEpochMillis(nowEpochMillis: Long, zoneId: ZoneId): Long {
        val nowZoned = Instant.ofEpochMilli(nowEpochMillis).atZone(zoneId)
        return nowZoned.toLocalDate()
            .plusDays(1)
            .atStartOfDay(zoneId)
            .toInstant()
            .toEpochMilli()
    }

    /**
     * Computes the next trigger timestamp in epoch millis for [alarm] belonging to [group],
     * or null when either the group master toggle or individual alarm toggle is disabled.
     *
     * When [group.skipPublicHolidays] is enabled and [holidayCountryCode] is non-blank,
     * repeating alarms automatically advance past national public holidays.
     */
    fun computeNextTriggerEpochMillis(
        alarm: AlarmItem,
        group: AlarmGroup,
        nowEpochMillis: Long,
        zoneId: ZoneId,
        holidayCountryCode: String = "",
    ): Long? {
        if (!group.isEnabled || !alarm.isEnabled) {
            return null
        }

        val effectiveSkippedUntil = listOfNotNull(
            group.skippedUntilEpochMillis,
            alarm.skippedUntilEpochMillis,
        ).maxOrNull()

        // Active snooze takes precedence unless the group/alarm is skipped past the snooze time.
        val snoozedUntil = alarm.snoozedUntilEpochMillis
        if (snoozedUntil != null && snoozedUntil > nowEpochMillis) {
            if (effectiveSkippedUntil == null || snoozedUntil >= effectiveSkippedUntil) {
                return snoozedUntil
            }
        }

        val effectiveSchedule = alarm.scheduleOverride ?: group.defaultSchedule
        val shouldSkipHolidays = !effectiveSchedule.isOneShot &&
            group.skipPublicHolidays &&
            holidayCountryCode.isNotBlank()
        val searchStartMillis = maxOf(nowEpochMillis, effectiveSkippedUntil ?: Long.MIN_VALUE)
        val startDate = Instant.ofEpochMilli(searchStartMillis).atZone(zoneId).toLocalDate()

        for (dayOffset in 0..MAX_SEARCH_DAYS) {
            val candidateDate = startDate.plusDays(dayOffset.toLong())
            if (!effectiveSchedule.isOneShot && candidateDate.dayOfWeek !in effectiveSchedule.days) {
                continue
            }
            if (shouldSkipHolidays && PublicHolidayCalendar.isPublicHoliday(candidateDate, holidayCountryCode)) {
                continue
            }

            // ZonedDateTime.of handles DST spring-forward gaps (shifts forward) and fall-back
            // overlaps (selects the earlier offset) deterministically.
            val candidateZoned = ZonedDateTime.of(candidateDate, alarm.localTime, zoneId)
            val candidateMillis = candidateZoned.toInstant().toEpochMilli()

            val strictlyAfterNow = candidateMillis > nowEpochMillis
            val satisfiesSkip = effectiveSkippedUntil == null || candidateMillis >= effectiveSkippedUntil

            if (strictlyAfterNow && satisfiesSkip) {
                return candidateMillis
            }
        }

        return null
    }

    /**
     * Returns enabled alarms in [groupWithAlarms] whose next scheduled trigger falls on today's
     * local date (strictly after [nowEpochMillis] and strictly before tomorrow 00:00 local time),
     * sorted chronologically by next trigger time.
     */
    fun getRemainingTodayAlarms(
        groupWithAlarms: GroupWithAlarms,
        nowEpochMillis: Long,
        zoneId: ZoneId,
        holidayCountryCode: String = "",
    ): List<AlarmItem> {
        if (!groupWithAlarms.group.isEnabled) return emptyList()
        val endOfToday = endOfTodayEpochMillis(nowEpochMillis, zoneId)

        return groupWithAlarms.alarms
            .mapNotNull { alarm ->
                val nextTrigger = computeNextTriggerEpochMillis(
                    alarm = alarm,
                    group = groupWithAlarms.group,
                    nowEpochMillis = nowEpochMillis,
                    zoneId = zoneId,
                    holidayCountryCode = holidayCountryCode,
                )
                if (nextTrigger != null && nextTrigger < endOfToday) {
                    alarm to nextTrigger
                } else {
                    null
                }
            }
            .sortedWith(compareBy<Pair<AlarmItem, Long>> { it.second }.thenBy { it.first.totalMinutesOfDay })
            .map { it.first }
    }

    /**
     * Computes the earliest next trigger across all enabled alarms in [group] & [alarms].
     */
    fun computeNextGroupTriggerEpochMillis(
        group: AlarmGroup,
        alarms: List<AlarmItem>,
        nowEpochMillis: Long,
        zoneId: ZoneId,
        holidayCountryCode: String = "",
    ): Long? {
        if (!group.isEnabled) return null
        return alarms
            .mapNotNull { alarm ->
                computeNextTriggerEpochMillis(
                    alarm = alarm,
                    group = group,
                    nowEpochMillis = nowEpochMillis,
                    zoneId = zoneId,
                    holidayCountryCode = holidayCountryCode,
                )
            }
            .minOrNull()
    }

    /**
     * Computes the next snooze duration in minutes.
     * When [decreasing] is true, steps down by 30% of [baseMinutes] per prior snooze
     * (e.g. 9m -> 6m -> 4m -> 1m), always strictly non-increasing and >= 1 minute.
     */
    fun computeNextSnoozeMinutes(
        baseMinutes: Int,
        currentSnoozeCount: Int,
        decreasing: Boolean,
    ): Int {
        val safeBase = baseMinutes.coerceAtLeast(1)
        if (!decreasing) return safeBase
        val safeCount = currentSnoozeCount.coerceAtLeast(0)
        return (safeBase * (1.0 - 0.30 * safeCount)).roundToInt().coerceAtLeast(1)
    }
}
