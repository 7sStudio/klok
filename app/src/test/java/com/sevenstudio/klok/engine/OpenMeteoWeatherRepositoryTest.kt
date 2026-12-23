package com.sevenstudio.klok.engine

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sevenstudio.klok.contract.AlarmScheduler
import com.sevenstudio.klok.contract.TimeProvider
import com.sevenstudio.klok.data.AlarmRepositoryImpl
import com.sevenstudio.klok.data.CadenceDatabase
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmWithGroup
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.model.LocationWeatherResult
import com.sevenstudio.klok.model.WeatherCity
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherProvider
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.time.ZoneId
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.function.Consumer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class OpenMeteoWeatherRepositoryTest {

    private lateinit var context: Context
    private lateinit var database: CadenceDatabase
    private lateinit var directBootStore: DirectBootAlarmStore
    private lateinit var timeProvider: MutableTimeProvider
    private lateinit var repository: AlarmRepositoryImpl
    private lateinit var server: HttpServer
    private lateinit var baseUrl: String

    private val forecastHitCount = AtomicInteger(0)
    private val meteoFranceHitCount = AtomicInteger(0)
    private val metNorwayHitCount = AtomicInteger(0)
    private val brightSkyHitCount = AtomicInteger(0)
    private val lastMetNorwayUserAgent = AtomicReference<String?>(null)

    @Volatile
    private var brightSkyStatusCode: Int = 200

    @Volatile
    private var forecastStatusCode: Int = 200

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, CadenceDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        directBootStore = DirectBootAlarmStore(context)
        timeProvider = MutableTimeProvider(nowMillis = 1_700_000_000_000L)
        repository = AlarmRepositoryImpl(
            database = database,
            scheduler = NoOpScheduler(),
            timeProvider = timeProvider,
            directBootStore = directBootStore,
        )

        forecastHitCount.set(0)
        meteoFranceHitCount.set(0)
        metNorwayHitCount.set(0)
        brightSkyHitCount.set(0)
        lastMetNorwayUserAgent.set(null)
        brightSkyStatusCode = 200
        forecastStatusCode = 200

        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/v1/search") { exchange ->
                val body = """
                    {
                      "results": [
                        {"name": "Algiers", "country": "Algeria", "latitude": 36.7538, "longitude": 3.0588},
                        {"name": "Paris", "country": "France", "latitude": 48.8566, "longitude": 2.3522}
                      ]
                    }
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            createContext("/v1/forecast") { exchange ->
                forecastHitCount.incrementAndGet()
                val status = forecastStatusCode
                val body = if (status in 200..299) {
                    """
                        {
                          "current": {
                            "temperature_2m": 18.4,
                            "weather_code": 61,
                            "is_day": 0
                          }
                        }
                    """.trimIndent().toByteArray(Charsets.UTF_8)
                } else {
                    """{"error":true}""".toByteArray(Charsets.UTF_8)
                }
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(status, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            createContext("/v1/meteofrance") { exchange ->
                meteoFranceHitCount.incrementAndGet()
                val body = """
                    {
                      "current": {
                        "temperature_2m": 14.2,
                        "weather_code": 0,
                        "is_day": 1
                      }
                    }
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            createContext("/weatherapi/locationforecast/2.0/compact") { exchange ->
                metNorwayHitCount.incrementAndGet()
                lastMetNorwayUserAgent.set(exchange.requestHeaders.getFirst("User-Agent"))
                val body = """
                    {
                      "properties": {
                        "timeseries": [
                          {
                            "data": {
                              "instant": {
                                "details": {
                                  "air_temperature": 7.5
                                }
                              },
                              "next_1_hours": {
                                "summary": {
                                  "symbol_code": "heavyrainandthunder_night"
                                }
                              }
                            }
                          }
                        ]
                      }
                    }
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            createContext("/current_weather") { exchange ->
                brightSkyHitCount.incrementAndGet()
                val status = brightSkyStatusCode
                val body = if (status == 200) {
                    """
                        {
                          "weather": {
                            "temperature": 2.1,
                            "icon": "snow"
                          }
                        }
                    """.trimIndent().toByteArray(Charsets.UTF_8)
                } else {
                    """{"detail":"No sources found"}""".toByteArray(Charsets.UTF_8)
                }
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(status, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            start()
        }
        baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @After
    fun tearDown() {
        server.stop(0)
        database.close()
    }

    private fun createWeatherRepo(
        locationRaceTimeoutMs: Long = 6_000L,
        onActiveProviderQueried: (String) -> Unit = {},
        currentLocationRequester: (
            LocationManager,
            String,
            CancellationSignal,
            Executor,
            Consumer<Location?>,
        ) -> Unit = { lm, provider, signal, executor, consumer ->
            @Suppress("MissingPermission")
            lm.getCurrentLocation(provider, signal, executor, consumer)
        },
    ): OpenMeteoWeatherRepository = OpenMeteoWeatherRepository(
        context = context,
        repositoryProvider = { repository },
        directBootStore = directBootStore,
        timeProvider = timeProvider,
        geocodingBaseUrl = baseUrl,
        forecastBaseUrl = baseUrl,
        metNorwayBaseUrl = baseUrl,
        brightSkyBaseUrl = baseUrl,
        locationRaceTimeoutMs = locationRaceTimeoutMs,
        onActiveProviderQueried = onActiveProviderQueried,
        currentLocationRequester = currentLocationRequester,
    )

    @Test
    fun mapCodesAndSymbols_coverEveryCondition() {
        // Open-Meteo / Meteo-France WMO codes
        assertEquals(WeatherCondition.CLEAR, OpenMeteoWeatherRepository.mapWmoCode(0))
        assertEquals(WeatherCondition.PARTLY_CLOUDY, OpenMeteoWeatherRepository.mapWmoCode(2))
        assertEquals(WeatherCondition.OVERCAST, OpenMeteoWeatherRepository.mapWmoCode(3, cloudCover = 1f))
        assertEquals(WeatherCondition.CLOUDY, OpenMeteoWeatherRepository.mapWmoCode(3, cloudCover = 0.7f))
        assertEquals(WeatherCondition.DRIZZLE, OpenMeteoWeatherRepository.mapWmoCode(53))
        assertEquals(WeatherCondition.SLEET, OpenMeteoWeatherRepository.mapWmoCode(66))
        assertEquals(WeatherCondition.FOG, OpenMeteoWeatherRepository.mapWmoCode(45))
        assertEquals(WeatherCondition.RAIN, OpenMeteoWeatherRepository.mapWmoCode(61))
        assertEquals(WeatherCondition.RAIN, OpenMeteoWeatherRepository.mapWmoCode(80))
        assertEquals(WeatherCondition.SNOW, OpenMeteoWeatherRepository.mapWmoCode(73))
        assertEquals(WeatherCondition.STORM, OpenMeteoWeatherRepository.mapWmoCode(95))

        // MET Norway symbol_code mappings
        assertEquals(WeatherCondition.STORM, OpenMeteoWeatherRepository.mapMetNorwaySymbol("heavyrainandthunder_night"))
        assertEquals(WeatherCondition.SLEET, OpenMeteoWeatherRepository.mapMetNorwaySymbol("lightsleetshowers_day"))
        assertEquals(WeatherCondition.RAIN, OpenMeteoWeatherRepository.mapMetNorwaySymbol("lightrain_day"))
        assertEquals(WeatherCondition.FOG, OpenMeteoWeatherRepository.mapMetNorwaySymbol("fog"))
        assertEquals(WeatherCondition.CLEAR, OpenMeteoWeatherRepository.mapMetNorwaySymbol("clearsky_night"))
        assertEquals(WeatherCondition.PARTLY_CLOUDY, OpenMeteoWeatherRepository.mapMetNorwaySymbol("partlycloudy_day"))

        // Bright Sky (DWD) icon mappings
        assertEquals(WeatherCondition.CLEAR, OpenMeteoWeatherRepository.mapBrightSkyIcon("clear-day"))
        assertEquals(WeatherCondition.PARTLY_CLOUDY, OpenMeteoWeatherRepository.mapBrightSkyIcon("partly-cloudy-night"))
        assertEquals(WeatherCondition.FOG, OpenMeteoWeatherRepository.mapBrightSkyIcon("fog"))
        assertEquals(WeatherCondition.RAIN, OpenMeteoWeatherRepository.mapBrightSkyIcon("rain"))
        assertEquals(WeatherCondition.SLEET, OpenMeteoWeatherRepository.mapBrightSkyIcon("sleet"))
        assertEquals(WeatherCondition.STORM, OpenMeteoWeatherRepository.mapBrightSkyIcon("thunderstorm"))
    }

    @Test
    fun forecastHours_areParsedForEveryProviderThatHasThem() {
        val openMeteo = OpenMeteoWeatherRepository.parseForecastSnapshot(
            """
            {"current":{"temperature_2m":7.1,"weather_code":3,"is_day":1,"cloud_cover":100,"wind_speed_10m":6.9},
             "hourly":{"time":[1798016400,1798020000],"temperature_2m":[7.0,null],"weather_code":[65,3],
                       "cloud_cover":[100,60],"wind_speed_10m":[22.0,7.8]}}
            """.trimIndent(),
            "Paris",
            1_798_016_400_000L,
        )!!
        assertEquals(WeatherCondition.OVERCAST, openMeteo.condition)
        val hour = openMeteo.hourly.single() // the hour without a temperature is dropped
        assertEquals(1_798_016_400_000L, hour.epochMillis)
        assertEquals(WeatherCondition.RAIN, hour.condition)
        assertEquals(1f, hour.intensity, 0f)
        assertEquals(22f, hour.windSpeedKmh, 0f)

        val metNorway = OpenMeteoWeatherRepository.parseMetNorwaySnapshot(
            """
            {"properties":{"timeseries":[{"time":"2026-12-23T06:00:00Z","data":{
              "instant":{"details":{"air_temperature":-3.0,"cloud_area_fraction":90.0,"wind_speed":10.0}},
              "next_1_hours":{"summary":{"symbol_code":"heavysnow"}}}}]}}
            """.trimIndent(),
            "Oslo",
            0L,
        )!!
        assertEquals(WeatherCondition.SNOW, metNorway.condition)
        assertEquals(1f, metNorway.intensity, 0f)
        assertEquals(36f, metNorway.windSpeedKmh, 0.01f)
        assertEquals(java.time.Instant.parse("2026-12-23T06:00:00Z").toEpochMilli(), metNorway.hourly.single().epochMillis)

        val brightSky = OpenMeteoWeatherRepository.parseBrightSkyHours(
            """{"weather":[{"timestamp":"2026-12-23T07:00:00+00:00","temperature":1.5,"icon":"rain","precipitation":8.0}]}""",
        )
        assertEquals(WeatherCondition.RAIN, brightSky.single().condition)
        assertEquals(1f, brightSky.single().intensity, 0f)
    }

    @Test
    fun searchCitiesSetCityAndRefresh_cachesInDirectBootAndHonorsTtl() = runTest {
        val weatherRepo = createWeatherRepo()

        assertTrue(weatherRepo.searchCities("a").isEmpty())

        val cities = weatherRepo.searchCities("Algiers")
        assertEquals(2, cities.size)
        assertEquals("Algiers", cities[0].name)
        assertEquals("Algeria", cities[0].country)

        repository.updateAppSettings { it.copy(weatherBackdropEnabled = true) }
        weatherRepo.setCity(WeatherCity("Algiers", "Algeria", 36.7538, 3.0588))

        val snapshot = weatherRepo.currentWeather.value
        assertNotNull(snapshot)
        assertEquals("Algiers", snapshot!!.cityName)
        assertEquals(18.4, snapshot.temperatureCelsius, 0.01)
        assertEquals(WeatherCondition.RAIN, snapshot.condition)
        assertFalse(snapshot.isDay)
        assertEquals(snapshot, directBootStore.getWeatherSnapshot())
        assertEquals(1, forecastHitCount.get())

        // Within the TTL, non-forced refresh serves cached snapshot without hitting network.
        timeProvider.nowMillis += 20 * 60_000L
        weatherRepo.refreshWeather(force = false)
        assertEquals(1, forecastHitCount.get())

        // After the TTL expires, refresh fetches fresh forecast.
        timeProvider.nowMillis += 2 * 60 * 60_000L
        weatherRepo.refreshWeather(force = false)
        assertEquals(2, forecastHitCount.get())

        // Clearing city clears cached snapshot.
        weatherRepo.setCity(null)
        assertNull(weatherRepo.currentWeather.value)
        assertNull(directBootStore.getWeatherSnapshot())
    }

    @Test
    fun meteoFranceMetNorwayAndBrightSky_routeParseAndFallbackCleanly() = runTest {
        val weatherRepo = createWeatherRepo()
        repository.updateAppSettings {
            it.copy(
                weatherBackdropEnabled = true,
                weatherProvider = WeatherProvider.METEO_FRANCE,
            )
        }
        weatherRepo.setCity(WeatherCity("Paris", "France", 48.8566, 2.3522))

        assertEquals(1, meteoFranceHitCount.get())
        val franceSnap = weatherRepo.currentWeather.value!!
        assertEquals(14.2, franceSnap.temperatureCelsius, 0.01)
        assertEquals(WeatherCondition.CLEAR, franceSnap.condition)
        assertTrue(franceSnap.isDay)

        // Switch to MET Norway -> verifies descriptive User-Agent & symbol_code + _night parsing
        repository.updateAppSettings { it.copy(weatherProvider = WeatherProvider.MET_NORWAY) }
        val norwaySnap = weatherRepo.refreshWeather(force = true)!!
        assertEquals(1, metNorwayHitCount.get())
        assertEquals(OpenMeteoWeatherRepository.USER_AGENT_MET_NORWAY, lastMetNorwayUserAgent.get())
        assertEquals(7.5, norwaySnap.temperatureCelsius, 0.01)
        assertEquals(WeatherCondition.STORM, norwaySnap.condition)
        assertFalse(norwaySnap.isDay)

        // Switch to Bright Sky (200 OK) -> parses DWD response
        repository.updateAppSettings { it.copy(weatherProvider = WeatherProvider.BRIGHT_SKY) }
        val brightSnap = weatherRepo.refreshWeather(force = true)!!
        assertEquals(1, brightSkyHitCount.get())
        assertEquals(2.1, brightSnap.temperatureCelsius, 0.01)
        assertEquals(WeatherCondition.SNOW, brightSnap.condition)

        // Bright Sky 404 (outside DWD coverage) -> automatically falls back to Open-Meteo!
        brightSkyStatusCode = 404
        val fallbackSnap = weatherRepo.refreshWeather(force = true)!!
        assertEquals(2, brightSkyHitCount.get())
        assertEquals(1, forecastHitCount.get())
        assertEquals(18.4, fallbackSnap.temperatureCelsius, 0.01)
        assertEquals(WeatherCondition.RAIN, fallbackSnap.condition)
    }

    @Test
    fun refreshWithCurrentLocation_returnsPermissionDeniedWhenCoarsePermissionDenied() = runTest {
        val weatherRepo = createWeatherRepo()
        val resolved = weatherRepo.refreshWithCurrentLocation()
        assertEquals(LocationWeatherResult.PermissionDenied, resolved)
    }

    @Test
    fun refreshWithCurrentLocation_returnsLocationDisabledWhenDeviceLocationOff() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        val locationManager = context.getSystemService(LocationManager::class.java)!!
        shadowOf(locationManager).setLocationEnabled(false)

        val weatherRepo = createWeatherRepo()
        val resolved = weatherRepo.refreshWithCurrentLocation()
        assertEquals(LocationWeatherResult.LocationDisabled, resolved)
    }

    @Test
    fun refreshWithCurrentLocation_returnsFixUnavailableAndNeverQueriesPassiveProvider() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        val locationManager = context.getSystemService(LocationManager::class.java)!!
        val shadowLm = shadowOf(locationManager)
        shadowLm.setLocationEnabled(true)
        shadowLm.setProviderEnabled(LocationManager.PASSIVE_PROVIDER, true)
        shadowLm.setProviderEnabled(LocationManager.FUSED_PROVIDER, false)
        shadowLm.setProviderEnabled(LocationManager.NETWORK_PROVIDER, false)
        shadowLm.setProviderEnabled(LocationManager.GPS_PROVIDER, false)

        val queriedProviders = Collections.synchronizedList(mutableListOf<String>())
        val weatherRepo = createWeatherRepo(onActiveProviderQueried = { queriedProviders.add(it) })
        val resolved = weatherRepo.refreshWithCurrentLocation()

        assertEquals(LocationWeatherResult.FixUnavailable, resolved)
        assertFalse(LocationManager.PASSIVE_PROVIDER in queriedProviders)
        assertFalse(LocationManager.PASSIVE_PROVIDER in OpenMeteoWeatherRepository.ACTIVE_LOCATION_PROVIDERS)
    }

    @Suppress("DEPRECATION")
    @Test
    fun refreshWithCurrentLocation_usesFreshCachedFixImmediatelyAndFetchesWeather() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        val locationManager = context.getSystemService(LocationManager::class.java)!!
        val shadowLm = shadowOf(locationManager)
        shadowLm.setLocationEnabled(true)
        shadowLm.setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)

        val freshFix = Location(LocationManager.NETWORK_PROVIDER).apply {
            latitude = 48.8566
            longitude = 2.3522
            time = timeProvider.nowMillis - 2 * 60_000L
        }
        shadowLm.setLastKnownLocation(LocationManager.NETWORK_PROVIDER, freshFix)

        val queriedProviders = Collections.synchronizedList(mutableListOf<String>())
        val weatherRepo = createWeatherRepo(onActiveProviderQueried = { queriedProviders.add(it) })
        val resolved = weatherRepo.refreshWithCurrentLocation()

        assertTrue(resolved is LocationWeatherResult.Success)
        val success = resolved as LocationWeatherResult.Success
        assertEquals(48.8566, success.city.latitude, 0.0001)
        assertEquals(2.3522, success.city.longitude, 0.0001)
        assertNotNull(success.snapshot)
        assertEquals(18.4, success.snapshot!!.temperatureCelsius, 0.01)
        assertTrue(queriedProviders.isEmpty())

        val persisted = repository.observeAppSettings().first()
        assertTrue(persisted.weatherUseCurrentLocation)
        assertEquals(48.8566, persisted.weatherLatitude!!, 0.0001)
        assertEquals(2.3522, persisted.weatherLongitude!!, 0.0001)
    }

    @Test
    fun refreshWithCurrentLocation_racesActiveProvidersInParallelCancelsSiblingsAndSkipsPassive() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        val locationManager = context.getSystemService(LocationManager::class.java)!!
        val shadowLm = shadowOf(locationManager)
        shadowLm.setLocationEnabled(true)
        shadowLm.setProviderEnabled(LocationManager.PASSIVE_PROVIDER, true)
        shadowLm.setProviderEnabled(LocationManager.FUSED_PROVIDER, true)
        shadowLm.setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        shadowLm.setProviderEnabled(LocationManager.GPS_PROVIDER, true)

        val queriedProviders = Collections.synchronizedList(mutableListOf<String>())
        val signalsByProvider = ConcurrentHashMap<String, CancellationSignal>()
        val winnerFix = Location(LocationManager.NETWORK_PROVIDER).apply {
            latitude = 36.7538
            longitude = 3.0588
            time = timeProvider.nowMillis
        }

        val weatherRepo = createWeatherRepo(
            locationRaceTimeoutMs = 2_000L,
            onActiveProviderQueried = { queriedProviders.add(it) },
            currentLocationRequester = { _, provider, signal, _, consumer ->
                signalsByProvider[provider] = signal
                if (provider == LocationManager.NETWORK_PROVIDER) {
                    consumer.accept(winnerFix)
                }
                // FUSED_PROVIDER and GPS_PROVIDER intentionally never call back to verify cancellation.
            },
        )

        val resolved = weatherRepo.refreshWithCurrentLocation()

        assertTrue(resolved is LocationWeatherResult.Success)
        val success = resolved as LocationWeatherResult.Success
        assertEquals(36.7538, success.city.latitude, 0.0001)
        assertEquals(3.0588, success.city.longitude, 0.0001)
        assertNotNull(success.snapshot)
        assertFalse(LocationManager.PASSIVE_PROVIDER in queriedProviders)
        assertFalse(signalsByProvider.containsKey(LocationManager.PASSIVE_PROVIDER))
        assertTrue(LocationManager.NETWORK_PROVIDER in queriedProviders)
        signalsByProvider
            .filterKeys { it != LocationManager.NETWORK_PROVIDER }
            .values
            .forEach { siblingSignal -> assertTrue(siblingSignal.isCanceled) }
    }

    @Suppress("DEPRECATION")
    @Test
    fun refreshWithCurrentLocation_fallsBackToStaleCacheWhenActiveRaceTimesOut() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        val locationManager = context.getSystemService(LocationManager::class.java)!!
        val shadowLm = shadowOf(locationManager)
        shadowLm.setLocationEnabled(true)
        shadowLm.setProviderEnabled(LocationManager.PASSIVE_PROVIDER, true)
        shadowLm.setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        shadowLm.setProviderEnabled(LocationManager.GPS_PROVIDER, true)

        // Cached fix is 45 minutes old (> 15m fresh window), so active providers must be raced first.
        val staleFix = Location(LocationManager.PASSIVE_PROVIDER).apply {
            latitude = 35.6762
            longitude = 139.6503
            time = timeProvider.nowMillis - 45 * 60_000L
        }
        shadowLm.setLastKnownLocation(LocationManager.PASSIVE_PROVIDER, staleFix)

        val queriedProviders = Collections.synchronizedList(mutableListOf<String>())
        val signals = Collections.synchronizedList(mutableListOf<CancellationSignal>())

        val weatherRepo = createWeatherRepo(
            locationRaceTimeoutMs = 150L,
            onActiveProviderQueried = { queriedProviders.add(it) },
            currentLocationRequester = { _, _, signal, _, _ ->
                signals.add(signal)
                // Intentionally never responds so the race hits timeout.
            },
        )

        val resolved = weatherRepo.refreshWithCurrentLocation()

        assertTrue(resolved is LocationWeatherResult.Success)
        val success = resolved as LocationWeatherResult.Success
        assertEquals(35.6762, success.city.latitude, 0.0001)
        assertEquals(139.6503, success.city.longitude, 0.0001)
        assertFalse(LocationManager.PASSIVE_PROVIDER in queriedProviders)
        assertTrue(queriedProviders.isNotEmpty())
        assertTrue(signals.isNotEmpty())
        assertTrue(signals.all { it.isCanceled })
    }

    @Suppress("DEPRECATION")
    @Test
    fun refreshWithCurrentLocation_stillSucceedsWithResolvedCityOnTransientForecastFailure() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        val locationManager = context.getSystemService(LocationManager::class.java)!!
        val shadowLm = shadowOf(locationManager)
        shadowLm.setLocationEnabled(true)
        shadowLm.setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)

        val freshFix = Location(LocationManager.NETWORK_PROVIDER).apply {
            latitude = 51.5072
            longitude = -0.1276
            time = timeProvider.nowMillis - 60_000L
        }
        shadowLm.setLastKnownLocation(LocationManager.NETWORK_PROVIDER, freshFix)

        forecastStatusCode = 500
        val weatherRepo = createWeatherRepo()
        val resolved = weatherRepo.refreshWithCurrentLocation()

        assertTrue(resolved is LocationWeatherResult.Success)
        val success = resolved as LocationWeatherResult.Success
        assertEquals(51.5072, success.city.latitude, 0.0001)
        assertEquals(-0.1276, success.city.longitude, 0.0001)
        assertNull(success.snapshot)

        val persisted = repository.observeAppSettings().first()
        assertTrue(persisted.weatherUseCurrentLocation)
        assertEquals(51.5072, persisted.weatherLatitude!!, 0.0001)
        assertEquals(-0.1276, persisted.weatherLongitude!!, 0.0001)
    }

    private class MutableTimeProvider(var nowMillis: Long) : TimeProvider {
        override fun nowEpochMillis(): Long = nowMillis
        override fun zoneId(): ZoneId = ZoneId.of("UTC")
    }

    private class NoOpScheduler : AlarmScheduler {
        override suspend fun rescheduleAll() = Unit
        override suspend fun rescheduleGroup(groupId: Long) = Unit
        override suspend fun scheduleAlarm(alarmWithGroup: AlarmWithGroup): Long? = null
        override fun cancelAlarm(alarmId: Long) = Unit
        override fun computeNextTriggerEpochMillis(
            alarm: AlarmItem,
            group: AlarmGroup,
            nowEpochMillis: Long,
            zoneId: ZoneId,
        ): Long? = null
        override fun getRemainingTodayAlarms(
            groupWithAlarms: GroupWithAlarms,
            nowEpochMillis: Long,
            zoneId: ZoneId,
        ): List<AlarmItem> = emptyList()
    }
}
