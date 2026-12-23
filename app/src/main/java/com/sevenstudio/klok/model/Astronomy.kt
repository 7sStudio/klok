package com.sevenstudio.klok.model

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Low-precision solar and lunar ephemeris (error well under one degree), used to light the weather
 * backdrop with the sky that is really above the selected city when the alarm rings.
 */
object Astronomy {

    /** Sun is treated as "up" from this elevation, matching the standard sunrise definition. */
    const val SUNRISE_ELEVATION_DEG = -0.833

    private const val RAD = PI / 180.0

    fun sunElevationDeg(epochMillis: Long, latitude: Double, longitude: Double): Double {
        val d = daysSinceJ2000(epochMillis)
        val sunLongitude = sunEclipticLongitudeDeg(d)
        return elevationDeg(d, sunLongitude, 0.0, latitude, longitude)
    }

    fun moonElevationDeg(epochMillis: Long, latitude: Double, longitude: Double): Double {
        val d = daysSinceJ2000(epochMillis)
        val anomaly = 134.963 + 13.064993 * d
        val argLatitude = 93.272 + 13.229350 * d
        val eclipticLatitude = 5.128 * sinDeg(argLatitude)
        return elevationDeg(d, 218.316 + 13.176396 * d + 6.289 * sinDeg(anomaly), eclipticLatitude, latitude, longitude)
    }

    /** Lunar phase as a fraction of the cycle: 0 = new, 0.25 = first quarter, 0.5 = full. */
    fun moonPhase(epochMillis: Long): Double {
        val d = daysSinceJ2000(epochMillis)
        val moonLongitude = 218.316 + 13.176396 * d + 6.289 * sinDeg(134.963 + 13.064993 * d)
        val turns = (moonLongitude - sunEclipticLongitudeDeg(d)) / 360.0
        return turns - floor(turns)
    }

    private fun daysSinceJ2000(epochMillis: Long): Double = epochMillis / 86_400_000.0 - 10_957.5

    private fun sunEclipticLongitudeDeg(d: Double): Double {
        val g = 357.529 + 0.98560028 * d
        return 280.459 + 0.98564736 * d + 1.915 * sinDeg(g) + 0.020 * sinDeg(2 * g)
    }

    private fun elevationDeg(
        d: Double,
        eclipticLongitudeDeg: Double,
        eclipticLatitudeDeg: Double,
        latitude: Double,
        longitude: Double,
    ): Double {
        val obliquity = (23.439 - 0.00000036 * d) * RAD
        val l = eclipticLongitudeDeg * RAD
        val b = eclipticLatitudeDeg * RAD
        val declination = asin(sin(b) * cos(obliquity) + cos(b) * sin(obliquity) * sin(l))
        val rightAscension = atan2(sin(l) * cos(obliquity) - sin(b) / cos(b) * sin(obliquity), cos(l))
        val siderealDeg = 280.46061837 + 360.98564736629 * d + longitude
        val hourAngle = siderealDeg * RAD - rightAscension
        val phi = latitude * RAD
        return asin(sin(phi) * sin(declination) + cos(phi) * cos(declination) * cos(hourAngle)) / RAD
    }

    private fun sinDeg(deg: Double) = sin(deg * RAD)
}
