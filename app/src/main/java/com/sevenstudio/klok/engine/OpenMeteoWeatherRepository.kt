package com.sevenstudio.klok.engine

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.util.Log
import androidx.core.content.ContextCompat
import com.sevenstudio.klok.contract.AlarmRepository
import com.sevenstudio.klok.contract.TimeProvider
import com.sevenstudio.klok.contract.WeatherRepository
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.model.WeatherCity
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherProvider
import com.sevenstudio.klok.model.WeatherSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Free, zero-API-key multi-provider weather repository supporting Open-Meteo (global),
 * Meteo-France AROME/ARPEGE (via Open-Meteo), MET Norway Locationforecast, and Bright Sky (DWD),
 * plus zero-GMS Android 17 coarse location (`ACCESS_COARSE_LOCATION`) and Device-Protected
 * Storage caching so the OLED ringing screen never blocks on network.
 */
class OpenMeteoWeatherRepository(
    context: Context,
    private val repositoryProvider: () -> AlarmRepository,
    private val directBootStore: DirectBootAlarmStore,
    private val timeProvider: TimeProvider,
    private val geocodingBaseUrl: String = DEFAULT_GEOCODING_BASE_URL,
    private val forecastBaseUrl: String = DEFAULT_FORECAST_BASE_URL,
    private val metNorwayBaseUrl: String = DEFAULT_MET_NORWAY_BASE_URL,
    private val brightSkyBaseUrl: String = DEFAULT_BRIGHT_SKY_BASE_URL,
) : WeatherRepository {

    private val appContext = context.applicationContext
    private val weatherState = MutableStateFlow(directBootStore.getWeatherSnapshot())

    @Volatile
    private var lastFetchedProvider: WeatherProvider? = null

    override val currentWeather: StateFlow<WeatherSnapshot?> = weatherState.asStateFlow()

    override suspend fun searchCities(query: String): List<WeatherCity> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()

        val encoded = URLEncoder.encode(trimmed, Charsets.UTF_8.name())
        val urlString = "${geocodingBaseUrl.trimEnd('/')}/v1/search?name=$encoded&count=5&language=en&format=json"

        var connection: HttpURLConnection? = null
        try {
            connection = openGetConnection(urlString, USER_AGENT_DEFAULT)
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

        var lat = settings.weatherLatitude
        var lon = settings.weatherLongitude
        var cityName = settings.weatherCityName.trim()

        // If user opted into current location and permission is granted, refresh coordinates opportunistically.
        if (settings.weatherUseCurrentLocation && hasCoarseLocationPermission()) {
            val resolved = resolveCoarseLocationCity()
            if (resolved != null) {
                lat = resolved.latitude
                lon = resolved.longitude
                cityName = resolved.name
                runCatching {
                    repositoryProvider().updateAppSettings { current ->
                        current.copy(
                            weatherCityName = resolved.name,
                            weatherLatitude = resolved.latitude,
                            weatherLongitude = resolved.longitude,
                        )
                    }
                }
            }
        }

        if ((!settings.weatherBackdropEnabled && !force) || lat == null || lon == null || cityName.isBlank()) {
            return@withContext cached
        }

        val provider = settings.weatherProvider
        val now = timeProvider.nowEpochMillis()
        val providerMatches = lastFetchedProvider == null || lastFetchedProvider == provider
        if (!force &&
            providerMatches &&
            cached != null &&
            cached.cityName.equals(cityName, ignoreCase = true) &&
            now - cached.fetchedAtEpochMillis in 0L until CACHE_TTL_MS
        ) {
            weatherState.value = cached
            return@withContext cached
        }

        val fetched = fetchForProvider(
            provider = provider,
            latitude = lat,
            longitude = lon,
            cityName = cityName,
            nowEpochMillis = now,
        ) ?: return@withContext cached

        lastFetchedProvider = provider
        directBootStore.saveWeatherSnapshot(fetched)
        weatherState.value = fetched
        fetched
    }

    override suspend fun setCity(city: WeatherCity?) {
        if (!DirectBootAlarmStore.isUserUnlocked(appContext)) return
        repositoryProvider().updateAppSettings { current ->
            if (city == null) {
                current.copy(
                    weatherUseCurrentLocation = false,
                    weatherCityName = "",
                    weatherLatitude = null,
                    weatherLongitude = null,
                )
            } else {
                current.copy(
                    weatherUseCurrentLocation = false,
                    weatherCityName = city.name,
                    weatherLatitude = city.latitude,
                    weatherLongitude = city.longitude,
                )
            }
        }
        if (city == null) {
            lastFetchedProvider = null
            directBootStore.saveWeatherSnapshot(null)
            weatherState.value = null
        } else {
            refreshWeather(force = true)
        }
    }

    override suspend fun refreshWithCurrentLocation(): WeatherCity? = withContext(Dispatchers.IO) {
        if (!DirectBootAlarmStore.isUserUnlocked(appContext)) return@withContext null
        if (!hasCoarseLocationPermission()) return@withContext null

        val city = resolveCoarseLocationCity() ?: return@withContext null
        repositoryProvider().updateAppSettings { current ->
            current.copy(
                weatherUseCurrentLocation = true,
                weatherCityName = city.name,
                weatherLatitude = city.latitude,
                weatherLongitude = city.longitude,
            )
        }
        refreshWeather(force = true)
        city
    }

    private fun hasCoarseLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

    private suspend fun resolveCoarseLocationCity(): WeatherCity? {
        val location = fetchCoarseLocation() ?: return null
        val (name, country) = reverseGeocodeCity(location.latitude, location.longitude)
        return WeatherCity(
            name = name,
            country = country,
            latitude = location.latitude,
            longitude = location.longitude,
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchCoarseLocation(): Location? {
        val locationManager = appContext.getSystemService(LocationManager::class.java) ?: return null
        val allProviders = runCatching { locationManager.allProviders }.getOrDefault(emptyList()).toSet()
        val candidateProviders = listOf(
            LocationManager.FUSED_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
            LocationManager.GPS_PROVIDER,
        ).filter { it in allProviders }

        for (provider in candidateProviders) {
            val enabled = runCatching { locationManager.isProviderEnabled(provider) }.getOrDefault(false)
            if (!enabled) continue
            val fresh = withTimeoutOrNull(LOCATION_TIMEOUT_MS) {
                suspendCancellableCoroutine<Location?> { cont ->
                    val signal = CancellationSignal()
                    cont.invokeOnCancellation { signal.cancel() }
                    try {
                        locationManager.getCurrentLocation(
                            provider,
                            signal,
                            appContext.mainExecutor,
                        ) { loc ->
                            if (cont.isActive) {
                                cont.resume(loc)
                            }
                        }
                    } catch (_: SecurityException) {
                        if (cont.isActive) cont.resume(null)
                    } catch (_: IllegalArgumentException) {
                        if (cont.isActive) cont.resume(null)
                    } catch (_: Throwable) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
            if (fresh != null) return fresh
        }

        // Fallback to freshest cached last-known location across providers.
        return candidateProviders
            .mapNotNull { provider ->
                runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
            }
            .maxByOrNull { it.time }
    }

    private suspend fun reverseGeocodeCity(latitude: Double, longitude: Double): Pair<String, String> {
        if (!Geocoder.isPresent()) return DEFAULT_LOCATION_LABEL to ""
        val addresses = withTimeoutOrNull(GEOCODER_TIMEOUT_MS) {
            suspendCancellableCoroutine<List<Address>> { cont ->
                try {
                    val geocoder = Geocoder(appContext, Locale.getDefault())
                    geocoder.getFromLocation(
                        latitude,
                        longitude,
                        1,
                        object : Geocoder.GeocodeListener {
                            override fun onGeocode(results: MutableList<Address>) {
                                if (cont.isActive) cont.resume(results)
                            }

                            override fun onError(errorMessage: String?) {
                                if (cont.isActive) cont.resume(emptyList())
                            }
                        },
                    )
                } catch (_: Throwable) {
                    if (cont.isActive) cont.resume(emptyList())
                }
            }
        }.orEmpty()

        val first = addresses.firstOrNull() ?: return DEFAULT_LOCATION_LABEL to ""
        val name = first.locality
            ?.takeIf { it.isNotBlank() }
            ?: first.subAdminArea?.takeIf { it.isNotBlank() }
            ?: first.adminArea?.takeIf { it.isNotBlank() }
            ?: DEFAULT_LOCATION_LABEL
        val country = first.countryName.orEmpty().trim()
        return name.trim() to country
    }

    private fun fetchForProvider(
        provider: WeatherProvider,
        latitude: Double,
        longitude: Double,
        cityName: String,
        nowEpochMillis: Long,
    ): WeatherSnapshot? = when (provider) {
        WeatherProvider.OPEN_METEO -> fetchOpenMeteo(
            endpointPath = "/v1/forecast",
            latitude = latitude,
            longitude = longitude,
            cityName = cityName,
            nowEpochMillis = nowEpochMillis,
        )
        WeatherProvider.METEO_FRANCE -> fetchOpenMeteo(
            endpointPath = "/v1/meteofrance",
            latitude = latitude,
            longitude = longitude,
            cityName = cityName,
            nowEpochMillis = nowEpochMillis,
        )
        WeatherProvider.MET_NORWAY -> fetchMetNorway(
            latitude = latitude,
            longitude = longitude,
            cityName = cityName,
            nowEpochMillis = nowEpochMillis,
        )
        WeatherProvider.BRIGHT_SKY -> fetchBrightSkyWithFallback(
            latitude = latitude,
            longitude = longitude,
            cityName = cityName,
            nowEpochMillis = nowEpochMillis,
        )
    }

    private fun fetchOpenMeteo(
        endpointPath: String,
        latitude: Double,
        longitude: Double,
        cityName: String,
        nowEpochMillis: Long,
    ): WeatherSnapshot? {
        val formattedLat = String.format(Locale.US, "%.4f", latitude)
        val formattedLon = String.format(Locale.US, "%.4f", longitude)
        val urlString = "${forecastBaseUrl.trimEnd('/')}$endpointPath" +
            "?latitude=$formattedLat&longitude=$formattedLon" +
            "&current=temperature_2m,weather_code,is_day&timezone=auto"

        var connection: HttpURLConnection? = null
        return try {
            connection = openGetConnection(urlString, USER_AGENT_DEFAULT)
            if (connection.responseCode !in 200..299) return null
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseForecastSnapshot(body, cityName, nowEpochMillis)
        } catch (t: Throwable) {
            Log.w(TAG, "Open-Meteo ($endpointPath) fetch failed for city=$cityName", t)
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun fetchMetNorway(
        latitude: Double,
        longitude: Double,
        cityName: String,
        nowEpochMillis: Long,
    ): WeatherSnapshot? {
        val formattedLat = String.format(Locale.US, "%.4f", latitude)
        val formattedLon = String.format(Locale.US, "%.4f", longitude)
        val urlString = "${metNorwayBaseUrl.trimEnd('/')}/weatherapi/locationforecast/2.0/compact" +
            "?lat=$formattedLat&lon=$formattedLon"

        var connection: HttpURLConnection? = null
        return try {
            connection = openGetConnection(urlString, USER_AGENT_MET_NORWAY)
            if (connection.responseCode !in 200..299) return null
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseMetNorwaySnapshot(body, cityName, nowEpochMillis, fallbackIsDay(nowEpochMillis))
        } catch (t: Throwable) {
            Log.w(TAG, "MET Norway fetch failed for city=$cityName", t)
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun fetchBrightSkyWithFallback(
        latitude: Double,
        longitude: Double,
        cityName: String,
        nowEpochMillis: Long,
    ): WeatherSnapshot? {
        val formattedLat = String.format(Locale.US, "%.4f", latitude)
        val formattedLon = String.format(Locale.US, "%.4f", longitude)
        val urlString = "${brightSkyBaseUrl.trimEnd('/')}/current_weather?lat=$formattedLat&lon=$formattedLon"

        var connection: HttpURLConnection? = null
        var outsideCoverage404 = false
        try {
            connection = openGetConnection(urlString, USER_AGENT_DEFAULT)
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                outsideCoverage404 = true
            } else if (code in 200..299) {
                val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                return parseBrightSkySnapshot(body, cityName, nowEpochMillis, fallbackIsDay(nowEpochMillis))
            } else {
                return null
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Bright Sky fetch failed for city=$cityName", t)
            return null
        } finally {
            connection?.disconnect()
        }

        if (outsideCoverage404) {
            Log.i(TAG, "Bright Sky returned 404 for city=$cityName; falling back to Open-Meteo")
            return fetchOpenMeteo(
                endpointPath = "/v1/forecast",
                latitude = latitude,
                longitude = longitude,
                cityName = cityName,
                nowEpochMillis = nowEpochMillis,
            )
        }
        return null
    }

    private fun openGetConnection(urlString: String, userAgent: String): HttpURLConnection =
        (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", userAgent)
        }

    private fun fallbackIsDay(nowEpochMillis: Long): Boolean {
        val hour = Instant.ofEpochMilli(nowEpochMillis).atZone(timeProvider.zoneId()).hour
        return hour in 6..19
    }

    companion object {
        private const val TAG = "OpenMeteoWeatherRepo"
        private const val USER_AGENT_DEFAULT = "Klok/1.2.0 (https://github.com/7sStudio/klok)"
        const val USER_AGENT_MET_NORWAY = "Klok/1.2.0 (https://github.com/7sStudio/klok)"
        private const val DEFAULT_LOCATION_LABEL = "Current location"
        private const val TIMEOUT_MS = 10_000
        private const val LOCATION_TIMEOUT_MS = 10_000L
        private const val GEOCODER_TIMEOUT_MS = 5_000L
        const val CACHE_TTL_MS = 2 * 60 * 60_000L
        const val DEFAULT_GEOCODING_BASE_URL = "https://geocoding-api.open-meteo.com"
        const val DEFAULT_FORECAST_BASE_URL = "https://api.open-meteo.com"
        const val DEFAULT_MET_NORWAY_BASE_URL = "https://api.met.no"
        const val DEFAULT_BRIGHT_SKY_BASE_URL = "https://api.brightsky.dev"

        /**
         * Maps WMO weather interpretation codes from Open-Meteo / Meteo-France into 6 OLED canvas buckets.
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

        /**
         * Maps MET Norway `symbol_code` (e.g. `lightrainshowers_night`, `heavyrainandthunder`) into 6 buckets.
         */
        fun mapMetNorwaySymbol(symbolCode: String): WeatherCondition {
            val s = symbolCode.lowercase(Locale.ROOT)
            return when {
                "thunder" in s -> WeatherCondition.STORM
                "snow" in s || "sleet" in s -> WeatherCondition.SNOW
                "rain" in s || "drizzle" in s || "shower" in s -> WeatherCondition.RAIN
                "fog" in s -> WeatherCondition.FOG
                "clearsky" in s || "fair" in s -> WeatherCondition.CLEAR
                else -> WeatherCondition.CLOUDY
            }
        }

        /**
         * Maps Bright Sky (DWD) `weather.icon` strings into 6 OLED canvas buckets.
         */
        fun mapBrightSkyIcon(icon: String): WeatherCondition {
            val s = icon.lowercase(Locale.ROOT)
            return when {
                "thunder" in s -> WeatherCondition.STORM
                "snow" in s || "sleet" in s || "hail" in s -> WeatherCondition.SNOW
                "rain" in s -> WeatherCondition.RAIN
                "fog" in s -> WeatherCondition.FOG
                s.startsWith("clear") -> WeatherCondition.CLEAR
                else -> WeatherCondition.CLOUDY
            }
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

        internal fun parseMetNorwaySnapshot(
            rawJson: String,
            cityName: String,
            fetchedAtEpochMillis: Long,
            fallbackIsDay: Boolean = true,
        ): WeatherSnapshot? = runCatching {
            val root = JSONObject(rawJson)
            val timeseries = root.optJSONObject("properties")?.optJSONArray("timeseries") ?: return null
            if (timeseries.length() == 0) return null
            val data = timeseries.optJSONObject(0)?.optJSONObject("data") ?: return null
            val temp = data.optJSONObject("instant")
                ?.optJSONObject("details")
                ?.optDouble("air_temperature", Double.NaN)
                ?: Double.NaN
            if (temp.isNaN()) return null
            val symbolCode = data.optJSONObject("next_1_hours")
                ?.optJSONObject("summary")
                ?.optString("symbol_code", "")
                ?.takeIf { it.isNotBlank() }
                ?: data.optJSONObject("next_6_hours")
                    ?.optJSONObject("summary")
                    ?.optString("symbol_code", "")
                    .orEmpty()
            val lower = symbolCode.lowercase(Locale.ROOT)
            val isDay = when {
                lower.endsWith("_night") -> false
                lower.endsWith("_day") -> true
                else -> fallbackIsDay
            }
            WeatherSnapshot(
                cityName = cityName,
                temperatureCelsius = temp,
                condition = mapMetNorwaySymbol(symbolCode),
                isDay = isDay,
                fetchedAtEpochMillis = fetchedAtEpochMillis,
            )
        }.getOrNull()

        internal fun parseBrightSkySnapshot(
            rawJson: String,
            cityName: String,
            fetchedAtEpochMillis: Long,
            fallbackIsDay: Boolean = true,
        ): WeatherSnapshot? = runCatching {
            val root = JSONObject(rawJson)
            val weather = root.optJSONObject("weather") ?: return null
            val temp = weather.optDouble("temperature", Double.NaN)
            if (temp.isNaN()) return null
            val icon = weather.optString("icon", "")
            val lower = icon.lowercase(Locale.ROOT)
            val isDay = when {
                "night" in lower -> false
                "day" in lower -> true
                else -> fallbackIsDay
            }
            WeatherSnapshot(
                cityName = cityName,
                temperatureCelsius = temp,
                condition = mapBrightSkyIcon(icon),
                isDay = isDay,
                fetchedAtEpochMillis = fetchedAtEpochMillis,
            )
        }.getOrNull()
    }
}
