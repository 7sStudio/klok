package com.sevenstudio.klok.engine

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sevenstudio.klok.contract.TimeProvider
import com.sevenstudio.klok.data.AlarmRepositoryImpl
import com.sevenstudio.klok.data.CadenceDatabase
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.EarlyMornings
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherHour
import com.sevenstudio.klok.model.WeatherSnapshot
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Alarms on mornings with bad weather, through the real scheduler, database and mirror. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class EarlyMorningsTest {
    private val zone: ZoneId = ZoneId.of("Europe/Paris")
    private val time = object : TimeProvider {
        var now = 0L
        override fun nowEpochMillis() = now
        override fun zoneId() = zone
    }
    private lateinit var context: Context
    private lateinit var database: CadenceDatabase
    private lateinit var store: DirectBootAlarmStore
    private lateinit var repository: AlarmRepositoryImpl

    /** Wednesday evening; the snow comes on Thursday. */
    private fun at(day: Int, hour: Int, minute: Int = 0) =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, CadenceDatabase::class.java).allowMainThreadQueries().build()
        store = DirectBootAlarmStore(context)
        time.now = at(16, 21)
        repository = AlarmRepositoryImpl(database, AlarmSchedulerImpl(context, database.alarmGroupDao(), time, store), time, store)
    }

    @After
    fun tearDown() = database.close()

    private fun forecast(condition: WeatherCondition?, day: Int = 17, hour: Int = 6, intensity: Float = 1f) = store.saveWeatherSnapshot(
        WeatherSnapshot(
            "Paris", 0.0, WeatherCondition.CLOUDY, isDay = false, fetchedAtEpochMillis = time.now,
            hourly = (0..23).map { h ->
                WeatherHour(at(day, h), 0.0, if (h == hour && condition != null) condition else WeatherCondition.CLOUDY, intensity)
            },
        ),
    )

    private suspend fun workday(schedule: RepeatSchedule = RepeatSchedule.DAILY, vararg minutes: Int = intArrayOf(45)): Long {
        repository.updateAppSettings { it.copy(weatherBackdropEnabled = true, weatherEarlyMinutes = 15) }
        return repository.createGroup(
            AlarmGroup(name = "Workday", isEnabled = true, defaultSchedule = schedule),
            minutes.map { AlarmItem(groupId = 0L, hour = 6, minute = it, createdAtEpochMillis = at(1, 12)) },
        )
    }

    private suspend fun next(groupId: Long) = repository.getGroupWithAlarms(groupId)!!.nextTriggerEpochMillis

    private fun armed() = store.getAllSnapshots().single()

    @Test
    fun snowRingsEarlier_andOnlyThatMorning() = runTest {
        forecast(WeatherCondition.SNOW, hour = 2)
        val group = workday()
        assertEquals(at(17, 6, 30), next(group))
        val payload = armed()
        assertEquals(at(17, 6, 30), payload.triggerEpochMillis)
        assertEquals(at(17, 6, 45), payload.setForEpochMillis)
        assertEquals(6 to 30, payload.scheduledHour to payload.scheduledMinute)
        assertEquals("15 min earlier: snow", payload.earlyNote)
        assertEquals(payload, AlarmTriggerPayload.fromIntent(payload.writeToIntent(android.content.Intent())))

        time.now = at(17, 12)
        assertEquals(at(18, 6, 45), next(group))
    }

    @Test
    fun onlyWeatherThatSlowsPeopleDownCounts() {
        fun bad(condition: WeatherCondition, hour: Int, intensity: Float) =
            EarlyMornings.badDays(listOf(WeatherHour(at(17, hour), 0.0, condition, intensity)), zone)[LocalDate.of(2026, 12, 17)]
        assertEquals(WeatherCondition.RAIN, bad(WeatherCondition.RAIN, 7, 1f))
        assertNull(bad(WeatherCondition.RAIN, 7, 0.5f))
        assertNull(bad(WeatherCondition.RAIN, 2, 1f))
        assertNull(bad(WeatherCondition.SNOW, 15, 1f))
        assertEquals(WeatherCondition.SNOW, bad(WeatherCondition.SNOW, 1, 0.2f))
        assertNull(bad(WeatherCondition.DRIZZLE, 7, 1f))
        assertEquals(WeatherCondition.STORM, bad(WeatherCondition.STORM, 8, 0.6f))
    }

    @Test
    fun offUnlessChosen_andOffWithoutLiveWeather() = runTest {
        forecast(WeatherCondition.SNOW)
        val group = workday()
        repository.updateAppSettings { it.copy(weatherEarlyMinutes = 0) }
        assertEquals(at(17, 6, 45), armed().triggerEpochMillis)
        repository.updateAppSettings { it.copy(weatherEarlyMinutes = 30) }
        assertEquals(at(17, 6, 15), armed().triggerEpochMillis)
        repository.updateAppSettings { it.copy(weatherBackdropEnabled = false) }
        assertEquals(at(17, 6, 45), armed().triggerEpochMillis)
        assertEquals(at(17, 6, 45), next(group))
    }

    @Test
    fun anAlarmThatRangEarlyDoesNotRingAgainAtItsSetTime() = runTest {
        forecast(WeatherCondition.SNOW)
        val group = workday()
        val payload = armed()
        time.now = at(17, 6, 30) + 20L
        store.markRungEarly(payload.alarmId, payload.setForEpochMillis)
        time.now = at(17, 6, 31)
        repository.recordAlarmDismissed(payload.alarmId)
        assertEquals(at(18, 6, 45), next(group))
        assertEquals(at(18, 6, 45), armed().triggerEpochMillis)

        // Not even when the forecast takes it all back, or the feature is switched off.
        forecast(null)
        repository.updateAppSettings { it.copy(weatherEarlyMinutes = 0) }
        assertEquals(at(18, 6, 45), armed().triggerEpochMillis)
    }

    @Test
    fun snoozingAnEarlyAlarmStillWorks() = runTest {
        forecast(WeatherCondition.SNOW)
        val group = workday()
        val payload = armed()
        time.now = at(17, 6, 31)
        store.markRungEarly(payload.alarmId, payload.setForEpochMillis)
        repository.recordAlarmSnoozed(payload.alarmId, at(17, 6, 40), 1)
        assertEquals(at(17, 6, 40), armed().triggerEpochMillis)
        assertTrue(armed().isSnooze)
        assertEquals(0, armed().earlyMinutes)
        time.now = at(17, 6, 41)
        repository.recordAlarmDismissed(payload.alarmId)
        assertEquals(at(18, 6, 45), next(group))
    }

    @Test
    fun aSkippedAlarmStaysSkippedWhenTheSnowIsCancelled() = runTest {
        forecast(WeatherCondition.SNOW)
        val group = workday()
        repository.skipNextAlarm(armed().alarmId)
        assertEquals(at(18, 6, 45), next(group))
        forecast(null)
        assertEquals(at(18, 6, 45), next(group))
    }

    @Test
    fun aRowOfAlarmsKeepsItsGaps_evenIfTheForecastChangesHalfway() = runTest {
        forecast(WeatherCondition.SNOW)
        val group = workday(RepeatSchedule.DAILY, 30, 45, 55)
        assertEquals(
            listOf(at(17, 6, 15), at(17, 6, 30), at(17, 6, 40)),
            store.getAllSnapshots().map { it.triggerEpochMillis },
        )
        val first = store.getAllSnapshots().first()
        assertEquals(2, first.remainingInGroupTodayCount)
        time.now = at(17, 6, 15) + 20L
        store.markRungEarly(first.alarmId, first.setForEpochMillis)
        forecast(null)
        assertEquals(at(17, 6, 30), next(group))
    }

    @Test
    fun tooLateToBeEarlyMeansOnTime() = runTest {
        val group = workday()
        time.now = at(17, 6, 35)
        forecast(WeatherCondition.SNOW)
        assertEquals(at(17, 6, 45), next(group))
    }

    @Test
    fun oneTimeAlarmsMoveToo_butNapsAndAfternoonsDoNot() = runTest {
        forecast(WeatherCondition.SNOW, hour = 9)
        val once = workday(RepeatSchedule.ONCE)
        assertEquals(at(17, 6, 30), next(once))
        val payload = armed()
        time.now = at(17, 6, 31)
        store.markRungEarly(payload.alarmId, payload.setForEpochMillis)
        repository.recordAlarmDismissed(payload.alarmId)
        assertTrue(store.getAllSnapshots().isEmpty())

        time.now = at(17, 8)
        repository.addStandaloneAlarm(AlarmItem(groupId = 0L, hour = 8, minute = 20))
        assertEquals(at(17, 8, 20), armed().triggerEpochMillis)
        repository.addStandaloneAlarm(AlarmItem(groupId = 0L, hour = 14, minute = 0, createdAtEpochMillis = at(1, 12)))
        assertEquals(at(17, 14), store.getAllSnapshots().last().triggerEpochMillis)
    }

    @Test
    fun theForecastIsReadBeforeTheFirstAlarmOfTheMorning() = runTest {
        forecast(WeatherCondition.SNOW)
        workday(RepeatSchedule.DAILY, 30, 45)
        assertEquals(at(17, 5, 15), Evening.nextForecastLook(store.getAllSnapshots(), time.now, zone))
        assertNull(Evening.nextForecastLook(store.getAllSnapshots(), at(17, 5, 15), zone))
    }
}
