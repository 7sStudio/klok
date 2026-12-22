package com.sevenstudio.klok.engine

import android.content.Context
import android.util.Log
import com.sevenstudio.klok.contract.AlarmRepository
import com.sevenstudio.klok.contract.TimeProvider
import com.sevenstudio.klok.contract.WeatherRepository
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.model.WeatherCity
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Zero-API-key Open-Meteo geocoding and current-weather repository with Device-Protected Storage
 * caching so the OLED ringing screen never blocks on network even during Direct Boot.
 */
class OpenMeteoWeatherRepository(
    context: Context,
    private val repositoryProvider: () -> AlarmRepository,
    private val directBootStore: DirectBootAlarmStore,
    private val timeProvider: TimeProvider,
    private val geocodingBaseUrl: String = DEFAULT_GEOCODING_BASE_URL,
    private val forecastBaseUrl: String = DEFAULT_FORECAST_BASE_URL,
) : WeatherRepository {

    private val appContext = context.applicationContext
    private val weatherState = MutableStateFlow(directBootStore.getWeatherSnapshot())

    override val currentWeather: StateFlow<WeatherSnapshot?> = weatherState.asStateFlow()

    override suspend fun searchCities(query: String): List<WeatherCity> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()

        val encoded = URLEncoder.encode(trimmed, Charsets.UTF_8.name())
        val urlString = "${geocodingBaseUrl.trimEnd('/')}/v1/search?name=$encoded&count=5&language=en&format=json"

        var connection: HttpURLConnection? = null
        try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (connection.responseCode !in 200..299) return@withContext emptyList()
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseCityResults(body)
        } catch (t: Throwable) {
            Log.w(TAG, "City search failed for query=$trimmed", t)
            emptyList()
        } finally {
            connection?.disconnect()
        }
    }

    override suspend fun refreshWeather(force: Boolean): WeatherSnapshot? = withContext(Dispatchers.IO) {
        val cached = directBootStore.getWeatherSnapshot()
        if (!DirectBootAlarmStore.isUserUnlocked(appContext)) {
            weatherState.value = cached
            return@withContext cached
        }

        val settings = runCatching { repositoryProvider().observeAppSettings().first() }.getOrNull()
            ?: return@withContext cached

        val lat = settings.weatherLatitude
        val lon = settings.weatherLongitude
        val cityName = settings.weatherCityName.trim()
        if ((!settings.weatherBackdropEnabled && !force) || lat == null || lon == null || cityName.isBlank()) {
            return@withContext cached
        }

        val now = timeProvider.nowEpochMillis()
        if (!force &&
            cached != null &&
            cached.cityName.equals(cityName, ignoreCase = true) &&
            now - cached.fetchedAtEpochMillis in 0L until CACHE_TTL_MS
        ) {
            weatherState.value = cached
            return@withContext cached
        }

        val formattedLat = String.format(Locale.US, "%.4f", lat)
        val formattedLon = String.format(Locale.US, "%.4f", lon)
        val urlString = "${forecastBaseUrl.trimEnd('/')}/v1/forecast" +
            "?latitude=$formattedLat&longitude=$formattedLon" +
            "&current=temperature_2m,weather_code,is_day&timezone=auto"

        var connection: HttpURLConnection? = null
        try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (connection.responseCode !in 200..299) {
                return@withContext cached
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val parsed = parseForecastSnapshot(
                rawJson = body,
                cityName = cityName,
                fetchedAtEpochMillis = now,
            ) ?: return@withContext cached

            directBootStore.saveWeatherSnapshot(parsed)
            weatherState.value = parsed
            parsed
        } catch (t: Throwable) {
            Log.w(TAG, "Weather refresh failed for city=$cityName", t)
            cached
        } finally {
            connection?.disconnect()
        }
    }

    override suspend fun setCity(city: WeatherCity?) {
        if (!DirectBootAlarmStore.isUserUnlocked(appContext)) return
        repositoryProvider().updateAppSettings { current ->
            if (city == null) {
                current.copy(
                    weatherCityName = "",
                    weatherLatitude = null,
                    weatherLongitude = null,
                )
            } else {
                current.copy(
                    weatherCityName = city.name,
                    weatherLatitude = city.latitude,
                    weatherLongitude = city.longitude,
                )
            }
        }
        if (city == null) {
            directBootStore.saveWeatherSnapshot(null)
            weatherState.value = null
        } else {
            refreshWeather(force = true)
        }
    }

    companion object {
        private const val TAG = "OpenMeteoWeatherRepo"
        private const val USER_AGENT = "klok-weather"
        private const val TIMEOUT_MS = 10_000
        const val CACHE_TTL_MS = 2 * 60 * 60_000L
        const val DEFAULT_GEOCODING_BASE_URL = "https://geocoding-api.open-meteo.com"
        const val DEFAULT_FORECAST_BASE_URL = "https://api.open-meteo.com"

        /**
         * Maps WMO weather interpretation codes from Open-Meteo into 6 OLED canvas buckets.
         */
        fun mapWmoCode(code: Int): WeatherCondition = when (code) {
            0 -> WeatherCondition.CLEAR
            1, 2, 3 -> WeatherCondition.CLOUDY
            45, 48 -> WeatherCondition.FOG
            in 51..67, in 80..82 -> WeatherCondition.RAIN
            in 71..77, 85, 86 -> WeatherCondition.SNOW
            95, 96, 99 -> WeatherCondition.STORM
            else -> WeatherCondition.CLOUDY
        }

        internal fun parseCityResults(rawJson: String): List<WeatherCity> = runCatching {
            val root = JSONObject(rawJson)
            val results = root.optJSONArray("results") ?: return emptyList()
            buildList {
                for (i in 0 until results.length()) {
                    val obj = results.optJSONObject(i) ?: continue
                    val name = obj.optString("name", "").trim()
                    val country = obj.optString("country", "").trim()
                    val lat = obj.optDouble("latitude", Double.NaN)
                    val lon = obj.optDouble("longitude", Double.NaN)
                    if (name.isBlank() || lat.isNaN() || lon.isNaN()) continue
                    add(
                        WeatherCity(
                            name = name,
                            country = country,
                            latitude = lat,
                            longitude = lon,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())

        internal fun parseForecastSnapshot(
            rawJson: String,
            cityName: String,
            fetchedAtEpochMillis: Long,
        ): WeatherSnapshot? = runCatching {
            val root = JSONObject(rawJson)
            val current = root.optJSONObject("current") ?: return null
            val temp = current.optDouble("temperature_2m", Double.NaN)
            if (temp.isNaN()) return null
            val code = current.optInt("weather_code", 2)
            val isDay = current.optInt("is_day", 1) == 1
            WeatherSnapshot(
                cityName = cityName,
                temperatureCelsius = temp,
                condition = mapWmoCode(code),
                isDay = isDay,
                fetchedAtEpochMillis = fetchedAtEpochMillis,
            )
        }.getOrNull()
    }
}
