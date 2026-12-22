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
            start()
        }
        baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @After
    fun tearDown() {
        server.stop(0)
        database.close()
    }

    @Test
    fun mapWmoCode_coversAllSixOledWeatherBuckets() {
        assertEquals(WeatherCondition.CLEAR, OpenMeteoWeatherRepository.mapWmoCode(0))
        assertEquals(WeatherCondition.CLOUDY, OpenMeteoWeatherRepository.mapWmoCode(2))
        assertEquals(WeatherCondition.FOG, OpenMeteoWeatherRepository.mapWmoCode(45))
        assertEquals(WeatherCondition.RAIN, OpenMeteoWeatherRepository.mapWmoCode(61))
        assertEquals(WeatherCondition.RAIN, OpenMeteoWeatherRepository.mapWmoCode(80))
        assertEquals(WeatherCondition.SNOW, OpenMeteoWeatherRepository.mapWmoCode(73))
        assertEquals(WeatherCondition.STORM, OpenMeteoWeatherRepository.mapWmoCode(95))
    }

    @Test
    fun searchCitiesSetCityAndRefresh_cachesInDirectBootAndHonorsTtl() = runTest {
        val weatherRepo = OpenMeteoWeatherRepository(
            context = context,
            repositoryProvider = { repository },
            directBootStore = directBootStore,
            timeProvider = timeProvider,
            geocodingBaseUrl = baseUrl,
            forecastBaseUrl = baseUrl,
        )

        // Short queries skip network cleanly.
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
