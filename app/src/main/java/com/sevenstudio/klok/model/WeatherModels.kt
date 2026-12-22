package com.sevenstudio.klok.model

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

/**
 * Coarse weather condition buckets mapped from provider weather codes
 * for the ringing screen OLED canvas backdrop.
 */
enum class WeatherCondition {
    CLEAR,
    CLOUDY,
    FOG,
    RAIN,
    SNOW,
    STORM,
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
 * Cached current weather snapshot for the ringing screen and hero card.
 */
data class WeatherSnapshot(
    val cityName: String,
    val temperatureCelsius: Double,
    val condition: WeatherCondition,
    val isDay: Boolean,
    val fetchedAtEpochMillis: Long,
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
