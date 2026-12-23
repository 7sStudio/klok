package com.sevenstudio.klok.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sevenstudio.klok.contract.AlarmScheduler
import com.sevenstudio.klok.contract.TimeProvider
import com.sevenstudio.klok.engine.AlarmSchedulerImpl
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherHour
import com.sevenstudio.klok.model.WeatherSnapshot
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** Actions taken on a ringing alarm before first unlock must survive the unlock. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class DirectBootOutcomeTest {

    private val zone = ZoneId.of("UTC")
    private var now = Instant.parse("2026-12-23T07:01:00Z").toEpochMilli()
    private val time = object : TimeProvider {
        override fun nowEpochMillis() = now
        override fun nowZonedDateTime(): ZonedDateTime = Instant.ofEpochMilli(now).atZone(zone)
        override fun zoneId() = zone
    }
    private lateinit var database: CadenceDatabase
    private lateinit var store: DirectBootAlarmStore
    private lateinit var scheduler: AlarmScheduler
    private lateinit var repository: AlarmRepositoryImpl

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, CadenceDatabase::class.java).allowMainThreadQueries().build()
        store = DirectBootAlarmStore(context)
        scheduler = AlarmSchedulerImpl(context, database.alarmGroupDao(), time, store)
        repository = AlarmRepositoryImpl(database, scheduler, time, store)
    }

    @After
    fun tearDown() = database.close()

    private suspend fun oneShot(): Pair<Long, Long> {
        val groupId = repository.createGroup(
            AlarmGroup(name = "Morning", isEnabled = true, defaultSchedule = RepeatSchedule.ONCE),
            listOf(AlarmItem(groupId = 0L, hour = 7, minute = 0, isEnabled = true)),
        )
        return groupId to repository.getGroupWithAlarms(groupId)!!.alarms.single().id
    }

    @Test
    fun snoozeBeforeUnlock_isStillArmedAfterRescheduleAll() = runTest {
        val (groupId, alarmId) = oneShot()
        val snoozedUntil = now + 9 * 60_000L
        store.recordOutcome(DirectBootOutcome(alarmId, groupId, DirectBootOutcome.Action.SNOOZED, snoozedUntil, 1))

        repository.applyDirectBootOutcomes()
        scheduler.rescheduleAll()

        assertEquals(snoozedUntil, store.getAllSnapshots().single().triggerEpochMillis)
        assertTrue(store.takeOutcomes().isEmpty())
    }

    @Test
    fun oneShotDismissedBeforeUnlock_doesNotReturnTomorrow() = runTest {
        val (groupId, alarmId) = oneShot()
        store.recordOutcome(DirectBootOutcome(alarmId, groupId, DirectBootOutcome.Action.SNOOZED, now + 60_000L, 1))
        store.recordOutcome(DirectBootOutcome(alarmId, groupId, DirectBootOutcome.Action.DISMISSED))

        repository.applyDirectBootOutcomes()
        scheduler.rescheduleAll()

        assertFalse(repository.getAlarmWithGroup(alarmId)!!.alarm.isEnabled)
        assertTrue(store.getAllSnapshots().isEmpty())
    }

    @Test
    fun shiftingAcrossMidnight_movesTheWeekdayAndUndoRestoresIt() = runTest {
        val friday = RepeatSchedule(setOf(DayOfWeek.FRIDAY))
        val groupId = repository.createGroup(
            AlarmGroup(name = "Late", isEnabled = true, defaultSchedule = friday),
            listOf(AlarmItem(groupId = 0L, hour = 23, minute = 50, isEnabled = true)),
        )
        repository.shiftGroupAlarms(groupId, 30)
        val shifted = repository.getGroupWithAlarms(groupId)!!.alarms.single()
        assertEquals(0 to 20, shifted.hour to shifted.minute)
        assertEquals(setOf(DayOfWeek.SATURDAY), shifted.scheduleOverride!!.days)

        repository.shiftGroupAlarms(groupId, -30)
        val restored = repository.getGroupWithAlarms(groupId)!!.alarms.single()
        assertEquals(23 to 50, restored.hour to restored.minute)
        assertNull(restored.scheduleOverride)
    }

    @Test
    fun weatherForecast_survivesStorage() {
        val snapshot = WeatherSnapshot(
            cityName = "Paris",
            temperatureCelsius = 3.0,
            condition = WeatherCondition.STORM,
            isDay = true,
            fetchedAtEpochMillis = now,
            intensity = 0.75f,
            cloudCover = 0.5f,
            windSpeedKmh = 41f,
            hasHail = true,
            latitude = 48.85,
            longitude = 2.35,
            hourly = listOf(WeatherHour(now, 2.0, WeatherCondition.SLEET, 0.25f, null, 12f)),
        )
        store.saveWeatherSnapshot(snapshot)
        assertEquals(snapshot, store.getWeatherSnapshot())
    }
}
