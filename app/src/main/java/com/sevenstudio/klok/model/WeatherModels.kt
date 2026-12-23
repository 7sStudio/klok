package com.sevenstudio.klok.model

import kotlin.math.abs

/**
 * Free, zero-API-key open-source weather providers supported by Klok.
 */
enum class WeatherProvider(
    val displayName: String,
    val subtitle: String,
) {
    OPEN_METEO("Open-Meteo", "Global auto"),
    METEO_FRANCE("Météo-France", "France AROME 1.5km"),
    MET_NORWAY("MET Norway", "Global"),
    BRIGHT_SKY("Bright Sky (DWD)", "Central Europe"),
    ;

    companion object {
        fun fromNameOrDefault(raw: String?): WeatherProvider =
            entries.firstOrNull { it.name == raw } ?: OPEN_METEO
    }
}

/** Weather conditions distinguished by the providers and drawn by the ringing backdrop. */
enum class WeatherCondition {
    CLEAR,
    PARTLY_CLOUDY,
    CLOUDY,
    OVERCAST,
    FOG,
    DRIZZLE,
    RAIN,
    SLEET,
    SNOW,
    STORM,
    ;

    fun label(isDay: Boolean = true): String = when (this) {
        CLEAR -> if (isDay) "Clear" else "Clear night"
        PARTLY_CLOUDY -> "Partly cloudy"
        CLOUDY -> "Cloudy"
        OVERCAST -> "Overcast"
        FOG -> "Fog"
        DRIZZLE -> "Drizzle"
        RAIN -> "Rain"
        SLEET -> "Sleet"
        SNOW -> "Snow"
        STORM -> "Storm"
    }
}

/**
 * Selected city coordinates for weather forecast lookups.
 */
data class WeatherCity(
    val name: String,
    val country: String,
    val latitude: Double,
    val longitude: Double,
)

/**
 * Cached weather for the ringing screen and hero card.
 *
 * [hourly] carries the forecast so an alarm that rings hours after the last network fetch still
 * shows the weather expected at that moment; use [at] to resolve it.
 */
data class WeatherSnapshot(
    val cityName: String,
    val temperatureCelsius: Double,
    val condition: WeatherCondition,
    val isDay: Boolean,
    val fetchedAtEpochMillis: Long,
    /** Strength of the precipitation or fog, 0..1. */
    val intensity: Float = 0.5f,
    /** Fraction of sky covered, 0..1, or null when the provider does not report it. */
    val cloudCover: Float? = null,
    val windSpeedKmh: Float = 10f,
    val hasHail: Boolean = false,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val hourly: List<WeatherHour> = emptyList(),
) {
    /**
     * Weather valid at [epochMillis]: the fetched observation while it is fresh, otherwise the
     * closest forecast hour. Returns null once neither describes that moment any more.
     */
    fun at(epochMillis: Long): WeatherSnapshot? {
        val age = epochMillis - fetchedAtEpochMillis
        val resolved = if (age <= OBSERVATION_VALID_MS) {
            this
        } else {
            val hour = hourly.minByOrNull { abs(it.epochMillis - epochMillis) }
            when {
                hour != null && abs(hour.epochMillis - epochMillis) <= HOUR_MS -> copy(
                    temperatureCelsius = hour.temperatureCelsius,
                    condition = hour.condition,
                    intensity = hour.intensity,
                    cloudCover = hour.cloudCover,
                    windSpeedKmh = hour.windSpeedKmh,
                    hasHail = hour.hasHail,
                )
                age <= WITHOUT_FORECAST_VALID_MS -> this
                else -> return null
            }
        }
        if (latitude == null || longitude == null) return resolved
        val elevation = Astronomy.sunElevationDeg(epochMillis, latitude, longitude)
        return resolved.copy(isDay = elevation > Astronomy.SUNRISE_ELEVATION_DEG)
    }

    companion object {
        private const val HOUR_MS = 60 * 60_000L
        const val OBSERVATION_VALID_MS = 45 * 60_000L
        const val WITHOUT_FORECAST_VALID_MS = 3 * HOUR_MS
    }
}

data class WeatherHour(
    val epochMillis: Long,
    val temperatureCelsius: Double,
    val condition: WeatherCondition,
    val intensity: Float = 0.5f,
    val cloudCover: Float? = null,
    val windSpeedKmh: Float = 10f,
    val hasHail: Boolean = false,
)

/**
 * Structured outcome for coarse-location weather resolution so the UI can distinguish
 * permission denial, disabled system location services, and temporary fix unavailability.
 */
sealed interface LocationWeatherResult {
    data class Success(val city: WeatherCity, val snapshot: WeatherSnapshot?) : LocationWeatherResult
    data object PermissionDenied : LocationWeatherResult
    data object LocationDisabled : LocationWeatherResult
    data object FixUnavailable : LocationWeatherResult
}
