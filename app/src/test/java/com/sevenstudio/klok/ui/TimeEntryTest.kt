package com.sevenstudio.klok.ui

import com.sevenstudio.klok.ui.common.TimeEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeEntryTest {

    private fun typed(digits: String, use24Hour: Boolean) =
        digits.fold(TimeEntry(use24Hour = use24Hour)) { entry, digit -> entry.plus("$digit") }

    @Test
    fun shortFormsMeanWhatTheySay() {
        assertEquals(7 * 60, typed("7", true).minutesOfDay(pm = false))
        assertEquals(7 * 60 + 30, typed("730", true).minutesOfDay(pm = false))
        assertEquals(18 * 60 + 30, typed("1830", true).minutesOfDay(pm = false))
        assertEquals(5, typed("0005", true).minutesOfDay(pm = false))
        assertEquals(13 * 60, typed("13", true).minutesOfDay(pm = false))
    }

    @Test
    fun twelveHoursKnowNoonAndMidnight() {
        assertEquals(0, typed("12", false).minutesOfDay(pm = false))
        assertEquals(12 * 60, typed("1200", false).minutesOfDay(pm = true))
        assertEquals(19 * 60 + 15, typed("715", false).minutesOfDay(pm = true))
    }

    @Test
    fun digitsThatLeadNowhereAreRefused() {
        assertFalse(typed("7", true).accepts("6"))
        assertTrue(typed("7", true).accepts("5"))
        assertFalse(typed("24", true).accepts("60"))
        assertFalse(typed("130", false).accepts("0"))
        assertTrue(typed("130", true).accepts("0"))
        assertFalse(typed("1230", true).accepts("1"))
        assertNull(typed("0", false).minutesOfDay(pm = false))
        assertNull(typed("73", true).minutesOfDay(pm = false))
    }

    @Test
    fun everyTimeCanBeTypedAndRead() {
        for (minutes in 0 until 1440) {
            val full = "%02d%02d".format(minutes / 60, minutes % 60)
            assertEquals(minutes, typed(full, true).minutesOfDay(pm = false))
            val hour = (minutes / 60 + 11) % 12 + 1
            assertEquals(minutes, typed("$hour%02d".format(minutes % 60), false).minutesOfDay(pm = minutes >= 720))
        }
    }

    @Test
    fun theClockShowsWhatIsMissing() {
        assertEquals("7:\u2013\u2013", typed("7", true).clockText)
        assertEquals("7:3\u2013", typed("73", true).clockText)
        assertEquals("7:30", typed("730", true).clockText)
        assertEquals("18:30", typed("1830", true).clockText)
        assertEquals("1", typed("18", true).erased().digits)
    }
}
