package com.sevenstudio.klok.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sevenstudio.klok.contract.AlarmScheduler
import com.sevenstudio.klok.contract.TimeProvider
import com.sevenstudio.klok.contract.WidgetAndTileUpdater
import com.sevenstudio.klok.engine.AlarmTimeCalculator
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.AlarmWithGroup
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.GroupColor
import com.sevenstudio.klok.model.GroupIcon
import com.sevenstudio.klok.model.GroupPreset
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.SequenceSpec
import com.sevenstudio.klok.model.ThemeMode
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
import org.robolectric.annotation.Config
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class AlarmRepositoryImplTest {

    private lateinit var context: Context
    private lateinit var database: CadenceDatabase
    private lateinit var directBootStore: DirectBootAlarmStore
    private lateinit var fakeTime: MutableTimeProvider
    private lateinit var fakeScheduler: RecordingAlarmScheduler
    private lateinit var fakeWidgetUpdater: CountingWidgetUpdater
    private lateinit var repository: AlarmRepositoryImpl
    private val autoUpdateCallbacks = mutableListOf<Boolean>()

    private val utc: ZoneId = ZoneId.of("UTC")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, CadenceDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        directBootStore = DirectBootAlarmStore(context)
        // Wednesday 2026-06-10 07:25:00 UTC
        fakeTime = MutableTimeProvider(
            nowMillis = ZonedDateTime.of(2026, 6, 10, 7, 25, 0, 0, utc).toInstant().toEpochMilli(),
            zone = utc,
        )
        fakeScheduler = RecordingAlarmScheduler()
        fakeWidgetUpdater = CountingWidgetUpdater()
        autoUpdateCallbacks.clear()
        repository = AlarmRepositoryImpl(
            database = database,
            scheduler = fakeScheduler,
            timeProvider = fakeTime,
            directBootStore = directBootStore,
            widgetAndTileUpdater = fakeWidgetUpdater,
            onAutoUpdateCheckChanged = { autoUpdateCallbacks.add(it) },
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun masterGroupToggleOffAndOn_preservesIndividualAlarmEnabledStates() = runTest {
        val groupId = repository.createGroup(
            group = AlarmGroup(name = "Morning", isEnabled = true, defaultSchedule = RepeatSchedule.WEEKDAYS),
            initialAlarms = listOf(
                AlarmItem(groupId = 0, hour = 7, minute = 23, isEnabled = true),
                AlarmItem(groupId = 0, hour = 7, minute = 25, isEnabled = false),
                AlarmItem(groupId = 0, hour = 7, minute = 27, isEnabled = true),
            ),
        )

        // Turn master group toggle OFF
        repository.setGroupEnabled(groupId, enabled = false)
        val afterOff = repository.getGroupWithAlarms(groupId)!!
        assertFalse(afterOff.group.isEnabled)
        assertEquals(0, afterOff.activeAlarmCount)
        assertNull(afterOff.nextTriggerEpochMillis)
        // Individual alarm enabled states MUST be preserved!
        assertEquals(listOf(true, false, true), afterOff.alarms.map { it.isEnabled })

        // Turn master group toggle back ON -> restores exact [true, false, true] alarms!
        repository.setGroupEnabled(groupId, enabled = true)
        val afterOn = repository.getGroupWithAlarms(groupId)!!
        assertTrue(afterOn.group.isEnabled)
        assertEquals(2, afterOn.activeAlarmCount)
        assertEquals(listOf(true, false, true), afterOn.alarms.map { it.isEnabled })
        assertNotNull(afterOn.nextTriggerEpochMillis)
        assertTrue(fakeScheduler.rescheduledGroupIds.contains(groupId))
    }

    @Test
    fun imAwakeSkipRemainingInGroup_skipsTodayAndUndoRestoresImmediately() = runTest {
        val groupId = repository.createGroupFromPreset(GroupPreset.HEAVY_SLEEPER)
        // Heavy sleeper has 7:23, 7:25, 7:27, 7:30, 8:00, 8:50. Now is 07:25:00 Wednesday.
        val before = repository.getGroupWithAlarms(groupId)!!
        assertEquals(6, before.totalAlarmCount)
        assertEquals(4, before.remainingTodayCount) // 7:27, 7:30, 8:00, 8:50

        val skippedCount = repository.skipRemainingInGroupToday(groupId)
        assertEquals(4, skippedCount)

        val afterSkip = repository.getGroupWithAlarms(groupId)!!
        assertEquals(0, afterSkip.remainingTodayCount)
        assertFalse(afterSkip.hasUpcomingToday)
        assertTrue(afterSkip.group.isSkippedAt(fakeTime.nowEpochMillis()))
        // Next trigger automatically advances to Thursday 07:23!
        val expectedThursday723 = ZonedDateTime.of(2026, 6, 11, 7, 23, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals(expectedThursday723, afterSkip.nextTriggerEpochMillis)

        // Undo / Clear skip immediately restores today's 4 remaining alarms!
        repository.clearGroupSkip(groupId)
        val afterUndo = repository.getGroupWithAlarms(groupId)!!
        assertEquals(4, afterUndo.remainingTodayCount)
        assertTrue(afterUndo.hasUpcomingToday)
        val expectedToday727 = ZonedDateTime.of(2026, 6, 10, 7, 27, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals(expectedToday727, afterUndo.nextTriggerEpochMillis)
    }

    @Test
    fun addAlarmSequence_insertsBurstAndCustomTimesAtomically() = runTest {
        val groupId = repository.createGroup(AlarmGroup(name = "Burst"))

        val burstIds = repository.addAlarmSequence(
            groupId = groupId,
            spec = SequenceSpec.IntervalBurst(
                startHour = 7,
                startMinute = 23,
                intervalMinutes = 2,
                count = 3,
                labelPrefix = "Wake",
            ),
        )
        assertEquals(3, burstIds.size)

        val customIds = repository.addAlarmSequence(
            groupId = groupId,
            spec = SequenceSpec.CustomTimes(
                times = listOf(LocalTime.of(8, 50), LocalTime.of(8, 0), LocalTime.of(7, 30)),
            ),
        )
        assertEquals(3, customIds.size)

        val group = repository.getGroupWithAlarms(groupId)!!
        assertEquals(
            listOf(
                LocalTime.of(7, 23),
                LocalTime.of(7, 25),
                LocalTime.of(7, 27),
                LocalTime.of(7, 30),
                LocalTime.of(8, 0),
                LocalTime.of(8, 50),
            ),
            group.alarms.map { it.localTime },
        )
        assertEquals("Wake 1", group.alarms[0].label)
    }

    @Test
    fun deleteGroup_cascadeDeletesAlarmsAndCancelsAllPendingIntents() = runTest {
        val groupId = repository.createGroupFromPreset(GroupPreset.WORKDAY_ROUTINE)
        val createdAlarmIds = repository.getGroupWithAlarms(groupId)!!.alarms.map { it.id }
        assertEquals(4, createdAlarmIds.size)

        repository.deleteGroup(groupId)

        assertNull(repository.getGroupWithAlarms(groupId))
        assertEquals(createdAlarmIds.toSet(), fakeScheduler.cancelledAlarmIds.toSet())
    }

    @Test
    fun duplicateGroup_copiesAlarmsAndPreservesIndividualStates() = runTest {
        val groupId = repository.createGroup(
            group = AlarmGroup(name = "Weekday", color = GroupColor.OCEAN, icon = GroupIcon.WORK),
            initialAlarms = listOf(
                AlarmItem(groupId = 0, hour = 7, minute = 0, isEnabled = true, label = "First"),
                AlarmItem(groupId = 0, hour = 7, minute = 15, isEnabled = false, label = "Second"),
            ),
        )

        val copyId = repository.duplicateGroup(groupId, "Weekday Copy")
        val copy = repository.getGroupWithAlarms(copyId)!!
        assertEquals("Weekday Copy", copy.group.name)
        assertEquals(GroupColor.OCEAN, copy.group.color)
        assertEquals(2, copy.alarms.size)
        assertEquals(listOf(true, false), copy.alarms.map { it.isEnabled })
        assertEquals(listOf("First", "Second"), copy.alarms.map { it.label })
    }

    @Test
    fun recordAlarmDismissed_disablesOneShotAndKeepsRepeatingEnabled() = runTest {
        val groupId = repository.createGroup(
            group = AlarmGroup(name = "Mixed", defaultSchedule = RepeatSchedule.WEEKDAYS),
            initialAlarms = listOf(
                AlarmItem(groupId = 0, hour = 7, minute = 30, scheduleOverride = RepeatSchedule.ONCE),
                AlarmItem(groupId = 0, hour = 8, minute = 0, scheduleOverride = null),
            ),
        )
        val alarms = repository.getGroupWithAlarms(groupId)!!.alarms
        val oneShotId = alarms[0].id
        val repeatingId = alarms[1].id

        repository.recordAlarmSnoozed(oneShotId, fakeTime.nowEpochMillis() + 300_000L, 1)
        repository.recordAlarmSnoozed(repeatingId, fakeTime.nowEpochMillis() + 300_000L, 1)

        repository.recordAlarmDismissed(oneShotId)
        repository.recordAlarmDismissed(repeatingId)

        val oneShotAfter = repository.getAlarmWithGroup(oneShotId)!!.alarm
        val repeatingAfter = repository.getAlarmWithGroup(repeatingId)!!.alarm

        assertFalse(oneShotAfter.isEnabled)
        assertNull(oneShotAfter.snoozedUntilEpochMillis)
        assertEquals(0, oneShotAfter.currentSnoozeCount)

        assertTrue(repeatingAfter.isEnabled)
        assertNull(repeatingAfter.snoozedUntilEpochMillis)
        assertEquals(0, repeatingAfter.currentSnoozeCount)
    }

    @Test
    fun seedDefaultDataIfEmpty_startsCompletelyEmptyWithZeroGroupsAndAlarms() = runTest {
        repository.seedDefaultDataIfEmpty()
        val firstRun = repository.getAllGroupsWithAlarms()
        assertTrue(firstRun.isEmpty())
        assertEquals(0, firstRun.sumOf { it.alarms.size })
        assertNull(repository.observeNextUpcomingAlarm().first())

        repository.seedDefaultDataIfEmpty()
        assertTrue(repository.getAllGroupsWithAlarms().isEmpty())
    }

    @Test
    fun updateAppSettings_persistsInRoomAndMirrorsToDirectBootStore() = runTest {
        repository.updateAppSettings {
            it.copy(
                themeMode = ThemeMode.DARK,
                alarmVolumeFloorEnabled = false,
                alarmVolumeFloorPercent = 85,
                autoSilenceMinutes = 10,
            )
        }

        val observed = repository.observeAppSettings().first()
        assertEquals(ThemeMode.DARK, observed.themeMode)
        assertFalse(observed.alarmVolumeFloorEnabled)
        assertEquals(85, observed.alarmVolumeFloorPercent)
        assertEquals(10, observed.autoSilenceMinutes)

        val mirrored = directBootStore.getRingingSettings()
        assertFalse(mirrored.alarmVolumeFloorEnabled)
        assertEquals(85, mirrored.alarmVolumeFloorPercent)
        assertEquals(10, mirrored.autoSilenceMinutes)
    }

    @Test
    fun directBootAlarmStore_roundTripsSnapshotsAndDetectsStaleIds() {
        val p1 = AlarmTriggerPayload(
            alarmId = 101L,
            groupId = 1L,
            groupName = "Morning",
            groupColor = GroupColor.AMBER,
            groupIcon = GroupIcon.ALARM,
            alarmLabel = "Coffee",
            scheduledHour = 7,
            scheduledMinute = 23,
            triggerEpochMillis = 2_000_000L,
            soundUri = "content://media/alarm/42",
            remainingInGroupTodayCount = 3,
        )
        val p2 = AlarmTriggerPayload(
            alarmId = 102L,
            groupId = 1L,
            groupName = "Morning",
            scheduledHour = 7,
            scheduledMinute = 25,
            triggerEpochMillis = 2_120_000L,
            soundUri = null,
            remainingInGroupTodayCount = 2,
        )

        directBootStore.saveSnapshot(p1)
        directBootStore.saveSnapshot(p2)
        val restored = directBootStore.getAllSnapshots()
        assertEquals(listOf(p1, p2), restored)

        // Replace with only p2 -> returns 101L as stale ID to cancel!
        val stale = directBootStore.replaceAllSnapshots(listOf(p2))
        assertEquals(setOf(101L), stale)
        assertEquals(listOf(p2), directBootStore.getAllSnapshots())
    }

    @Test
    fun skipRemainingInGroupToday_disablesOneShotAlarmsInsteadOfPushingToTomorrow() = runTest {
        val groupId = repository.createGroup(
            group = AlarmGroup(name = "Mixed", isEnabled = true, defaultSchedule = RepeatSchedule.WEEKDAYS),
            initialAlarms = listOf(
                AlarmItem(groupId = 0, hour = 7, minute = 28, isEnabled = true, scheduleOverride = RepeatSchedule.ONCE),
                AlarmItem(groupId = 0, hour = 7, minute = 30, isEnabled = true, scheduleOverride = null),
            ),
        )
        val initial = repository.getGroupWithAlarms(groupId)!!
        val oneShotId = initial.alarms[0].id
        val repeatingId = initial.alarms[1].id

        val skipped = repository.skipRemainingInGroupToday(groupId)
        assertEquals(2, skipped)

        // One-shot alarm must be disabled & cancelled, NEVER pushed to tomorrow
        val oneShotAfter = repository.getAlarmWithGroup(oneShotId)!!
        assertFalse(oneShotAfter.alarm.isEnabled)
        assertNull(oneShotAfter.nextTriggerEpochMillis)
        assertTrue(oneShotId in fakeScheduler.cancelledAlarmIds)

        // Repeating alarm remains enabled and scheduled for tomorrow (Thursday) 07:30
        val repeatingAfter = repository.getAlarmWithGroup(repeatingId)!!
        assertTrue(repeatingAfter.alarm.isEnabled)
        val expectedTomorrow730 = ZonedDateTime.of(2026, 6, 11, 7, 30, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals(expectedTomorrow730, repeatingAfter.nextTriggerEpochMillis)
    }

    @Test
    fun skipNextAlarm_onOneShotAlarm_disablesAndCancelsWithoutReschedulingTomorrow() = runTest {
        val groupId = repository.createGroup(
            group = AlarmGroup(name = "One-off", isEnabled = true, defaultSchedule = RepeatSchedule.ONCE),
            initialAlarms = listOf(AlarmItem(groupId = 0, hour = 7, minute = 45, isEnabled = true)),
        )
        val alarmId = repository.getGroupWithAlarms(groupId)!!.alarms.single().id

        repository.skipNextAlarm(alarmId)

        val after = repository.getAlarmWithGroup(alarmId)!!
        assertFalse(after.alarm.isEnabled)
        assertNull(after.nextTriggerEpochMillis)
        assertTrue(alarmId in fakeScheduler.cancelledAlarmIds)
    }

    @Test
    fun upsertAlarm_movingBetweenGroups_reschedulesOldAndNewGroup() = runTest {
        val groupA = repository.createGroup(
            group = AlarmGroup(name = "Group A"),
            initialAlarms = listOf(AlarmItem(groupId = 0, hour = 7, minute = 30)),
        )
        val groupB = repository.createGroup(group = AlarmGroup(name = "Group B"))
        val alarm = repository.getGroupWithAlarms(groupA)!!.alarms.single()
        fakeScheduler.rescheduledGroupIds.clear()

        repository.upsertAlarm(alarm.copy(groupId = groupB))

        assertTrue(groupA in fakeScheduler.rescheduledGroupIds)
        assertTrue(groupB in fakeScheduler.rescheduledGroupIds)
    }

    @Test
    fun recordAlarmDismissed_guardsAgainstSubSecondEarlyRtcDelivery() = runTest {
        val groupId = repository.createGroup(
            group = AlarmGroup(name = "Daily", isEnabled = true, defaultSchedule = RepeatSchedule.DAILY),
            initialAlarms = listOf(AlarmItem(groupId = 0, hour = 7, minute = 30, isEnabled = true)),
        )
        val alarmId = repository.getGroupWithAlarms(groupId)!!.alarms.single().id

        // Simulate RTC firing 20ms early: 07:29:59.980 UTC
        val target730 = ZonedDateTime.of(2026, 6, 10, 7, 30, 0, 0, utc).toInstant().toEpochMilli()
        fakeTime.nowMillis = target730 - 20L

        repository.recordAlarmDismissed(alarmId)

        val after = repository.getAlarmWithGroup(alarmId)!!
        assertTrue(after.alarm.isEnabled)
        // Must schedule for TOMORROW 07:30, NOT 20ms from now!
        val expectedTomorrow730 = ZonedDateTime.of(2026, 6, 11, 7, 30, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals(expectedTomorrow730, after.nextTriggerEpochMillis)
    }

    @Test
    fun shiftGroupAlarms_shiftsAllAlarmsWithMidnightWraparound() = runTest {
        val groupId = repository.createGroup(
            group = AlarmGroup(name = "Cluster"),
            initialAlarms = listOf(
                AlarmItem(groupId = 0, hour = 7, minute = 23),
                AlarmItem(groupId = 0, hour = 23, minute = 45),
            ),
        )

        repository.shiftGroupAlarms(groupId, deltaMinutes = 30)
        val shiftedForward = repository.getGroupWithAlarms(groupId)!!.alarms.map { it.localTime }
        assertEquals(listOf(LocalTime.of(0, 15), LocalTime.of(7, 53)), shiftedForward)

        repository.shiftGroupAlarms(groupId, deltaMinutes = -30)
        val shiftedBack = repository.getGroupWithAlarms(groupId)!!.alarms.map { it.localTime }
        assertEquals(listOf(LocalTime.of(7, 23), LocalTime.of(23, 45)), shiftedBack)
    }

    @Test
    fun pauseGroupUntil_skipsUntilReturnDate_andReEnablingGroupClearsPause() = runTest {
        val groupId = repository.createGroup(
            group = AlarmGroup(name = "Work", isEnabled = true, defaultSchedule = RepeatSchedule.DAILY),
            initialAlarms = listOf(AlarmItem(groupId = 0, hour = 7, minute = 30)),
        )
        // Pause until Monday 2026-06-15 00:00 UTC
        val resumeDate = ZonedDateTime.of(2026, 6, 15, 0, 0, 0, 0, utc).toInstant().toEpochMilli()
        repository.pauseGroupUntil(groupId, resumeDate)

        val paused = repository.getGroupWithAlarms(groupId)!!
        assertTrue(paused.group.isSkippedAt(fakeTime.nowEpochMillis()))
        val expectedMonday730 = ZonedDateTime.of(2026, 6, 15, 7, 30, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals(expectedMonday730, paused.nextTriggerEpochMillis)

        // Explicitly toggling group ON clears active pause/skip immediately
        repository.setGroupEnabled(groupId, enabled = true)
        val armed = repository.getGroupWithAlarms(groupId)!!
        assertNull(armed.group.skippedUntilEpochMillis)
        val expectedToday730 = ZonedDateTime.of(2026, 6, 10, 7, 30, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals(expectedToday730, armed.nextTriggerEpochMillis)
    }

    @Test
    fun recordAlarmDismissed_withDeleteAfterRing_deletesOneShotRow() = runTest {
        val groupId = repository.createGroup(group = AlarmGroup(name = "Quick"))
        val backupId = repository.addQuickBackupAlarm(groupId, offsetMinutes = 5)
        assertNotNull(repository.getAlarmWithGroup(backupId))
        assertTrue(repository.getAlarmWithGroup(backupId)!!.alarm.deleteAfterRing)

        repository.recordAlarmDismissed(backupId)

        assertNull(repository.getAlarmWithGroup(backupId))
        assertTrue(backupId in fakeScheduler.cancelledAlarmIds)
    }

    @Test
    fun dismissUpcomingAlarmEarly_andUpdateLastUpdateCheck_workCleanly() = runTest {
        val groupId = repository.createGroup(
            group = AlarmGroup(name = "Daily", isEnabled = true, defaultSchedule = RepeatSchedule.DAILY),
            initialAlarms = listOf(AlarmItem(groupId = 0, hour = 7, minute = 45)),
        )
        val alarmId = repository.getGroupWithAlarms(groupId)!!.alarms.single().id

        repository.dismissUpcomingAlarmEarly(alarmId)
        val afterEarlyDismiss = repository.getAlarmWithGroup(alarmId)!!
        val expectedTomorrow745 = ZonedDateTime.of(2026, 6, 11, 7, 45, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals(expectedTomorrow745, afterEarlyDismiss.nextTriggerEpochMillis)

        repository.updateLastUpdateCheck(epochMillis = 123_456_789L, dismissedVersion = "1.2.0")
        val settings = repository.observeAppSettings().first()
        assertEquals(123_456_789L, settings.lastUpdateCheckEpochMillis)
        assertEquals("1.2.0", settings.dismissedUpdateVersion)
    }

    @Test
    fun reorderGroups_updatesSortOrderTransactionallyAndNotifiesWidgets() = runTest {
        val g1 = repository.createGroup(AlarmGroup(name = "First"))
        val g2 = repository.createGroup(AlarmGroup(name = "Second"))
        val g3 = repository.createGroup(AlarmGroup(name = "Third"))
        val notificationsBefore = fakeWidgetUpdater.count

        repository.reorderGroups(listOf(g3, g1, g2))

        val orderedNames = repository.getAllGroupsWithAlarms().map { it.group.name }
        assertEquals(listOf("Third", "First", "Second"), orderedNames)
        assertTrue(fakeWidgetUpdater.count > notificationsBefore)
    }

    @Test
    fun moveAlarmToGroup_movesAlarmReschedulesBothGroupsAndNotifiesWidgets() = runTest {
        val g1 = repository.createGroup(
            group = AlarmGroup(name = "Work"),
            initialAlarms = listOf(AlarmItem(groupId = 0L, hour = 7, minute = 0)),
        )
        val g2 = repository.createGroup(group = AlarmGroup(name = "Weekend"))
        val alarmId = repository.getGroupWithAlarms(g1)!!.alarms.single().id
        fakeScheduler.rescheduledGroupIds.clear()
        val notificationsBefore = fakeWidgetUpdater.count

        repository.moveAlarmToGroup(alarmId, g2)

        assertTrue(repository.getGroupWithAlarms(g1)!!.alarms.isEmpty())
        assertEquals(listOf(alarmId), repository.getGroupWithAlarms(g2)!!.alarms.map { it.id })
        assertTrue(g1 in fakeScheduler.rescheduledGroupIds)
        assertTrue(g2 in fakeScheduler.rescheduledGroupIds)
        assertTrue(fakeWidgetUpdater.count > notificationsBefore)
    }

    @Test
    fun addStandaloneAlarm_lazilyCreatesSingleStandaloneGroupAndReusesIt() = runTest {
        repository.seedDefaultDataIfEmpty()
        assertTrue(repository.getAllGroupsWithAlarms().isEmpty())

        val id1 = repository.addStandaloneAlarm(AlarmItem(groupId = 0L, hour = 9, minute = 15, label = "Laundry"))
        val id2 = repository.addStandaloneAlarm(AlarmItem(groupId = 0L, hour = 14, minute = 30, label = "Call"))

        val allGroups = repository.getAllGroupsWithAlarms()
        assertEquals(1, allGroups.size)
        val standalone = allGroups.single()
        assertTrue(standalone.group.isStandalone)
        assertEquals(RepeatSchedule.ONCE, standalone.group.defaultSchedule)
        assertEquals(listOf(id1, id2), standalone.alarms.map { it.id })
    }

    @Test
    fun updateAppSettings_holidayCountryChangeReschedulesAllAndSkipsPublicHolidays() = runTest {
        // Wednesday 2026-11-25 08:00 UTC (day before US Thanksgiving Thu Nov 26)
        fakeTime.nowMillis = ZonedDateTime.of(2026, 11, 25, 8, 0, 0, 0, utc).toInstant().toEpochMilli()
        val groupId = repository.createGroup(
            group = AlarmGroup(
                name = "Work",
                isEnabled = true,
                defaultSchedule = RepeatSchedule.WEEKDAYS,
                skipPublicHolidays = true,
            ),
            initialAlarms = listOf(AlarmItem(groupId = 0L, hour = 7, minute = 0)),
        )
        // Before setting holidayCountryCode -> Thu Nov 26 07:00
        assertEquals(
            ZonedDateTime.of(2026, 11, 26, 7, 0, 0, 0, utc).toInstant().toEpochMilli(),
            repository.getGroupWithAlarms(groupId)!!.nextTriggerEpochMillis,
        )

        repository.updateAppSettings { it.copy(holidayCountryCode = "US", autoUpdateCheckEnabled = false) }

        assertEquals(1, fakeScheduler.rescheduleAllCount)
        assertEquals(listOf(false), autoUpdateCallbacks)
        // After setting US -> skips Thanksgiving Thu Nov 26 -> Fri Nov 27 07:00!
        assertEquals(
            ZonedDateTime.of(2026, 11, 27, 7, 0, 0, 0, utc).toInstant().toEpochMilli(),
            repository.getGroupWithAlarms(groupId)!!.nextTriggerEpochMillis,
        )
    }

    private class CountingWidgetUpdater : WidgetAndTileUpdater {
        var count: Int = 0
        override fun notifyStateChanged() {
            count++
        }
    }

    private class MutableTimeProvider(
        var nowMillis: Long,
        var zone: ZoneId,
    ) : TimeProvider {
        override fun nowEpochMillis(): Long = nowMillis
        override fun zoneId(): ZoneId = zone
    }

    private class RecordingAlarmScheduler : AlarmScheduler {
        val rescheduledGroupIds = mutableListOf<Long>()
        val cancelledAlarmIds = mutableListOf<Long>()
        var rescheduleAllCount: Int = 0

        override suspend fun rescheduleAll() {
            rescheduleAllCount++
        }
        override suspend fun rescheduleGroup(groupId: Long) {
            rescheduledGroupIds.add(groupId)
        }

        override suspend fun scheduleAlarm(alarmWithGroup: AlarmWithGroup): Long? =
            alarmWithGroup.nextTriggerEpochMillis

        override fun cancelAlarm(alarmId: Long) {
            cancelledAlarmIds.add(alarmId)
        }

        override fun computeNextTriggerEpochMillis(
            alarm: AlarmItem,
            group: AlarmGroup,
            nowEpochMillis: Long,
            zoneId: ZoneId,
        ): Long? = AlarmTimeCalculator.computeNextTriggerEpochMillis(alarm, group, nowEpochMillis, zoneId)

        override fun getRemainingTodayAlarms(
            groupWithAlarms: GroupWithAlarms,
            nowEpochMillis: Long,
            zoneId: ZoneId,
        ): List<AlarmItem> = AlarmTimeCalculator.getRemainingTodayAlarms(groupWithAlarms, nowEpochMillis, zoneId)
    }
}
