package com.sevenstudio.klok.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class WeatherSnapshotTest {

    private val evening = Instant.parse("2026-12-22T21:00:00Z").toEpochMilli()
    private val morning = Instant.parse("2026-12-23T11:00:00Z").toEpochMilli()

    private val fetchedLastNight = WeatherSnapshot(
        cityName = "Paris",
        temperatureCelsius = 9.0,
        condition = WeatherCondition.CLEAR,
        isDay = false,
        fetchedAtEpochMillis = evening,
        latitude = 48.8566,
        longitude = 2.3522,
        hourly = listOf(
            WeatherHour(evening, 9.0, WeatherCondition.CLEAR),
            WeatherHour(morning, 1.0, WeatherCondition.SNOW, intensity = 0.9f),
        ),
    )

    @Test
    fun alarmHoursAfterLastFetch_usesForecastForThatHourAndRealDaylight() {
        val atAlarm = fetchedLastNight.at(morning + 10 * 60_000L)!!
        assertEquals(WeatherCondition.SNOW, atAlarm.condition)
        assertEquals(1.0, atAlarm.temperatureCelsius, 0.0)
        assertEquals(0.9f, atAlarm.intensity, 0f)
        assertTrue("11:10 UTC in Paris is daytime", atAlarm.isDay)
    }

    @Test
    fun freshObservationWinsOverForecast() {
        val now = fetchedLastNight.at(evening + 5 * 60_000L)!!
        assertEquals(WeatherCondition.CLEAR, now.condition)
        assertFalse(now.isDay)
    }

    @Test
    fun weatherWithNothingValidForTheMoment_isNotShown() {
        assertNull(fetchedLastNight.at(morning + 5 * 60 * 60_000L))
        val withoutForecast = fetchedLastNight.copy(hourly = emptyList())
        assertEquals(WeatherCondition.CLEAR, withoutForecast.at(evening + 60 * 60_000L)!!.condition)
        assertNull(withoutForecast.at(evening + 4 * 60 * 60_000L))
    }

    @Test
    fun sunElevation_matchesKnownPositions() {
        fun sun(time: String, lat: Double, lon: Double) =
            Astronomy.sunElevationDeg(Instant.parse(time).toEpochMilli(), lat, lon)
        // Solar noon at the June solstice: 90 - latitude + 23.44.
        assertEquals(64.6, sun("2026-06-21T11:52:00Z", 48.8566, 2.3522), 0.4)
        // Solar noon at the December solstice in Sydney: 90 - 33.87 + 23.44.
        assertEquals(79.6, sun("2026-12-22T01:53:00Z", -33.8688, 151.2093), 0.5)
        // Paris sunrise on 23 December is 07:43 UTC.
        assertEquals(-0.83, sun("2026-12-23T07:43:00Z", 48.8566, 2.3522), 0.6)
        assertTrue(sun("2026-12-23T00:00:00Z", 48.8566, 2.3522) < -60)
    }

    @Test
    fun moonPhase_matchesKnownNewAndFullMoons() {
        // New moon of the 12 August 2026 total solar eclipse.
        val newMoon = Astronomy.moonPhase(Instant.parse("2026-08-12T17:37:00Z").toEpochMilli())
        assertTrue("phase was $newMoon", newMoon < 0.02 || newMoon > 0.98)
        // Full moon of the 28 August 2026 partial lunar eclipse.
        assertEquals(0.5, Astronomy.moonPhase(Instant.parse("2026-08-28T04:18:00Z").toEpochMilli()), 0.02)
    }
}
