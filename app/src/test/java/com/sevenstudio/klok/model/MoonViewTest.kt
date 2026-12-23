package com.sevenstudio.klok.model

import java.time.Instant
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Test

/** Compares the Moon we draw with the ephemeris of NASA's Jet Propulsion Laboratory (JPL Horizons, December 2026). */
class MoonViewTest {

    private class Seen(
        val at: String,
        val latitude: Double,
        val longitude: Double,
        val azimuth: Double,
        val elevation: Double,
        val lit: Double,
        /** Position angles from celestial north through east: lunar north pole, and away from the Sun. */
        val pole: Double,
        val awayFromSun: Double,
    )

    @Test
    fun matchesJplHorizons() {
        listOf(
            Seen("2026-12-10T18:00:00Z", 48.85, 2.35, 240.40, -10.91, 0.0260, 358.1, 99.9),
            Seen("2026-12-14T18:00:00Z", 48.85, 2.35, 210.73, 22.16, 0.2617, 342.2, 70.9),
            Seen("2026-12-17T20:00:00Z", 48.85, 2.35, 216.67, 38.89, 0.5577, 337.8, 66.9),
            Seen("2026-12-20T20:00:00Z", 48.85, 2.35, 164.27, 60.76, 0.8521, 342.4, 76.6),
            Seen("2026-12-23T21:00:00Z", 48.85, 2.35, 110.52, 52.29, 0.9986, 359.0, 147.8),
            Seen("2026-12-28T04:00:00Z", 48.85, 2.35, 186.24, 49.61, 0.7717, 19.6, 292.1),
            Seen("2026-12-31T05:00:00Z", 48.85, 2.35, 163.13, 29.38, 0.4540, 22.1, 292.6),
            Seen("2027-01-04T06:00:00Z", 48.85, 2.35, 139.89, 3.92, 0.1113, 11.2, 273.8),
            Seen("2026-12-10T18:00:00Z", -0.2, -78.5, 165.92, 62.07, 0.0278, 357.8, 98.5),
            Seen("2026-12-14T18:00:00Z", -0.2, -78.5, 106.29, 36.19, 0.2708, 341.9, 70.5),
            Seen("2026-12-17T20:00:00Z", -0.2, -78.5, 84.60, 35.72, 0.5685, 337.7, 67.0),
            Seen("2026-12-20T20:00:00Z", -0.2, -78.5, 69.17, -0.01, 0.8582, 342.7, 77.2),
            Seen("2026-12-23T21:00:00Z", -0.2, -78.5, 58.99, -27.67, 0.9987, 359.2, 154.7),
            Seen("2026-12-28T04:00:00Z", -0.2, -78.5, 80.46, 12.02, 0.7666, 19.8, 291.7),
            Seen("2026-12-31T05:00:00Z", -0.2, -78.5, 99.59, -6.41, 0.4505, 22.0, 292.5),
            Seen("2027-01-04T06:00:00Z", -0.2, -78.5, 121.31, -32.91, 0.1101, 11.0, 275.0),
        ).forEach { seen ->
            val at = Instant.parse(seen.at).toEpochMilli()
            val moon = Astronomy.moonView(at, seen.latitude, seen.longitude)
            val lit = (1 - cos(Math.toRadians(moon.elongationDeg.toDouble()))) / 2
            assertTrue("${seen.at} lit $lit, not ${seen.lit}", abs(lit - seen.lit) < 0.02)
            val elevation = Astronomy.moonElevationDeg(at, seen.latitude, seen.longitude)
            assertTrue("${seen.at} elevation $elevation, not ${seen.elevation}", abs(elevation - seen.elevation) < 0.7)

            // Angle at the Moon between celestial north and straight up, from where the Moon stands in the sky.
            val phi = Math.toRadians(seen.latitude)
            val a = Math.toRadians(seen.azimuth)
            val h = Math.toRadians(seen.elevation)
            val lean = Math.toDegrees(kotlin.math.atan2(-sin(a) * cos(phi), sin(phi) * cos(h) - cos(phi) * sin(h) * cos(a)))
            assertTrue("${seen.at} axis ${moon.axisDeg}", apart(moon.axisDeg.toDouble(), seen.pole - lean) < 3.0)
            // At full moon the bright edge has no direction worth the name.
            if (seen.lit < 0.98) assertTrue("${seen.at} limb ${moon.brightLimbDeg}", apart(moon.brightLimbDeg.toDouble(), seen.awayFromSun + 180 - lean) < 3.0)
        }
    }

    private fun apart(a: Double, b: Double) = Math.toDegrees(2 * asin(abs(sin(Math.toRadians((a - b) / 2)))))
}
