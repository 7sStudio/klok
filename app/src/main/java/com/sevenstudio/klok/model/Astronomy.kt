package com.sevenstudio.klok.model

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

/**
 * How the Moon looks from one place at one moment. Its phase is the same for the whole world; how the
 * crescent lies in the sky depends on where one stands. Angles run anticlockwise from straight up.
 */
data class MoonView(
    /** Fraction of the cycle: 0 = new, 0.25 = first quarter, 0.5 = full. */
    val phase: Float,
    /** Angle between Sun and Moon in the sky, 0 (new) to 180 (full). */
    val elongationDeg: Float,
    /** Direction of the bright edge, which always points at the Sun. */
    val brightLimbDeg: Float,
    /** Direction of the Moon's north pole. */
    val axisDeg: Float,
) {
    companion object {
        /** The Moon of [phase] as it stands highest in the sky of mid-northern latitudes. */
        fun ofPhase(phase: Float) = MoonView(
            phase = phase,
            elongationDeg = if (phase <= 0.5f) phase * 360f else 360f - phase * 360f,
            brightLimbDeg = if (phase <= 0.5f) -90f else 90f,
            axisDeg = 0f,
        )
    }
}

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
        val moon = moonEcliptic(d)
        val fromEarthCentre = elevationDeg(d, moon.first, moon.second, latitude, longitude)
        // The Moon is so close that it stands up to a degree lower from the surface than from the centre.
        return fromEarthCentre - 0.95 * cos(fromEarthCentre * RAD)
    }

    /** Lunar phase as a fraction of the cycle: 0 = new, 0.25 = first quarter, 0.5 = full. */
    fun moonPhase(epochMillis: Long): Double {
        val d = daysSinceJ2000(epochMillis)
        val turns = (moonEcliptic(d).first - sunEclipticLongitudeDeg(d)) / 360.0
        return turns - floor(turns)
    }

    /** Phase and tilt of the Moon as seen from a place, after Meeus, Astronomical Algorithms, ch. 14, 48 and 53. */
    fun moonView(epochMillis: Long, latitude: Double, longitude: Double): MoonView {
        val d = daysSinceJ2000(epochMillis)
        val obliquity = obliquityRad(d)
        val (moonLongitude, moonLatitude) = moonEcliptic(d)
        val sunLongitude = sunEclipticLongitudeDeg(d)
        val moon = equatorial(moonLongitude * RAD, moonLatitude * RAD, obliquity)
        val sun = equatorial(sunLongitude * RAD, 0.0, obliquity)
        val east = sun.rightAscension - moon.rightAscension
        val limb = atan2(
            cos(sun.declination) * sin(east),
            sin(sun.declination) * cos(moon.declination) - cos(sun.declination) * sin(moon.declination) * cos(east),
        )
        // The lunar equator keeps a small, constant tilt to the ecliptic.
        val tilt = 1.54242 * RAD
        val node = (125.0445479 - 0.0529539 * d) * RAD
        val poleX = sin(tilt) * sin(node)
        val poleY = sin(tilt) * cos(node) * cos(obliquity) - cos(tilt) * sin(obliquity)
        val axis = asin((hypot(poleX, poleY) * cos(moon.rightAscension - atan2(poleX, poleY))).coerceIn(-1.0, 1.0))
        // Celestial north leans away from straight up as the Moon crosses the sky.
        val hourAngle = siderealDeg(d, longitude) * RAD - moon.rightAscension
        val phi = latitude * RAD
        val lean = atan2(sin(hourAngle) * cos(phi), sin(phi) * cos(moon.declination) - cos(phi) * sin(moon.declination) * cos(hourAngle))
        return MoonView(
            phase = moonPhase(epochMillis).toFloat(),
            elongationDeg = (acos((cos(moonLatitude * RAD) * cos((moonLongitude - sunLongitude) * RAD)).coerceIn(-1.0, 1.0)) / RAD).toFloat(),
            brightLimbDeg = turnDeg((limb - lean) / RAD),
            axisDeg = turnDeg((axis - lean) / RAD),
        )
    }

    /** Ecliptic longitude and latitude of the Moon in degrees; the largest terms of Meeus ch. 47, good to about 0.1 degree. */
    private fun moonEcliptic(d: Double): Pair<Double, Double> {
        val mean = 218.3164477 + 13.17639648 * d
        val e = 297.8501921 + 12.19074912 * d
        val s = 357.5291092 + 0.98560028 * d
        val m = 134.9633964 + 13.06499295 * d
        val f = 93.2720950 + 13.22935024 * d
        val longitude = mean + 6.288774 * sinDeg(m) + 1.274027 * sinDeg(2 * e - m) + 0.658314 * sinDeg(2 * e) +
            0.213618 * sinDeg(2 * m) - 0.185116 * sinDeg(s) - 0.114332 * sinDeg(2 * f) + 0.058793 * sinDeg(2 * e - 2 * m) +
            0.057066 * sinDeg(2 * e - s - m) + 0.053322 * sinDeg(2 * e + m) + 0.045758 * sinDeg(2 * e - s) -
            0.040923 * sinDeg(s - m) - 0.034720 * sinDeg(e) - 0.030383 * sinDeg(s + m)
        val latitude = 5.128122 * sinDeg(f) + 0.280602 * sinDeg(m + f) + 0.277693 * sinDeg(m - f) + 0.173237 * sinDeg(2 * e - f) +
            0.055413 * sinDeg(2 * e - m + f) + 0.046271 * sinDeg(2 * e - m - f) + 0.032573 * sinDeg(2 * e + f)
        return longitude to latitude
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
        val body = equatorial(eclipticLongitudeDeg * RAD, eclipticLatitudeDeg * RAD, obliquityRad(d))
        val hourAngle = siderealDeg(d, longitude) * RAD - body.rightAscension
        val phi = latitude * RAD
        return asin(sin(phi) * sin(body.declination) + cos(phi) * cos(body.declination) * cos(hourAngle)) / RAD
    }

    private class Equatorial(val rightAscension: Double, val declination: Double)

    private fun equatorial(l: Double, b: Double, obliquity: Double) = Equatorial(
        rightAscension = atan2(sin(l) * cos(obliquity) - sin(b) / cos(b) * sin(obliquity), cos(l)),
        declination = asin(sin(b) * cos(obliquity) + cos(b) * sin(obliquity) * sin(l)),
    )

    private fun obliquityRad(d: Double) = (23.439 - 0.00000036 * d) * RAD

    private fun siderealDeg(d: Double, longitude: Double) = 280.46061837 + 360.98564736629 * d + longitude

    /** The same direction, between -180 and 180. */
    private fun turnDeg(deg: Double): Float = (deg - 360.0 * floor((deg + 180.0) / 360.0)).toFloat()

    private fun sinDeg(deg: Double) = sin(deg * RAD)
}
