package com.sevenstudio.klok.engine

import com.sevenstudio.klok.model.AlarmTriggerPayload
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NightTest {
    private val zone: ZoneId = ZoneId.of("Europe/Paris")
    private fun at(day: Int, hour: Int, minute: Int = 0) =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun alarm(at: Long, early: Int = 0) = AlarmTriggerPayload(
        alarmId = at, groupId = 1L, groupName = "Workday", scheduledHour = 6, scheduledMinute = 45, triggerEpochMillis = at,
        earlyMinutes = early, earlyReason = if (early > 0) "snow" else "",
    )

    private fun check(battery: Int, plugged: Boolean = false, canRing: Boolean = true, early: Int = 0) = Goodnight.check(
        alarm(at(17, 6, 45), early), "Workday", "6:45 am", at(16, 21), zone, battery, plugged, canRing,
    )

    @Test
    fun saysAllSet() {
        assertEquals("6:45 am tomorrow, all set", check(80).title)
        assertEquals("Workday, in 9 h 45 min", check(80).text)
        assertEquals("Workday, 15 min earlier: snow, in 9 h 45 min", check(80, early = 15).text)
    }

    @Test
    fun warnsOnlyWhenTheBatteryMayNotLast() {
        val needed = Goodnight.batteryNeededPercent(at(16, 21), at(17, 6, 45))
        assertEquals(25, needed)
        assertEquals(NightCheck.Problem.NONE, check(needed).problem)
        assertEquals(NightCheck.Problem.BATTERY, check(needed - 1).problem)
        assertEquals("24% may not last until 6:45 am tomorrow.", check(needed - 1).text)
        assertEquals(NightCheck.Problem.NONE, check(5, plugged = true).problem)
        assertEquals(NightCheck.Problem.CANNOT_RING, check(5, canRing = false).problem)
    }

    @Test
    fun speaksOfTheAlarmThatEndsTheNight() {
        val now = at(16, 21)
        val pill = alarm(at(16, 22))
        val morning = alarm(at(17, 6, 45))
        assertEquals(morning, Goodnight.nextAlarm(listOf(pill, morning, alarm(at(17, 7))), now, zone))
        assertEquals(pill, Goodnight.nextAlarm(listOf(pill), now, zone))
        assertNull(Goodnight.nextAlarm(listOf(alarm(at(18, 6, 45))), now, zone))
    }

    @Test
    fun knowsWhenTheEveningBeginsAndTheNightEnds() {
        assertEquals(at(16, 21), Evening.nextEvening(at(16, 20, 59), zone, 21))
        assertEquals(at(17, 21), Evening.nextEvening(at(16, 21), zone, 21))
        assertTrue(Evening.isNight(at(17, 2), zone, 21))
        assertTrue(Evening.isNight(at(16, 21), zone, 21))
        assertFalse(Evening.isNight(at(17, 5), zone, 21))
        assertEquals(at(17, 9), Evening.morningAfter(listOf(alarm(at(17, 6, 45))), at(16, 22), zone))
        assertEquals(at(17, 11, 30), Evening.morningAfter(listOf(alarm(at(17, 10, 30))), at(16, 22), zone))
        assertEquals(at(17, 9), Evening.morningAfter(emptyList(), at(17, 1), zone))
    }

    @Test
    fun aPhoneLaidOnItsFaceIsNoticed() {
        val detector = FaceDownDetector()
        assertFalse(detector.onReading(0f, 0f, -9.8f, covered = true, nowMs = 0))
        assertFalse(detector.onReading(0.05f, 0f, -9.75f, covered = true, nowMs = 1_000))
        assertTrue(detector.onReading(0f, 0.05f, -9.8f, covered = true, nowMs = 2_000))
    }

    @Test
    fun aPhoneReadInBedOrCarriedIsNot() {
        val detector = FaceDownDetector()
        // Held above the face: upside down, but not covered.
        for (t in 0L..5_000L step 200) assertFalse(detector.onReading(0f, 0f, -9.8f, covered = false, nowMs = t))
        // In a hand or on someone's stomach it never lies quite still.
        for (t in 0L..5_000L step 200) {
            val sway = if ((t / 200) % 2 == 0L) 0.35f else -0.35f
            assertFalse(detector.onReading(sway, 0f, -9.7f, covered = true, nowMs = t))
        }
        // In a pocket: covered, still, but upright.
        for (t in 0L..5_000L step 200) assertFalse(detector.onReading(0f, 9.7f, -1f, covered = true, nowMs = t))
    }
}
