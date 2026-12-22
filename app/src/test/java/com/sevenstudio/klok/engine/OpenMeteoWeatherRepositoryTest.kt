package com.sevenstudio.klok.engine

import android.app.Application
import android.content.Context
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
import com.sevenstudio.klok.model.WeatherCity
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherProvider
import com.sun.net.httpserver.HttpServer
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
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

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
                val body = """
                    {
                      "current": {
                        "temperature_2m": 18.4,
                        "weather_code": 61,
                        "is_day": 0
                      }
                    }
                """.trimIndent().toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, body.size.toLong())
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

    private fun createWeatherRepo(): OpenMeteoWeatherRepository = OpenMeteoWeatherRepository(
        context = context,
        repositoryProvider = { repository },
        directBootStore = directBootStore,
        timeProvider = timeProvider,
        geocodingBaseUrl = baseUrl,
        forecastBaseUrl = baseUrl,
        metNorwayBaseUrl = baseUrl,
        brightSkyBaseUrl = baseUrl,
    )

    @Test
    fun mapCodesAndSymbols_coverAllSixOledWeatherBuckets() {
        // Open-Meteo / Meteo-France WMO codes
        assertEquals(WeatherCondition.CLEAR, OpenMeteoWeatherRepository.mapWmoCode(0))
        assertEquals(WeatherCondition.CLOUDY, OpenMeteoWeatherRepository.mapWmoCode(2))
        assertEquals(WeatherCondition.FOG, OpenMeteoWeatherRepository.mapWmoCode(45))
        assertEquals(WeatherCondition.RAIN, OpenMeteoWeatherRepository.mapWmoCode(61))
        assertEquals(WeatherCondition.RAIN, OpenMeteoWeatherRepository.mapWmoCode(80))
        assertEquals(WeatherCondition.SNOW, OpenMeteoWeatherRepository.mapWmoCode(73))
        assertEquals(WeatherCondition.STORM, OpenMeteoWeatherRepository.mapWmoCode(95))

        // MET Norway symbol_code mappings
        assertEquals(WeatherCondition.STORM, OpenMeteoWeatherRepository.mapMetNorwaySymbol("heavyrainandthunder_night"))
        assertEquals(WeatherCondition.SNOW, OpenMeteoWeatherRepository.mapMetNorwaySymbol("lightsleetshowers_day"))
        assertEquals(WeatherCondition.RAIN, OpenMeteoWeatherRepository.mapMetNorwaySymbol("lightrain_day"))
        assertEquals(WeatherCondition.FOG, OpenMeteoWeatherRepository.mapMetNorwaySymbol("fog"))
        assertEquals(WeatherCondition.CLEAR, OpenMeteoWeatherRepository.mapMetNorwaySymbol("clearsky_night"))
        assertEquals(WeatherCondition.CLOUDY, OpenMeteoWeatherRepository.mapMetNorwaySymbol("partlycloudy_day"))

        // Bright Sky (DWD) icon mappings
        assertEquals(WeatherCondition.CLEAR, OpenMeteoWeatherRepository.mapBrightSkyIcon("clear-day"))
        assertEquals(WeatherCondition.CLOUDY, OpenMeteoWeatherRepository.mapBrightSkyIcon("partly-cloudy-night"))
        assertEquals(WeatherCondition.FOG, OpenMeteoWeatherRepository.mapBrightSkyIcon("fog"))
        assertEquals(WeatherCondition.RAIN, OpenMeteoWeatherRepository.mapBrightSkyIcon("rain"))
        assertEquals(WeatherCondition.SNOW, OpenMeteoWeatherRepository.mapBrightSkyIcon("sleet"))
        assertEquals(WeatherCondition.STORM, OpenMeteoWeatherRepository.mapBrightSkyIcon("thunderstorm"))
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

        // Within 2h TTL, non-forced refresh serves cached snapshot without hitting network.
        timeProvider.nowMillis += 30 * 60_000L
        weatherRepo.refreshWeather(force = false)
        assertEquals(1, forecastHitCount.get())

        // After 2h TTL expires, refresh fetches fresh forecast.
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
    fun refreshWithCurrentLocation_returnsNullSafelyWhenCoarsePermissionDenied() = runTest {
        val weatherRepo = createWeatherRepo()
        val resolved = weatherRepo.refreshWithCurrentLocation()
        assertNull(resolved)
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
