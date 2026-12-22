package com.sevenstudio.klok.contract

import com.sevenstudio.klok.model.LocationWeatherResult
import com.sevenstudio.klok.model.WeatherCity
import com.sevenstudio.klok.model.WeatherSnapshot
import kotlinx.coroutines.flow.StateFlow

/**
 * Zero-API-key multi-provider weather geocoding, coarse location, and cached forecast repository.
 */
interface WeatherRepository {
    val currentWeather: StateFlow<WeatherSnapshot?>
    suspend fun searchCities(query: String): List<WeatherCity>
    suspend fun refreshWeather(force: Boolean = false): WeatherSnapshot?
    suspend fun setCity(city: WeatherCity?)
    suspend fun refreshWithCurrentLocation(): LocationWeatherResult
}
