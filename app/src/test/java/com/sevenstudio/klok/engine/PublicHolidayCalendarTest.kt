package com.sevenstudio.klok.engine

import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.RepeatSchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class PublicHolidayCalendarTest {

    private val utc: ZoneId = ZoneId.of("UTC")

    private fun epoch(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, utc).toInstant().toEpochMilli()

    @Test
    fun easterSundayComputus_matchesKnownGregorianDates() {
        assertEquals(LocalDate.of(2024, 3, 31), PublicHolidayCalendar.easterSunday(2024))
        assertEquals(LocalDate.of(2025, 4, 20), PublicHolidayCalendar.easterSunday(2025))
        assertEquals(LocalDate.of(2026, 4, 5), PublicHolidayCalendar.easterSunday(2026))
        assertEquals(LocalDate.of(2027, 3, 28), PublicHolidayCalendar.easterSunday(2027))
    }

    @Test
    fun usHolidays_includeFixedObservedAndFloatingHolidays() {
        // 2026 US holidays
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 1, 1), "US")) // New Year's Day
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 1, 19), "US")) // MLK Day (3rd Mon Jan)
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 5, 25), "US")) // Memorial Day (last Mon May)
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 7, 4), "US")) // Independence Day (Sat)
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 7, 3), "US")) // Observed Fri Jul 3
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 9, 7), "US")) // Labor Day (1st Mon Sep)
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 11, 26), "US")) // Thanksgiving (4th Thu Nov)
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 12, 25), "US")) // Christmas
        assertFalse(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 11, 27), "US")) // Day after Thanksgiving
    }

    @Test
    fun franceAndUkAndGermanyAndJapan_includeMovableAndFixedNationalHolidays() {
        // France 2026: Easter Apr 5 -> Easter Monday Apr 6, Ascension May 14, Whit Monday May 25, Bastille Day Jul 14
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 4, 6), "fr"))
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 5, 14), "FR"))
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 5, 25), "FR"))
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 7, 14), "FR"))
        assertFalse(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 7, 15), "FR"))

        // UK 2026: Good Friday Apr 3, Easter Monday Apr 6, Early May May 4, Spring Bank May 25, Summer Bank Aug 31
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 4, 3), "GB"))
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 5, 4), "GB"))
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 8, 31), "GB"))

        // Germany 2026: German Unity Day Oct 3, Ascension May 14
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 10, 3), "DE"))
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 5, 14), "DE"))

        // Japan 2026: Coming of Age Day 2nd Mon Jan (Jan 12), Golden Week May 3-5 (+ May 6 substitute since May 3 is Sun)
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 1, 12), "JP"))
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 5, 3), "JP"))
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 5, 6), "JP"))

        // Every supported country produces a non-empty calendar
        for (code in PublicHolidayCalendar.SUPPORTED_COUNTRY_CODES) {
            assertTrue("Expected holidays for $code", PublicHolidayCalendar.holidaysForYear(2026, code).isNotEmpty())
        }

        // Blank or unknown code returns false cleanly
        assertFalse(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 12, 25), ""))
        assertFalse(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 12, 25), "ZZ"))
    }

    @Test
    fun algeriaMoroccoTunisia_includeFixedAndHijrahIslamicHolidaysAndSortedCountryList() {
        // Algeria fixed national holidays in 2026
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 1, 1), "DZ"))
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 1, 12), "DZ")) // Yennayer
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 5, 1), "DZ"))
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 7, 5), "DZ")) // Independence Day
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 11, 1), "DZ")) // Revolution Day

        // Algeria Hijrah Islamic holidays (5 fixed + >= 9 Hijri days = >= 14 total in 2026)
        val dz2026 = PublicHolidayCalendar.holidaysForYear(2026, "DZ")
        assertTrue("Expected Algeria 2026 to include Hijrah Islamic holidays, got ${dz2026.size}", dz2026.size >= 14)

        // Morocco & Tunisia fixed + Islamic holidays
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 1, 14), "MA"))
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 7, 30), "MA"))
        assertTrue(PublicHolidayCalendar.holidaysForYear(2026, "MA").size >= 15)

        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 3, 20), "TN"))
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 7, 25), "TN"))
        assertTrue(PublicHolidayCalendar.holidaysForYear(2026, "TN").size >= 14)

        // Sorted country list starts with Algeria and ends with United States
        val names = PublicHolidayCalendar.SUPPORTED_COUNTRIES.map { it.name }
        assertEquals(names.sorted(), names)
        assertEquals("Algeria", PublicHolidayCalendar.displayNameForCode("dz"))

        // ICS parser + override helper
        val parsed = PublicHolidayCalendar.parseIcsHolidayDates(
            """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            DTSTART;VALUE=DATE:20260321
            SUMMARY:Eid al-Fitr
            END:VEVENT
            END:VCALENDAR
            """.trimIndent(),
        )
        assertEquals(setOf(LocalDate.of(2026, 3, 21)), parsed)
        PublicHolidayCalendar.registerRemoteHolidayDates("DZ", 2026, parsed)
        assertEquals(parsed, PublicHolidayCalendar.holidaysForYear(2026, "DZ"))
        PublicHolidayCalendar.clearRemoteHolidayOverrides()
        assertTrue(PublicHolidayCalendar.isPublicHoliday(LocalDate.of(2026, 7, 5), "DZ"))
    }

    @Test
    fun alarmTimeCalculator_skipsPublicHolidayForRepeatingAlarmWhenEnabled() {
        // Wednesday 2026-11-25 08:00 UTC -> next weekday is Thursday 2026-11-26 (US Thanksgiving).
        val wednesdayAfterAlarm = epoch(2026, 11, 25, 8, 0)
        val group = AlarmGroup(
            id = 1L,
            name = "Work",
            isEnabled = true,
            defaultSchedule = RepeatSchedule.WEEKDAYS,
            skipPublicHolidays = true,
        )
        val alarm = AlarmItem(id = 10L, groupId = 1L, hour = 7, minute = 0, isEnabled = true)

        // With US holidays enabled -> skips Thanksgiving Thu Nov 26 -> schedules Friday Nov 27 07:00!
        val nextWithSkip = AlarmTimeCalculator.computeNextTriggerEpochMillis(
            alarm = alarm,
            group = group,
            nowEpochMillis = wednesdayAfterAlarm,
            zoneId = utc,
            holidayCountryCode = "US",
        )
        assertEquals(epoch(2026, 11, 27, 7, 0), nextWithSkip)

        // With countryCode blank -> does NOT skip Thanksgiving Thu Nov 26.
        val nextWithoutCountry = AlarmTimeCalculator.computeNextTriggerEpochMillis(
            alarm = alarm,
            group = group,
            nowEpochMillis = wednesdayAfterAlarm,
            zoneId = utc,
            holidayCountryCode = "",
        )
        assertEquals(epoch(2026, 11, 26, 7, 0), nextWithoutCountry)

        // With group.skipPublicHolidays = false -> does NOT skip Thanksgiving Thu Nov 26.
        val nextWithFlagOff = AlarmTimeCalculator.computeNextTriggerEpochMillis(
            alarm = alarm,
            group = group.copy(skipPublicHolidays = false),
            nowEpochMillis = wednesdayAfterAlarm,
            zoneId = utc,
            holidayCountryCode = "US",
        )
        assertEquals(epoch(2026, 11, 26, 7, 0), nextWithFlagOff)

        // One-shot alarm explicitly set for Thanksgiving still rings on Thanksgiving!
        val oneShot = alarm.copy(scheduleOverride = RepeatSchedule.ONCE)
        val nextOneShot = AlarmTimeCalculator.computeNextTriggerEpochMillis(
            alarm = oneShot,
            group = group,
            nowEpochMillis = wednesdayAfterAlarm,
            zoneId = utc,
            holidayCountryCode = "US",
        )
        assertEquals(epoch(2026, 11, 26, 7, 0), nextOneShot)
    }
}
