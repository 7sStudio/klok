package com.sevenstudio.klok.ui.ringing.weather

import com.sevenstudio.klok.model.Astronomy
import com.sevenstudio.klok.model.MoonView
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherSnapshot
import kotlin.math.PI
import kotlin.math.cos

/**
 * Everything the renderer needs to know about the sky, derived from a [WeatherSnapshot] and the
 * real position of the sun and moon. All weather is one continuous scene; conditions only change
 * these numbers.
 */
data class WeatherScene(
    val sunElevationDeg: Float,
    val moonElevationDeg: Float,
    val moon: MoonView,
    /** Fraction of sky covered by the main cloud deck, 0..1. */
    val coverage: Float,
    /** Cloud extinction per kilometre. */
    val cloudDensity: Float,
    /** 0 = heaped cumulus, 1 = flat stratus sheet. */
    val stratus: Float,
    val cloudBaseKm: Float,
    val cloudTopKm: Float,
    val cirrus: Float,
    /** Multiplier on atmospheric aerosols (whiter sky, larger sun glow). */
    val airHaze: Float,
    /** Ground-level extinction per kilometre, sets how fast hills and trees fade. */
    val groundHaze: Float,
    val fog: Float,
    val rain: Float,
    val snow: Float,
    val hail: Float,
    val thunder: Float,
    val snowCover: Float,
    val windMs: Float,
) {
    /** 0 while the sun is low over the mountains, 1 once it is well up. */
    private val sunClimb: Float
        get() {
            val t = ((sunElevationDeg - 9f) / 14f).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

    /** Rises over the lowest saddle of the range, then moves aside to leave the clock clear. */
    val sunX: Float get() = 0.32f + 0.28f * sunClimb
    val moonX: Float get() = 0.55f

    /**
     * Where the sun is drawn. The mountains raise the visible horizon, so a sun at 0 degrees sits
     * on the ridge. Once well up it is drawn in the open sky above the clock, never behind the
     * digits or outside the portrait frame. Light and colour always use [sunElevationDeg].
     */
    val visualSunElevationDeg: Float
        get() {
            val overRidge = minOf(sunElevationDeg, 9f) + RIDGE_ELEVATION_DEG
            return overRidge + (47.5f - overRidge) * sunClimb
        }

    val sunIsKeyLight: Boolean get() = sunElevationDeg > -7f

    val moonLight: Float
        get() {
            if (moonElevationDeg <= 0f) return 0f
            val illuminated = (1.0 - cos(moon.elongationDeg * PI / 180.0)) / 2.0
            val night = ((-2f - sunElevationDeg) / 8f).coerceIn(0f, 1f)
            return (0.012 * illuminated * illuminated).toFloat() * night
        }

    companion object {
        /** Height of the mountain saddle behind which the sun rises, as seen by the viewer. */
        private const val RIDGE_ELEVATION_DEG = 2.6f

        fun from(snapshot: WeatherSnapshot, nowEpochMillis: Long): WeatherScene {
            val lat = snapshot.latitude
            val lon = snapshot.longitude
            val sun: Float
            val moon: Float
            val view: MoonView
            if (lat != null && lon != null) {
                sun = Astronomy.sunElevationDeg(nowEpochMillis, lat, lon).toFloat()
                val real = Astronomy.moonElevationDeg(nowEpochMillis, lat, lon)
                moon = if (real > 0) 45f else -10f
                view = Astronomy.moonView(nowEpochMillis, lat, lon)
            } else {
                sun = if (snapshot.isDay) 38f else -30f
                moon = 45f
                view = MoonView.ofPhase(Astronomy.moonPhase(nowEpochMillis).toFloat())
            }
            return forCondition(
                condition = snapshot.condition,
                sunElevationDeg = sun,
                moonElevationDeg = moon,
                moon = view,
                intensity = snapshot.intensity,
                cloudCover = snapshot.cloudCover,
                windMs = snapshot.windSpeedKmh / 3.6f,
                hail = snapshot.hasHail,
                temperatureC = snapshot.temperatureCelsius.toFloat(),
            )
        }

        fun forCondition(
            condition: WeatherCondition,
            sunElevationDeg: Float,
            moonElevationDeg: Float = 45f,
            moon: MoonView = MoonView.ofPhase(0.42f),
            intensity: Float = 0.5f,
            cloudCover: Float? = null,
            windMs: Float = 3f,
            hail: Boolean = false,
            temperatureC: Float = 10f,
        ): WeatherScene {
            val i = intensity.coerceIn(0f, 1f)
            val wind = windMs.coerceIn(1f, 22f)
            val base = WeatherScene(
                sunElevationDeg = sunElevationDeg,
                moonElevationDeg = moonElevationDeg,
                moon = moon,
                coverage = 0f,
                cloudDensity = 42f,
                stratus = 0f,
                cloudBaseKm = 1.1f,
                cloudTopKm = 2.7f,
                cirrus = 0.35f,
                airHaze = 1f,
                groundHaze = 0.044f,
                fog = 0f,
                rain = 0f,
                snow = 0f,
                hail = 0f,
                thunder = 0f,
                snowCover = if (temperatureC < -2f) 0.55f else 0.12f,
                windMs = wind,
            )
            return when (condition) {
                WeatherCondition.CLEAR -> base.copy(
                    coverage = (cloudCover ?: 0.1f).coerceAtMost(0.2f) * 0.9f + 0.06f,
                    cirrus = 0.055f,
                    airHaze = 0.5f,
                )
                WeatherCondition.PARTLY_CLOUDY -> base.copy(
                    coverage = 0.36f + 0.16f * (cloudCover ?: 0.4f),
                    cirrus = 0.08f,
                    airHaze = 0.65f,
                )
                WeatherCondition.CLOUDY -> base.copy(
                    coverage = 0.50f + 0.10f * (cloudCover ?: 0.7f),
                    cloudTopKm = 2.9f,
                    cirrus = 0.2f,
                    airHaze = 1.4f,
                    groundHaze = 0.07f,
                )
                WeatherCondition.OVERCAST -> base.copy(
                    coverage = 0.76f,
                    stratus = 0.55f,
                    cloudDensity = 20f,
                    cloudBaseKm = 1.0f,
                    cloudTopKm = 2.3f,
                    airHaze = 1.8f,
                    groundHaze = 0.075f,
                )
                WeatherCondition.FOG -> base.copy(
                    coverage = 0.55f,
                    stratus = 0.8f,
                    cloudDensity = 6f,
                    airHaze = 2.5f,
                    groundHaze = 0.20f,
                    fog = 0.65f + 0.35f * i,
                    windMs = wind.coerceAtMost(4f),
                )
                WeatherCondition.DRIZZLE -> base.copy(
                    coverage = 0.78f,
                    stratus = 0.6f,
                    cloudDensity = 18f,
                    cloudBaseKm = 0.8f,
                    cloudTopKm = 2.0f,
                    airHaze = 2f,
                    groundHaze = 0.17f,
                    fog = 0.12f,
                    rain = 0.12f + 0.13f * i,
                )
                WeatherCondition.RAIN -> base.copy(
                    coverage = 0.78f + 0.05f * i,
                    stratus = 0.5f,
                    cloudDensity = 20f + 6f * i,
                    cloudBaseKm = 0.75f,
                    cloudTopKm = 2.5f,
                    airHaze = 2.2f,
                    groundHaze = 0.16f + 0.24f * i,
                    fog = 0.10f + 0.10f * i,
                    rain = 0.30f + 0.70f * i,
                )
                WeatherCondition.STORM -> base.copy(
                    coverage = 0.76f,
                    stratus = 0.25f,
                    cloudDensity = 26f,
                    cloudBaseKm = 0.7f,
                    cloudTopKm = 3.3f,
                    airHaze = 2f,
                    groundHaze = 0.20f,
                    fog = 0.10f,
                    rain = 0.62f + 0.38f * i,
                    hail = if (hail) 0.8f else 0f,
                    thunder = 0.6f + 0.4f * i,
                    windMs = wind.coerceAtLeast(7f),
                )
                WeatherCondition.SLEET -> base.copy(
                    coverage = 0.90f,
                    stratus = 0.6f,
                    cloudDensity = 17f,
                    cloudBaseKm = 0.7f,
                    cloudTopKm = 2.2f,
                    airHaze = 2.2f,
                    groundHaze = 0.26f,
                    fog = 0.16f,
                    rain = 0.26f + 0.2f * i,
                    snow = 0.30f + 0.2f * i,
                    snowCover = 0.55f,
                )
                WeatherCondition.SNOW -> base.copy(
                    coverage = 0.79f,
                    stratus = 0.60f,
                    cloudDensity = 11f,
                    cloudBaseKm = 0.7f,
                    cloudTopKm = 2.0f,
                    airHaze = 2.2f,
                    groundHaze = 0.04f + 0.10f * i,
                    fog = 0.10f + 0.10f * i,
                    snow = 0.45f + 0.55f * i,
                    snowCover = 1f,
                )
            }
        }
    }
}
