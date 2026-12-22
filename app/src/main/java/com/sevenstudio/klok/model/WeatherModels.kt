package com.sevenstudio.klok.model

/**
 * Coarse weather condition buckets mapped from WMO weather codes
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
 * Selected city coordinates for Open-Meteo forecast lookups.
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
