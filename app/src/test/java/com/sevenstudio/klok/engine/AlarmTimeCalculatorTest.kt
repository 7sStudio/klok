package com.sevenstudio.klok.engine

import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.model.RepeatSchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmTimeCalculatorTest {

    private val nyZone: ZoneId = ZoneId.of("America/New_York")
    private val utcZone: ZoneId = ZoneId.of("UTC")

    private fun epoch(year: Int, month: Int, day: Int, hour: Int, minute: Int, zone: ZoneId = utcZone): Long =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun disabledGroupOrDisabledAlarm_returnsNull() {
        val now = epoch(2026, 6, 10, 6, 0) // Wednesday
        val groupOff = AlarmGroup(id = 1, name = "Workday", isEnabled = false, defaultSchedule = RepeatSchedule.DAILY)
        val alarmOn = AlarmItem(id = 10, groupId = 1, hour = 7, minute = 23, isEnabled = true)

        assertNull(AlarmTimeCalculator.computeNextTriggerEpochMillis(alarmOn, groupOff, now, utcZone))

        val groupOn = groupOff.copy(isEnabled = true)
        val alarmOff = alarmOn.copy(isEnabled = false)
        assertNull(AlarmTimeCalculator.computeNextTriggerEpochMillis(alarmOff, groupOn, now, utcZone))
    }

    @Test
    fun oneShotAlarm_schedulesTodayIfFuture_elseTomorrow() {
        val group = AlarmGroup(id = 1, name = "Nap", isEnabled = true, defaultSchedule = RepeatSchedule.ONCE)
        val alarm = AlarmItem(id = 10, groupId = 1, hour = 7, minute = 23, isEnabled = true)

        // 07:00 -> fires today 07:23
        val before = epoch(2026, 6, 10, 7, 0)
        assertEquals(
            epoch(2026, 6, 10, 7, 23),
            AlarmTimeCalculator.computeNextTriggerEpochMillis(alarm, group, before, utcZone),
        )

        // Exact firing millisecond 07:23:00.000 -> must advance to tomorrow 07:23 (strictly after now)
        val exact = epoch(2026, 6, 10, 7, 23)
        assertEquals(
            epoch(2026, 6, 11, 7, 23),
            AlarmTimeCalculator.computeNextTriggerEpochMillis(alarm, group, exact, utcZone),
        )
    }

    @Test
    fun weekdayRepeat_fridayAfterAlarm_skipsWeekendToMonday() {
        // 2026-06-12 is Friday
        val fridayMorningAfter = epoch(2026, 6, 12, 8, 0)
        val group = AlarmGroup(id = 1, name = "Work", isEnabled = true, defaultSchedule = RepeatSchedule.WEEKDAYS)
        val alarm = AlarmItem(id = 10, groupId = 1, hour = 7, minute = 23, isEnabled = true)

        val next = AlarmTimeCalculator.computeNextTriggerEpochMillis(alarm, group, fridayMorningAfter, utcZone)
        // Monday 2026-06-15 07:23
        assertEquals(epoch(2026, 6, 15, 7, 23), next)
    }

    @Test
    fun perAlarmScheduleOverride_takesPrecedenceOverGroupDefault() {
        // 2026-06-12 is Friday 08:00; group is WEEKDAYS, alarm override is SATURDAY only
        val now = epoch(2026, 6, 12, 8, 0)
        val group = AlarmGroup(id = 1, name = "Work", isEnabled = true, defaultSchedule = RepeatSchedule.WEEKDAYS)
        val alarm = AlarmItem(
            id = 10,
            groupId = 1,
            hour = 9,
            minute = 0,
            isEnabled = true,
            scheduleOverride = RepeatSchedule(setOf(DayOfWeek.SATURDAY)),
        )

        val next = AlarmTimeCalculator.computeNextTriggerEpochMillis(alarm, group, now, utcZone)
        // Saturday 2026-06-13 09:00
        assertEquals(epoch(2026, 6, 13, 9, 0), next)
    }

    @Test
    fun dstSpringForward_alarmInSkippedHourStillFiresWithoutSkippingDay() {
        // US DST spring forward: Sunday 2026-03-08, clocks jump 02:00 -> 03:00 in America/New_York
        val saturdayNight = epoch(2026, 3, 7, 23, 0, nyZone)
        val group = AlarmGroup(id = 1, name = "Early", isEnabled = true, defaultSchedule = RepeatSchedule.DAILY)
        val alarm = AlarmItem(id = 10, groupId = 1, hour = 2, minute = 30, isEnabled = true)

        val next = AlarmTimeCalculator.computeNextTriggerEpochMillis(alarm, group, saturdayNight, nyZone)
        assertNotNull(next)
        val zoned = Instant.ofEpochMilli(next!!).atZone(nyZone)
        assertEquals(LocalDate.of(2026, 3, 8), zoned.toLocalDate())
        // Java ZonedDateTime shifts gap 02:30 -> 03:30 EDT
        assertEquals(LocalTime.of(3, 30), zoned.toLocalTime())
    }

    @Test
    fun dstFallBack_alarmInRepeatedHourFiresOnceAtEarlierOffset() {
        // US DST fall back: Sunday 2026-11-01, 01:00..02:00 repeats in America/New_York
        val beforeFirst130 = ZonedDateTime.of(2026, 11, 1, 0, 30, 0, 0, nyZone).toInstant().toEpochMilli()
        val group = AlarmGroup(id = 1, name = "Early", isEnabled = true, defaultSchedule = RepeatSchedule.DAILY)
        val alarm = AlarmItem(id = 10, groupId = 1, hour = 1, minute = 30, isEnabled = true)

        val firstFire = AlarmTimeCalculator.computeNextTriggerEpochMillis(alarm, group, beforeFirst130, nyZone)!!
        val firstZoned = Instant.ofEpochMilli(firstFire).atZone(nyZone)
        assertEquals(LocalDate.of(2026, 11, 1), firstZoned.toLocalDate())
        assertEquals(LocalTime.of(1, 30), firstZoned.toLocalTime())

        // After first 01:30 EDT fires (e.g. 15 minutes later), it must NOT fire a second time on Nov 1!
        val afterFirst130 = firstFire + 15 * 60_000L
        val secondFire = AlarmTimeCalculator.computeNextTriggerEpochMillis(alarm, group, afterFirst130, nyZone)!!
        val secondZoned = Instant.ofEpochMilli(secondFire).atZone(nyZone)
        assertEquals(LocalDate.of(2026, 11, 2), secondZoned.toLocalDate())
        assertEquals(LocalTime.of(1, 30), secondZoned.toLocalTime())
    }

    @Test
    fun activeSnooze_takesPrecedenceUnlessGroupSkippedPastSnooze() {
        val now = epoch(2026, 6, 10, 7, 25)
        val snoozeTime = epoch(2026, 6, 10, 7, 34)
        val group = AlarmGroup(id = 1, name = "Workday", isEnabled = true, defaultSchedule = RepeatSchedule.WEEKDAYS)
        val snoozedAlarm = AlarmItem(
            id = 10,
            groupId = 1,
            hour = 7,
            minute = 23,
            isEnabled = true,
            snoozedUntilEpochMillis = snoozeTime,
            currentSnoozeCount = 1,
        )

        assertEquals(
            snoozeTime,
            AlarmTimeCalculator.computeNextTriggerEpochMillis(snoozedAlarm, group, now, utcZone),
        )

        // If the group is skipped until tomorrow 00:00, snooze for today is ignored and tomorrow 07:23 is returned.
        val endOfToday = AlarmTimeCalculator.endOfTodayEpochMillis(now, utcZone)
        val skippedGroup = group.copy(skippedUntilEpochMillis = endOfToday)
        assertEquals(
            epoch(2026, 6, 11, 7, 23),
            AlarmTimeCalculator.computeNextTriggerEpochMillis(snoozedAlarm, skippedGroup, now, utcZone),
        )
    }

    @Test
    fun imAwakeSkipRemainingInGroup_silencesRestOfTodayAndResumesTomorrow() {
        // Wednesday 2026-06-10 at 07:25:00
        val now = epoch(2026, 6, 10, 7, 25)
        val group = AlarmGroup(id = 1, name = "Morning Cluster", isEnabled = true, defaultSchedule = RepeatSchedule.WEEKDAYS)
        val alarms = listOf(
            AlarmItem(id = 1, groupId = 1, hour = 7, minute = 23, isEnabled = true),
            AlarmItem(id = 2, groupId = 1, hour = 7, minute = 25, isEnabled = true),
            AlarmItem(id = 3, groupId = 1, hour = 7, minute = 27, isEnabled = true),
            AlarmItem(id = 4, groupId = 1, hour = 7, minute = 30, isEnabled = true),
            AlarmItem(id = 5, groupId = 1, hour = 8, minute = 0, isEnabled = true),
            AlarmItem(id = 6, groupId = 1, hour = 8, minute = 50, isEnabled = true),
        )

        // Before "I'm Awake": 4 alarms remain today (7:27, 7:30, 8:00, 8:50)
        val remainingBefore = AlarmTimeCalculator.getRemainingTodayAlarms(
            GroupWithAlarms(group, alarms),
            now,
            utcZone,
        )
        assertEquals(listOf(3L, 4L, 5L, 6L), remainingBefore.map { it.id })

        // User taps "I'm Awake" -> skippedUntil = Thursday 00:00:00
        val endOfToday = AlarmTimeCalculator.endOfTodayEpochMillis(now, utcZone)
        val skippedGroup = group.copy(skippedUntilEpochMillis = endOfToday)

        val remainingAfter = AlarmTimeCalculator.getRemainingTodayAlarms(
            GroupWithAlarms(skippedGroup, alarms),
            now,
            utcZone,
        )
        assertTrue(remainingAfter.isEmpty())

        // Every alarm is still armed automatically for Thursday!
        assertEquals(
            epoch(2026, 6, 11, 7, 27),
            AlarmTimeCalculator.computeNextTriggerEpochMillis(alarms[2], skippedGroup, now, utcZone),
        )
        assertEquals(
            epoch(2026, 6, 11, 8, 50),
            AlarmTimeCalculator.computeNextTriggerEpochMillis(alarms[5], skippedGroup, now, utcZone),
        )
    }

    @Test
    fun midnightAlarm_withSkipUntilTomorrowMidnight_stillRingsAtTomorrowMidnight() {
        val now = epoch(2026, 6, 10, 23, 50)
        val endOfToday = AlarmTimeCalculator.endOfTodayEpochMillis(now, utcZone) // 2026-06-11 00:00:00
        val group = AlarmGroup(
            id = 1,
            name = "Night Shift",
            isEnabled = true,
            defaultSchedule = RepeatSchedule.DAILY,
            skippedUntilEpochMillis = endOfToday,
        )
        val midnightAlarm = AlarmItem(id = 1, groupId = 1, hour = 0, minute = 0, isEnabled = true)

        assertEquals(
            epoch(2026, 6, 11, 0, 0),
            AlarmTimeCalculator.computeNextTriggerEpochMillis(midnightAlarm, group, now, utcZone),
        )
    }

    @Test
    fun perAlarmOneTimeSkip_skipsOnlyNextOccurrence() {
        val now = epoch(2026, 6, 10, 7, 0) // Wednesday
        val group = AlarmGroup(id = 1, name = "Daily", isEnabled = true, defaultSchedule = RepeatSchedule.DAILY)
        val today727 = epoch(2026, 6, 10, 7, 27)
        val skippedAlarm = AlarmItem(
            id = 3,
            groupId = 1,
            hour = 7,
            minute = 27,
            isEnabled = true,
            skippedUntilEpochMillis = today727 + 1L,
        )

        assertEquals(
            epoch(2026, 6, 11, 7, 27),
            AlarmTimeCalculator.computeNextTriggerEpochMillis(skippedAlarm, group, now, utcZone),
        )
    }

    @Test
    fun computeNextSnoozeMinutes_handlesDecreasingAndFlatIntervals() {
        // Flat snooze stays constant
        assertEquals(9, AlarmTimeCalculator.computeNextSnoozeMinutes(9, 0, decreasing = false))
        assertEquals(9, AlarmTimeCalculator.computeNextSnoozeMinutes(9, 1, decreasing = false))
        assertEquals(9, AlarmTimeCalculator.computeNextSnoozeMinutes(9, 3, decreasing = false))

        // Decreasing snooze (9m -> 6m -> 4m -> 1m -> 1m)
        assertEquals(9, AlarmTimeCalculator.computeNextSnoozeMinutes(9, 0, decreasing = true))
        assertEquals(6, AlarmTimeCalculator.computeNextSnoozeMinutes(9, 1, decreasing = true))
        assertEquals(4, AlarmTimeCalculator.computeNextSnoozeMinutes(9, 2, decreasing = true))
        assertEquals(1, AlarmTimeCalculator.computeNextSnoozeMinutes(9, 3, decreasing = true))
        assertEquals(1, AlarmTimeCalculator.computeNextSnoozeMinutes(9, 5, decreasing = true))

        // Decreasing snooze (10m -> 7m -> 4m -> 1m)
        assertEquals(10, AlarmTimeCalculator.computeNextSnoozeMinutes(10, 0, decreasing = true))
        assertEquals(7, AlarmTimeCalculator.computeNextSnoozeMinutes(10, 1, decreasing = true))
        assertEquals(4, AlarmTimeCalculator.computeNextSnoozeMinutes(10, 2, decreasing = true))
        assertEquals(1, AlarmTimeCalculator.computeNextSnoozeMinutes(10, 3, decreasing = true))
    }
}
