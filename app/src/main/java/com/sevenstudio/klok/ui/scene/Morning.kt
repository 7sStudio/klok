package com.sevenstudio.klok.ui.scene

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.Astronomy
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherSnapshot
import com.sevenstudio.klok.ui.ringing.weather.WeatherScene
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

/** Where the sky is seen from. [isKnown] is false when it was only guessed from the time zone. */
data class Place(val latitude: Double, val longitude: Double, val isKnown: Boolean) {
    companion object {
        fun of(settings: AppSettings, zone: ZoneId, atMillis: Long): Place {
            val lat = settings.weatherLatitude
            val lon = settings.weatherLongitude
            if (lat != null && lon != null) return Place(lat, lon, isKnown = true)
            // Standard time puts the sun roughly overhead at noon, which is all a guess can use.
            val offset = zone.rules.getStandardOffset(Instant.ofEpochMilli(atMillis)).totalSeconds
            val southern = SOUTHERN_ZONES.any { zone.id.startsWith(it) }
            return Place(if (southern) -33.0 else 42.0, offset / 240.0, isKnown = false)
        }

        private val SOUTHERN_ZONES = listOf(
            "Australia/", "Antarctica/", "Pacific/Auckland", "Africa/Johannesburg", "Africa/Harare", "Africa/Maputo",
            "America/Sao_Paulo", "America/Argentina", "America/Buenos_Aires", "America/Santiago", "America/Montevideo",
        )
    }
}

/** The sky at one moment: how to draw it, and what can honestly be said about it. */
data class Morning(
    val scene: WeatherScene,
    /** Light letters would vanish against a pale sky; dark ones stand in it like the ridge does. */
    val darkLetters: Boolean,
    /** "Rain, 6°", only when there is a forecast for that hour. */
    val weather: String?,
    /** "Before dawn", only when the place is known. */
    val light: String?,
) {
    /** The colour of the land in this light, once it is too close and dark to see any detail. */
    val floor: Color get() = landColor(scene)

    companion object {
        fun at(epochMillis: Long, place: Place, forecast: WeatherSnapshot?): Morning {
            val sun = Astronomy.sunElevationDeg(epochMillis, place.latitude, place.longitude).toFloat()
            val later = Astronomy.sunElevationDeg(epochMillis + 600_000L, place.latitude, place.longitude)
            val moon = Astronomy.moonElevationDeg(epochMillis, place.latitude, place.longitude)
            val weather = forecast?.at(epochMillis)
            val scene = WeatherScene.forCondition(
                condition = weather?.condition ?: WeatherCondition.CLEAR,
                sunElevationDeg = sun,
                moonElevationDeg = if (moon > 0) 45f else -10f,
                moon = Astronomy.moonView(epochMillis, place.latitude, place.longitude),
                intensity = weather?.intensity ?: 0.5f,
                cloudCover = weather?.cloudCover,
                windMs = (weather?.windSpeedKmh ?: 10f) / 3.6f,
                hail = weather?.hasHail == true,
                temperatureC = weather?.temperatureCelsius?.toFloat() ?: 10f,
            )
            return Morning(
                scene = scene,
                darkLetters = sun > DARK_LETTERS_FROM_DEG,
                weather = weather?.let { "${it.condition.label(it.isDay)}, ${it.temperatureCelsius.roundToInt()}°" },
                light = if (place.isKnown) describeLight(sun, rising = later > sun) else null,
            )
        }

        /** A clear sky with the sun at a given height, for a dawn that keeps its own time. */
        fun dawn(sunElevationDeg: Float) = Morning(
            scene = WeatherScene.forCondition(WeatherCondition.CLEAR, sunElevationDeg),
            darkLetters = sunElevationDeg > DARK_LETTERS_FROM_DEG,
            weather = null,
            light = null,
        )

        private const val DARK_LETTERS_FROM_DEG = 5.5f
    }
}

