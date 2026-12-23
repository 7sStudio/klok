package com.sevenstudio.klok.ui.scene

import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherHour
import com.sevenstudio.klok.model.WeatherSnapshot
import com.sevenstudio.klok.ui.common.TimeFormatting
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MorningTest {
    private val paris = ZoneId.of("Europe/Paris")
    private val place = Place(48.8566, 2.3522, isKnown = true)
    private fun at(hour: Int, minute: Int, month: Int = 12, day: Int = 24) =
        ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, paris).toInstant().toEpochMilli()

    @Test
    fun sunriseInParis_matchesTheAlmanac() {
        // 8:43 on 24 December.
        val sunrise = sunriseMillis(at(7, 23), place, paris)!!
        assertTrue(abs(sunrise - at(8, 43)) < 4 * 60_000L)
    }

    @Test
    fun sunrise_isNullDuringPolarNight() {
        assertNull(sunriseMillis(at(9, 0), Place(78.2, 15.6, isKnown = true), paris))
    }

    @Test
    fun lettersTurnDark_onlyOnceTheSkyIsBright() {
        assertFalse(Morning.at(at(7, 23), place, forecast = null).darkLetters)
        assertTrue(Morning.at(at(12, 0), place, forecast = null).darkLetters)
    }

    @Test
    fun nothingIsClaimed_aboutAnUnknownPlaceOrWeather() {
        val guessed = Place.of(AppSettings(), paris, at(7, 23))
        assertFalse(guessed.isKnown)
        val morning = Morning.at(at(7, 23), guessed, forecast = null)
        assertNull(morning.weather)
        assertNull(morning.light)
    }

    @Test
    fun southernZones_areGuessedSouthOfTheEquator() {
        val sydney = Place.of(AppSettings(), ZoneId.of("Australia/Sydney"), at(7, 0))
        assertTrue(sydney.latitude < 0)
        assertEquals(150.0, sydney.longitude, 0.1)
    }

    @Test
    fun forecast_isTakenFromTheHourOfTheAlarm() {
        val fetched = at(22, 0, day = 23)
        val snapshot = WeatherSnapshot(
            cityName = "Paris", temperatureCelsius = 9.0, condition = WeatherCondition.CLEAR, isDay = false,
            fetchedAtEpochMillis = fetched, latitude = place.latitude, longitude = place.longitude,
            hourly = listOf(WeatherHour(at(7, 0), 6.4, WeatherCondition.RAIN)),
        )
        assertEquals("Rain, 6\u00B0", Morning.at(at(7, 23), place, snapshot).weather)
    }

    @Test
    fun countdownAndDay_readAloudWell() {
        val now = at(23, 11, day = 23)
        assertEquals("in 8 h 12 min", TimeFormatting.spellCountdown(at(7, 23), now))
        assertEquals("in 1 day 8 h", TimeFormatting.spellCountdown(at(7, 11, day = 25), now))
        assertEquals("in a minute", TimeFormatting.spellCountdown(now + 20_000L, now))
        assertEquals("Tomorrow", TimeFormatting.dayName(at(7, 23), now, paris))
        assertEquals("Friday", TimeFormatting.dayName(at(7, 23, day = 25), now, paris))
    }
}
