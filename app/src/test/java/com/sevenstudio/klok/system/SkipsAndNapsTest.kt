package com.sevenstudio.klok.system

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sevenstudio.klok.contract.TimeProvider
import com.sevenstudio.klok.data.AlarmRepositoryImpl
import com.sevenstudio.klok.data.CadenceDatabase
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.engine.AlarmSchedulerImpl
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.model.RepeatSchedule
import java.time.ZoneId
import java.time.ZonedDateTime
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class SkipsAndNapsTest {
    private val utc = ZoneId.of("UTC")
    private val evening = ZonedDateTime.of(2026, 6, 10, 22, 0, 0, 0, utc)
    private val clock = object : TimeProvider {
        override fun nowEpochMillis() = evening.toInstant().toEpochMilli()
        override fun zoneId() = utc
    }
    private lateinit var context: Context
    private lateinit var database: CadenceDatabase
    private lateinit var repository: AlarmRepositoryImpl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, CadenceDatabase::class.java).allowMainThreadQueries().build()
        val store = DirectBootAlarmStore(context)
        repository = AlarmRepositoryImpl(
            database = database,
            scheduler = AlarmSchedulerImpl(context, database.alarmGroupDao(), clock, store),
            timeProvider = clock,
            directBootStore = store,
        )
    }

    @After
    fun tearDown() = database.close()

    private fun millis(day: Int, hour: Int, minute: Int) =
        ZonedDateTime.of(2026, 6, day, hour, minute, 0, 0, utc).toInstant().toEpochMilli()

    private suspend fun group(schedule: RepeatSchedule, vararg alarms: AlarmItem): GroupWithAlarms =
        repository.getGroupWithAlarms(repository.createGroup(AlarmGroup(name = "Workday", defaultSchedule = schedule), alarms.toList()))!!

    private fun alarm(hour: Int, minute: Int, schedule: RepeatSchedule? = null) =
        AlarmItem(groupId = 0L, hour = hour, minute = minute, scheduleOverride = schedule)

    private suspend fun state() = WidgetState(
        groups = repository.getAllGroupsWithAlarms(), now = clock.nowEpochMillis(), zone = utc,
        lastSkip = Skips.last(context), napId = Naps.runningId(context),
    )

    @Test
    fun skippingInTheEvening_silencesTomorrow_andOnlyTomorrow() = runTest {
        val group = group(RepeatSchedule.DAILY, alarm(7, 0), alarm(7, 30))
        assertEquals(millis(11, 7, 0), state().next?.at)

        Skips.skipDay(context, repository, group, millis(11, 7, 0), clock.nowEpochMillis(), utc)

        assertEquals(millis(12, 7, 0), state().next?.at)
        assertEquals("Workday", state().undoable?.name)
    }

    @Test
    fun undo_bringsEverythingBack_includingAlarmsThatRingOnce() = runTest {
        val group = group(RepeatSchedule.DAILY, alarm(7, 0), alarm(6, 45, RepeatSchedule.ONCE))
        Skips.skipDay(context, repository, group, millis(11, 6, 45), clock.nowEpochMillis(), utc)
        // An alarm for once must not come back a day late.
        assertEquals(millis(12, 7, 0), state().next?.at)

        Skips.undo(context, repository)

        assertEquals(millis(11, 6, 45), state().next?.at)
        assertTrue(state().groups.single().alarms.all { it.isEnabled })
        assertNull(state().undoable)
    }

    @Test
    fun singleAlarm_isSkippedOnce_andCanBeBroughtBack() = runTest {
        val id = repository.addStandaloneAlarm(alarm(7, 0, RepeatSchedule.DAILY))
        Skips.skipAlarm(context, repository, id, millis(11, 7, 0))
        assertEquals(millis(12, 7, 0), state().next?.at)
        Skips.undo(context, repository)
        assertEquals(millis(11, 7, 0), state().next?.at)
    }

    @Test
    fun undoIsNoLongerOffered_onceTheGroupWasResumedInTheApp() = runTest {
        val group = group(RepeatSchedule.DAILY, alarm(7, 0))
        Skips.skipDay(context, repository, group, millis(11, 7, 0), clock.nowEpochMillis(), utc)
        repository.clearGroupSkip(group.group.id)
        assertNull(state().undoable)
    }

    @Test
    fun nap_ringsOnce_replacesTheLastOne_andCanBeCancelled() = runTest {
        Naps.start(context, repository, 20, evening)
        Naps.start(context, repository, 45, evening)
        assertEquals(1, state().singles.size)
        assertEquals(millis(10, 22, 45), state().nap?.at)
        assertTrue(state().nap!!.alarm.deleteAfterRing)

        Naps.cancel(context, repository)
        assertNull(state().nap)
        assertTrue(state().singles.isEmpty())
    }

    @Test
    fun nap_neverRingsEarly() {
        assertEquals(evening.plusMinutes(20), Naps.ringTime(evening, 20))
        assertEquals(evening.plusMinutes(21), Naps.ringTime(evening.plusSeconds(1), 20))
        assertFalse(Naps.ringTime(evening.plusSeconds(59), 45).isBefore(evening.plusSeconds(59).plusMinutes(45)))
    }
}