internal fun describeLight(sunElevationDeg: Float, rising: Boolean): String = when {
    sunElevationDeg < -14f -> "Dark outside"
    sunElevationDeg < -7f -> if (rising) "Before dawn" else "Nightfall"
    sunElevationDeg < -0.8f -> if (rising) "Dawn" else "Dusk"
    sunElevationDeg < 5f -> if (rising) "Sunrise" else "Sunset"
    else -> "Daylight"
}

private val LAND = listOf(
    -14f to Color(0xFF0B1424),
    -7f to Color(0xFF1A1B36),
    -1f to Color(0xFF30233A),
    4f to Color(0xFF332A2E),
    11f to Color(0xFF29352F),
    20f to Color(0xFF1B3A31),
)

internal fun landColor(scene: WeatherScene): Color {
    val e = scene.sunElevationDeg.coerceIn(LAND.first().first, LAND.last().first)
    val upper = LAND.indexOfFirst { it.first >= e }.coerceAtLeast(1)
    val (e0, a) = LAND[upper - 1]
    val (e1, b) = LAND[upper]
    val clear = lerp(a, b, (e - e0) / (e1 - e0))
    // Under a closed sky the sun paints nothing: only day and night are left.
    val day = ((e + 10f) / 16f).coerceIn(0f, 1f)
    val closed = maxOf((scene.coverage - 0.5f) / 0.25f, scene.fog).coerceIn(0f, 1f)
    val grey = lerp(Color(0xFF0D141F), Color(0xFF263335), day)
    val snowy = lerp(Color(0xFF121C2D), Color(0xFF33424F), day)
    return lerp(lerp(clear, grey, 0.85f * closed), snowy, 0.8f * ((scene.snowCover - 0.2f) / 0.8f).coerceIn(0f, 1f))
}

/** A cheap sky for places where OpenGL is not available or not worth it. */
internal fun skyColors(sunElevationDeg: Float, coverage: Float = 0f): List<Color> {
    val stops = listOf(
        -16f to listOf(Color(0xFF060B18), Color(0xFF0D1730), Color(0xFF1B2B4E)),
        -7f to listOf(Color(0xFF12203F), Color(0xFF33487A), Color(0xFF9C7F92)),
        0f to listOf(Color(0xFF3F6296), Color(0xFF9AA6BF), Color(0xFFFFC98A)),
        10f to listOf(Color(0xFF3F7FC0), Color(0xFF86B5DF), Color(0xFFDCE7EC)),
    )
    val upper = stops.indexOfFirst { it.first >= sunElevationDeg }
    val clear = when (upper) {
        -1 -> stops.last().second
        0 -> stops.first().second
        else -> {
            val (e0, a) = stops[upper - 1]
            val (e1, b) = stops[upper]
            val t = (sunElevationDeg - e0) / (e1 - e0)
            a.indices.map { lerp(a[it], b[it], t) }
        }
    }
    val grey = ((coverage - 0.5f) / 0.3f).coerceIn(0f, 1f) * 0.75f
    return clear.map { color ->
        val luma = 0.3f * color.red + 0.6f * color.green + 0.1f * color.blue
        lerp(color, Color(luma * 0.94f, luma * 0.98f, luma), grey)
    }
}

/** Today's sunrise at [place] for the local date of [epochMillis], or null near the poles. */
internal fun sunriseMillis(epochMillis: Long, place: Place, zone: ZoneId): Long? {
    val midnight = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
    fun height(t: Long) = Astronomy.sunElevationDeg(t, place.latitude, place.longitude) - Astronomy.SUNRISE_ELEVATION_DEG
    val step = 10 * 60_000L
    var t = midnight
    while (t < midnight + 24 * 3_600_000L) {
        if (height(t) < 0 && height(t + step) >= 0) {
            var low = t
            var high = t + step
            while (abs(high - low) > 20_000L) {
                val middle = (low + high) / 2
                if (height(middle) < 0) low = middle else high = middle
            }
            return high
        }
        t += step
    }
    return null
}
