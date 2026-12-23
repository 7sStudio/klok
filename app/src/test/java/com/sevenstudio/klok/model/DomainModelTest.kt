package com.sevenstudio.klok.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalTime

class DomainModelTest {

    @Test
    fun repeatSchedule_bitmaskRoundTrip() {
        val schedule = RepeatSchedule(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY))
        val restored = RepeatSchedule.fromBitmask(schedule.toBitmask())
        assertEquals(schedule, restored)
        assertEquals(RepeatPreset.CUSTOM, restored.preset)
        assertEquals("Mon, Wed, Fri", restored.shortLabel())
    }

    @Test
    fun sequenceSpec_intervalBurstExpandsCorrectly() {
        val spec = SequenceSpec.IntervalBurst(
            startHour = 7,
            startMinute = 23,
            intervalMinutes = 2,
            count = 4,
        )
        assertEquals(
            listOf(
                LocalTime.of(7, 23),
                LocalTime.of(7, 25),
                LocalTime.of(7, 27),
                LocalTime.of(7, 29),
            ),
            spec.expandTimes(),
        )
    }

    @Test
    fun sequenceSpec_parseQuickTimesHandlesMorningCluster() {
        val parsed = SequenceSpec.parseQuickTimes("7:23, 7:25, 7:27, 7:30, 8:00, 8:50")
        assertEquals(
            listOf(
                LocalTime.of(7, 23),
                LocalTime.of(7, 25),
                LocalTime.of(7, 27),
                LocalTime.of(7, 30),
                LocalTime.of(8, 0),
                LocalTime.of(8, 50),
            ),
            parsed,
        )
    }

    @Test
    fun reliabilityStatus_detectsCriticalAndWarningIssues() {
        val silent = ReliabilityStatus(canRingInTotalSilence = false)
        assertFalse("a missing Total silence permission must never read as all clear", silent.isFullyHealthy)
        assertFalse(silent.hasCriticalIssues)
        assertTrue(silent.shouldOfferTotalSilence)
        assertFalse(silent.nextAlarmWillBeMuted)
        assertTrue(silent.copy(alarmsSilencedByDnd = true, totalSilenceOfferDismissed = true).nextAlarmWillBeMuted)
        assertFalse(silent.copy(totalSilenceOfferDismissed = true).shouldOfferTotalSilence)
        assertFalse(ReliabilityStatus(alarmsSilencedByDnd = true).nextAlarmWillBeMuted)

        assertTrue(silent.copy(totalSilenceAttempted = true).needsRestrictedSettingsHelp)
        assertFalse(ReliabilityStatus(totalSilenceAttempted = true).needsRestrictedSettingsHelp)

        val healthy = ReliabilityStatus()
        assertTrue(healthy.isFullyHealthy)
        assertFalse(healthy.hasCriticalIssues)

        val broken = ReliabilityStatus(
            canScheduleExactAlarms = false,
            notificationsEnabled = false,
            alarmStreamVolume = 0,
            alarmStreamMaxVolume = 7,
            alarmVolumeFloorEnabled = false,
        )
        assertTrue(broken.hasCriticalIssues)
        assertEquals(3, broken.issues.size)
    }

    @Test
    fun alarmWithGroup_resolvesProgressiveVolumeAndSpokenTimeOverrides() {
        val group = AlarmGroup(
            id = 1L,
            name = "Morning",
            progressiveVolumeEnabled = true,
            progressiveStartPercent = 20,
            progressiveMaxPercent = 85,
            spokenTimeEnabled = false,
        )
        val inheriting = AlarmWithGroup(
            alarm = AlarmItem(id = 10L, groupId = 1L, hour = 7, minute = 23),
            group = group,
        )
        assertTrue(inheriting.effectiveProgressiveVolumeEnabled)
        assertEquals(20, inheriting.effectiveProgressiveStartPercent)
        assertEquals(85, inheriting.effectiveProgressiveMaxPercent)
        assertFalse(inheriting.effectiveSpokenTimeEnabled)

        val overridden = AlarmWithGroup(
            alarm = AlarmItem(
                id = 11L,
                groupId = 1L,
                hour = 7,
                minute = 25,
                progressiveVolumeEnabledOverride = true,
                progressiveStartPercentOverride = 60,
                progressiveMaxPercentOverride = 40, // clamped to >= start
                spokenTimeOverride = true,
                deleteAfterRing = true,
            ),
            group = group,
        )
        assertEquals(60, overridden.effectiveProgressiveStartPercent)
        assertEquals(60, overridden.effectiveProgressiveMaxPercent)
        assertTrue(overridden.effectiveSpokenTimeEnabled)
        assertTrue(overridden.alarm.deleteAfterRing)
    }

    @Test
    fun alarmWithGroup_resolvesVibrationPatternAndSunriseMinutes() {
        val group = AlarmGroup(
            id = 2L,
            name = "Workday",
            vibrationPattern = VibrationPattern.HEARTBEAT,
            sunriseMinutes = 15,
            skipPublicHolidays = true,
            isStandalone = false,
        )
        val inheriting = AlarmWithGroup(
            alarm = AlarmItem(id = 20L, groupId = 2L, hour = 7, minute = 0),
            group = group,
        )
        assertEquals(VibrationPattern.HEARTBEAT, inheriting.effectiveVibrationPattern)
        assertEquals(15, inheriting.effectiveSunriseMinutes)

        val overridden = AlarmWithGroup(
            alarm = AlarmItem(
                id = 21L,
                groupId = 2L,
                hour = 7,
                minute = 15,
                vibrationPatternOverride = VibrationPattern.STRONG,
            ),
            group = group,
        )
        assertEquals(VibrationPattern.STRONG, overridden.effectiveVibrationPattern)
    }
}
