package com.sevenstudio.klok.engine

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.util.Log
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.sevenstudio.klok.AlarmRingingActivity
import com.sevenstudio.klok.AppContainer
import com.sevenstudio.klok.contract.AlarmRepository
import com.sevenstudio.klok.contract.AlarmRingingController
import com.sevenstudio.klok.contract.AlarmScheduler
import com.sevenstudio.klok.contract.AlarmSoundPreviewer
import com.sevenstudio.klok.contract.ReliabilityChecker
import com.sevenstudio.klok.contract.TimeProvider
import com.sevenstudio.klok.contract.UpdateManager
import com.sevenstudio.klok.contract.VibrationPreviewer
import com.sevenstudio.klok.contract.WeatherRepository
import com.sevenstudio.klok.contract.WidgetAndTileUpdater
import com.sevenstudio.klok.data.AlarmRepositoryImpl
import com.sevenstudio.klok.data.CadenceDatabase
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.ReleaseInfo
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.UpdateCheckResult
import com.sevenstudio.klok.model.VibrationPattern
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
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
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class Phase5EngineFeaturesTest {

    private lateinit var context: Context
    private lateinit var database: CadenceDatabase
    private lateinit var directBootStore: DirectBootAlarmStore
    private lateinit var timeProvider: FixedTimeProvider
    private lateinit var scheduler: AlarmSchedulerImpl
    private lateinit var repository: AlarmRepositoryImpl

    private val utc: ZoneId = ZoneId.of("UTC")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val workConfig = Configuration.Builder()
            .setMinimumLoggingLevel(Log.DEBUG)
            .setExecutor(SynchronousExecutor())
            .setTaskExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, workConfig)
        database = Room.inMemoryDatabaseBuilder(context, CadenceDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        directBootStore = DirectBootAlarmStore(context)
        timeProvider = FixedTimeProvider(
            nowMillis = ZonedDateTime.of(2026, 6, 10, 7, 0, 0, 0, utc).toInstant().toEpochMilli(),
            zone = utc,
        )
        scheduler = AlarmSchedulerImpl(
            context = context,
            groupDao = database.alarmGroupDao(),
            timeProvider = timeProvider,
            directBootStore = directBootStore,
        )
        repository = AlarmRepositoryImpl(
            database = database,
            scheduler = scheduler,
            timeProvider = timeProvider,
            directBootStore = directBootStore,
        )
    }

    @After
    fun tearDown() {
        AlarmRingingService.isRingingActive = false
        UpdateCheckWorker.testContainerProvider = null
        UpdateCheckWorker.currentVersionProvider = { "1.0.0" }
        AlarmIntegrityWorker.testContainerProvider = null
        database.close()
        AlarmWakeLock.release()
    }

    @Test
    fun vibrationPatterns_provideDistinctTactileWaveformsForAllFourPatterns() {
        val gentle = AlarmVibrator.waveformFor(VibrationPattern.GENTLE)
        val standard = AlarmVibrator.waveformFor(VibrationPattern.STANDARD)
        val heartbeat = AlarmVibrator.waveformFor(VibrationPattern.HEARTBEAT)
        val strong = AlarmVibrator.waveformFor(VibrationPattern.STRONG)

        assertArrayEquals(longArrayOf(0L, 220L, 680L, 220L, 900L), gentle.timings)
        assertArrayEquals(intArrayOf(0, 90, 0, 110, 0), gentle.amplitudes)

        assertArrayEquals(longArrayOf(0L, 500L, 500L), standard.timings)
        assertArrayEquals(intArrayOf(0, 200, 0), standard.amplitudes)

        assertArrayEquals(longArrayOf(0L, 140L, 110L, 200L, 750L), heartbeat.timings)
        assertArrayEquals(intArrayOf(0, 160, 0, 230, 0), heartbeat.amplitudes)

        assertArrayEquals(longArrayOf(0L, 350L, 180L, 350L, 180L, 500L, 300L), strong.timings)
        assertArrayEquals(intArrayOf(0, 255, 0, 255, 0, 255, 0), strong.amplitudes)

        val uniqueWaveforms = VibrationPattern.entries.map { AlarmVibrator.waveformFor(it) }.toSet()
        assertEquals(4, uniqueWaveforms.size)
        for (spec in uniqueWaveforms) {
            assertEquals(spec.timings.size, spec.amplitudes.size)
            assertTrue(spec.amplitudes.all { it in 0..255 })
        }
    }

    @Test
    @Suppress("DEPRECATION")
    fun sunriseScheduling_registersIsolatedSunriseAlarmAndCancelsCleanly() = runTest {
        val groupId = repository.createGroup(
            group = AlarmGroup(
                name = "Gentle Dawn",
                isEnabled = true,
                defaultSchedule = RepeatSchedule.DAILY,
                sunriseMinutes = 5,
                vibrationPattern = VibrationPattern.HEARTBEAT,
            ),
            initialAlarms = listOf(AlarmItem(groupId = 0L, hour = 7, minute = 30, isEnabled = true)),
        )
        val alarmId = repository.getGroupWithAlarms(groupId)!!.alarms.single().id
        val alarmManager = context.getSystemService(AlarmManager::class.java)!!
        val scheduledAlarms = shadowOf(alarmManager).scheduledAlarms

        val expectedAlarmAt = ZonedDateTime.of(2026, 6, 10, 7, 30, 0, 0, utc).toInstant().toEpochMilli()
        val expectedSunriseAt = expectedAlarmAt - 5 * 60_000L

        val sunriseEntry = scheduledAlarms.firstOrNull { entry ->
            val savedIntent = shadowOf(entry.operation).savedIntent
            savedIntent.action == SunriseAlarmReceiver.ACTION_SUNRISE_TRIGGER
        }
        assertNotNull("Expected sunrise trigger to be scheduled", sunriseEntry)
        assertEquals(expectedSunriseAt, sunriseEntry!!.triggerAtTime)

        val sunriseIntent = shadowOf(sunriseEntry.operation).savedIntent
        assertEquals("klok://sunrise/$alarmId", sunriseIntent.dataString)
        val sunrisePayload = AlarmTriggerPayload.fromIntent(sunriseIntent)!!
        assertEquals(5, sunrisePayload.sunriseMinutes)
        assertEquals(VibrationPattern.HEARTBEAT, sunrisePayload.vibrationPattern)

        // Disabling the alarm cancels its sunrise trigger as well.
        repository.setAlarmEnabled(alarmId, enabled = false)
        val remainingSunrise = shadowOf(alarmManager).scheduledAlarms.filter { entry ->
            shadowOf(entry.operation).savedIntent.action == SunriseAlarmReceiver.ACTION_SUNRISE_TRIGGER
        }
        assertTrue(remainingSunrise.isEmpty())
    }

    @Test
    fun sunriseAlarmReceiver_launchesRingingActivityInSunriseModeAndPostsFullScreenNotification() {
        val receiver = SunriseAlarmReceiver()
        val appShadow = shadowOf(ApplicationProvider.getApplicationContext<Application>())
        val nm = context.getSystemService(NotificationManager::class.java)!!

        // Invalid action is ignored.
        receiver.onReceive(context, Intent("com.example.SPOOFED_SUNRISE"))
        assertNull(appShadow.nextStartedActivity)

        val payload = AlarmTriggerPayload(
            alarmId = 55L,
            groupId = 4L,
            groupName = "Morning",
            scheduledHour = 7,
            scheduledMinute = 30,
            triggerEpochMillis = timeProvider.nowEpochMillis() + 3 * 60_000L,
            sunriseMinutes = 3,
        )
        val intent = Intent(context, SunriseAlarmReceiver::class.java).apply {
            action = SunriseAlarmReceiver.ACTION_SUNRISE_TRIGGER
            payload.writeToIntent(this)
        }
        receiver.onReceive(context, intent)

        val launchedActivity = appShadow.nextStartedActivity
        assertNotNull(launchedActivity)
        assertEquals(AlarmRingingActivity::class.java.name, launchedActivity.component?.className)
        assertTrue(launchedActivity.getBooleanExtra(AlarmRingingActivity.EXTRA_SUNRISE_MODE, false))
        assertEquals(180, launchedActivity.getIntExtra(AlarmRingingActivity.EXTRA_SUNRISE_DURATION_SECONDS, 0))
        assertEquals(payload, AlarmTriggerPayload.fromIntent(launchedActivity))

        val postedNotification = shadowOf(nm).getNotification(AlarmNotificationHelper.SUNRISE_NOTIFICATION_ID)
        assertNotNull(postedNotification)
        assertEquals(AlarmNotificationHelper.CHANNEL_ID, postedNotification.channelId)
        assertNotNull(postedNotification.fullScreenIntent)
    }

    @Test
    fun sunriseAlarmReceiver_ignoresTriggerWhileAnAlarmIsActivelyRinging() {
        val receiver = SunriseAlarmReceiver()
        val appShadow = shadowOf(ApplicationProvider.getApplicationContext<Application>())
        val nm = context.getSystemService(NotificationManager::class.java)!!
        AlarmNotificationHelper.cancelSunriseNotification(context)
        AlarmRingingService.isRingingActive = true

        val payload = AlarmTriggerPayload(
            alarmId = 56L,
            groupId = 4L,
            groupName = "Morning",
            scheduledHour = 7,
            scheduledMinute = 35,
            triggerEpochMillis = timeProvider.nowEpochMillis() + 3 * 60_000L,
            sunriseMinutes = 3,
        )
        val intent = Intent(context, SunriseAlarmReceiver::class.java).apply {
            action = SunriseAlarmReceiver.ACTION_SUNRISE_TRIGGER
            payload.writeToIntent(this)
        }
        receiver.onReceive(context, intent)

        assertNull(appShadow.nextStartedActivity)
        assertNull(shadowOf(nm).getNotification(AlarmNotificationHelper.SUNRISE_NOTIFICATION_ID))
    }

    @Test
    fun updateCheckWorker_postsNotificationWhenUpdateAvailableAndRespectsDismissedAndDisabled() = runTest {
        val release = ReleaseInfo(
            versionName = "1.2.0",
            notes = "Sunrise + widgets",
            apkUrl = "https://github.com/7sStudio/klok/releases/download/v1.2.0/Klok-v1.2.0.apk",
            apkSizeBytes = 10_000_000L,
        )
        val fakeUpdater = StubUpdateManager(UpdateCheckResult.UpdateAvailable(release))
        UpdateCheckWorker.testContainerProvider = {
            StubAppContainer(
                timeProvider = timeProvider,
                repository = repository,
                scheduler = scheduler,
                updateManager = fakeUpdater,
            )
        }
        UpdateCheckWorker.currentVersionProvider = { "1.0.0" }

        val nm = context.getSystemService(NotificationManager::class.java)!!
        val worker = TestListenableWorkerBuilder<UpdateCheckWorker>(context).build()
        val result = worker.doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(1, fakeUpdater.checkCalls)
        assertEquals(timeProvider.nowEpochMillis(), repository.observeAppSettings().first().lastUpdateCheckEpochMillis)
        assertNotNull(shadowOf(nm).getNotification(AlarmNotificationHelper.UPDATE_NOTIFICATION_ID))

        // Dismissing that version suppresses notification on next run.
        AlarmNotificationHelper.cancelUpdateNotification(context)
        repository.updateLastUpdateCheck(timeProvider.nowEpochMillis(), dismissedVersion = "1.2.0")
        val secondResult = TestListenableWorkerBuilder<UpdateCheckWorker>(context).build().doWork()
        assertEquals(ListenableWorker.Result.success(), secondResult)
        assertNull(shadowOf(nm).getNotification(AlarmNotificationHelper.UPDATE_NOTIFICATION_ID))

        // Disabling autoUpdateCheckEnabled skips update check altogether.
        repository.updateAppSettings { it.copy(autoUpdateCheckEnabled = false) }
        val callsBeforeDisabled = fakeUpdater.checkCalls
        val thirdResult = TestListenableWorkerBuilder<UpdateCheckWorker>(context).build().doWork()
        assertEquals(ListenableWorker.Result.success(), thirdResult)
        assertEquals(callsBeforeDisabled, fakeUpdater.checkCalls)

        // Transient error triggers WorkManager retry on first attempt.
        repository.updateAppSettings { it.copy(autoUpdateCheckEnabled = true) }
        fakeUpdater.nextResult = UpdateCheckResult.Error("Network timeout")
        val retryResult = TestListenableWorkerBuilder<UpdateCheckWorker>(context).build().doWork()
        assertEquals(ListenableWorker.Result.retry(), retryResult)
    }

    @Test
    fun updateCheckWorker_syncScheduleEnqueuesUnmeteredPeriodicWorkAndCancelsWhenDisabled() {
        val workManager = WorkManager.getInstance(context)

        UpdateCheckWorker.syncSchedule(context, enabled = true)?.result?.get()
        val enqueued = workManager.getWorkInfosForUniqueWork(UpdateCheckWorker.UNIQUE_WORK_NAME).get()
        assertEquals(1, enqueued.size)
        assertEquals(WorkInfo.State.ENQUEUED, enqueued.single().state)
        assertEquals(NetworkType.UNMETERED, enqueued.single().constraints.requiredNetworkType)

        UpdateCheckWorker.syncSchedule(context, enabled = false)?.result?.get()
        val afterCancel = workManager.getWorkInfosForUniqueWork(UpdateCheckWorker.UNIQUE_WORK_NAME).get()
        assertTrue(afterCancel.isEmpty() || afterCancel.all { it.state == WorkInfo.State.CANCELLED })
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun soundPreviewer_handlesSilentNoOpManualStopAndAutoStopWithVolumeRestore() = runTest {
        val audioManager = context.getSystemService(AudioManager::class.java)!!
        val originalVolume = 1.coerceAtMost(audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM))
        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, originalVolume, 0)

        val testDispatcher = StandardTestDispatcher(testScheduler)
        val previewScope = CoroutineScope(SupervisorJob() + testDispatcher)
        try {
            val previewer = DefaultAlarmSoundPreviewer(
                context = context,
                scope = previewScope,
                previewDurationMs = 3_000L,
            )

            // Silent URI is a strict no-op.
            previewer.startPreview(soundUri = "silent", progressiveEnabled = true, startPercent = 20, maxPercent = 90)
            assertFalse(previewer.isPreviewing.value)
            assertEquals(originalVolume, audioManager.getStreamVolume(AudioManager.STREAM_ALARM))

            // Non-silent preview starts immediately and stops cleanly on manual stopPreview().
            previewer.startPreview(soundUri = null, progressiveEnabled = true, startPercent = 20, maxPercent = 90)
            assertTrue(previewer.isPreviewing.value)
            previewer.stopPreview()
            assertFalse(previewer.isPreviewing.value)
            assertEquals(originalVolume, audioManager.getStreamVolume(AudioManager.STREAM_ALARM))

            // Non-silent preview auto-stops after 3 seconds and restores STREAM_ALARM.
            previewer.startPreview(soundUri = null, progressiveEnabled = false, startPercent = 30, maxPercent = 85)
            assertTrue(previewer.isPreviewing.value)
            advanceTimeBy(3_100L)
            runCurrent()
            assertFalse(previewer.isPreviewing.value)
            assertEquals(originalVolume, audioManager.getStreamVolume(AudioManager.STREAM_ALARM))
        } finally {
            previewScope.cancel()
        }
    }

    @Test
    @Suppress("DEPRECATION")
    fun wakeUpCheck_schedulesPromptAndReRingConfirmCancelsAndMissedReRingsAtFullVolume() {
        val alarmManager = context.getSystemService(AlarmManager::class.java)!!
        val nm = context.getSystemService(NotificationManager::class.java)!!
        val appShadow = shadowOf(ApplicationProvider.getApplicationContext<Application>())
        val receiver = WakeUpCheckReceiver()
        val now = timeProvider.nowEpochMillis()

        val payload = AlarmTriggerPayload(
            alarmId = 88L,
            groupId = 9L,
            groupName = "Workday",
            scheduledHour = 7,
            scheduledMinute = 0,
            triggerEpochMillis = now,
            wakeUpCheckMinutes = 5,
            progressiveVolumeEnabled = true,
            progressiveStartPercent = 20,
            progressiveMaxPercent = 80,
        )

        AlarmSchedulerImpl.scheduleWakeUpCheck(
            context = context,
            alarmManager = alarmManager,
            payload = payload,
            nowEpochMillis = now,
        )

        val scheduled = shadowOf(alarmManager).scheduledAlarms
        val promptEntry = scheduled.firstOrNull {
            shadowOf(it.operation).savedIntent.action == WakeUpCheckReceiver.ACTION_WAKE_UP_CHECK_PROMPT
        }
        val reRingEntry = scheduled.firstOrNull {
            shadowOf(it.operation).savedIntent.action == WakeUpCheckReceiver.ACTION_WAKE_UP_CHECK_RE_RING
        }
        assertNotNull(promptEntry)
        assertNotNull(reRingEntry)
        assertEquals(now + 5 * 60_000L, promptEntry!!.triggerAtTime)
        assertEquals(now + 6 * 60_000L, reRingEntry!!.triggerAtTime)

        // Prompt fires -> posts "Still awake?" notification on klok_wakeup_check_v1
        receiver.onReceive(context, shadowOf(promptEntry.operation).savedIntent)
        val posted = shadowOf(nm).getNotification(AlarmNotificationHelper.wakeUpCheckNotificationId(88L))
        assertNotNull(posted)
        assertEquals(AlarmNotificationHelper.WAKE_UP_CHECK_CHANNEL_ID, posted.channelId)
        assertEquals(1, posted.actions.size)

        // Confirm action cancels notification AND safety re-ring trigger!
        val confirmIntent = Intent(context, WakeUpCheckReceiver::class.java).apply {
            action = WakeUpCheckReceiver.ACTION_WAKE_UP_CHECK_CONFIRM
            putExtra(AlarmTriggerPayload.EXTRA_ALARM_ID, 88L)
        }
        receiver.onReceive(context, confirmIntent)
        assertNull(shadowOf(nm).getNotification(AlarmNotificationHelper.wakeUpCheckNotificationId(88L)))
        val remainingReRing = shadowOf(alarmManager).scheduledAlarms.filter {
            shadowOf(it.operation).savedIntent.action == WakeUpCheckReceiver.ACTION_WAKE_UP_CHECK_RE_RING
        }
        assertTrue(remainingReRing.isEmpty())

        // If unconfirmed and re-ring fires -> starts AlarmRingingService at full volume with isWakeUpCheckReRing=true
        receiver.onReceive(context, shadowOf(reRingEntry.operation).savedIntent)
        val startedService = appShadow.nextStartedService
        assertNotNull(startedService)
        assertEquals(AlarmRingingService.ACTION_START_RINGING, startedService.action)
        val reRingPayload = AlarmTriggerPayload.fromIntent(startedService)!!
        assertTrue(reRingPayload.isWakeUpCheckReRing)
        assertFalse(reRingPayload.progressiveVolumeEnabled)
        assertEquals(0, reRingPayload.crescendoSeconds)
        assertTrue(reRingPayload.progressiveMaxPercent >= 90)
    }

    @Test
    fun zeroVolumeGuard_raisesMutedAlarmStreamAndRestoresOriginalOnStop() {
        val audioManager = context.getSystemService(AudioManager::class.java)!!
        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, 0, 0)
        val volumeManager = AlarmVolumeManager(context)

        volumeManager.ensureMinimumAudibleVolume()
        assertTrue(audioManager.getStreamVolume(AudioManager.STREAM_ALARM) >= 1)

        volumeManager.restoreVolumeIfOverridden()
        assertEquals(0, audioManager.getStreamVolume(AudioManager.STREAM_ALARM))
    }

    @Test
    fun alarmIntegrityWorker_enqueuesPeriodicWorkAndRunsCleanly() = runTest {
        val workManager = WorkManager.getInstance(context)
        AlarmIntegrityWorker.syncSchedule(context)?.result?.get()
        val infos = workManager.getWorkInfosForUniqueWork(AlarmIntegrityWorker.UNIQUE_WORK_NAME).get()
        assertEquals(1, infos.size)
        assertTrue(infos.single().state in setOf(WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING))

        AlarmIntegrityWorker.testContainerProvider = {
            StubAppContainer(
                timeProvider = timeProvider,
                repository = repository,
                scheduler = scheduler,
                updateManager = StubUpdateManager(UpdateCheckResult.UpToDate),
            )
        }
        val result = TestListenableWorkerBuilder<AlarmIntegrityWorker>(context).build().doWork()
        assertEquals(ListenableWorker.Result.success(), result)
    }

    @Test
    fun ringingNotification_namesTheAlarmAndItsActions() {
        val payload = AlarmTriggerPayload(
            alarmId = 91L,
            groupId = 3L,
            groupName = "Morning",
            scheduledHour = 7,
            scheduledMinute = 15,
            triggerEpochMillis = timeProvider.nowEpochMillis(),
            snoozeMinutes = 9,
            remainingInGroupTodayCount = 3,
        )
        val notification = AlarmNotificationHelper.buildRingingNotification(
            context = context,
            payload = payload,
            remainingInGroupCount = 3,
            use24HourFormat = true,
        )
        val actionTitles = notification.actions.map { it.title.toString() }
        assertEquals(listOf("Dismiss", "Snooze", "Skip 3 more"), actionTitles)
        assertEquals("Morning", notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("07:15, 3 more to come", notification.extras.getString(Notification.EXTRA_TEXT))
    }

    @Test
    fun nextAlarmNotification_postsWhenArmedAndCancelsWhenDisabledOrEmpty() = runTest {
        val nm = context.getSystemService(NotificationManager::class.java)!!
        val groupId = repository.createGroup(
            group = AlarmGroup(name = "Morning", isEnabled = true, defaultSchedule = RepeatSchedule.DAILY),
            initialAlarms = listOf(
                AlarmItem(groupId = 0L, hour = 7, minute = 20, isEnabled = true),
                AlarmItem(groupId = 0L, hour = 7, minute = 35, isEnabled = true),
            ),
        )

        val posted = shadowOf(nm).getNotification(AlarmNotificationHelper.NEXT_ALARM_NOTIFICATION_ID)
        assertNotNull(posted)
        assertEquals(AlarmNotificationHelper.UPCOMING_CHANNEL_ID, posted.channelId)
        assertEquals(listOf("Skip", "Skip all 2"), posted.actions.map { it.title.toString() })
        assertEquals("Morning, 1 more after it", posted.extras.getString(Notification.EXTRA_TEXT))

        // Turning showNextAlarmNotification OFF cancels shade notification immediately.
        repository.updateAppSettings { it.copy(showNextAlarmNotification = false) }
        assertNull(shadowOf(nm).getNotification(AlarmNotificationHelper.NEXT_ALARM_NOTIFICATION_ID))

        // Turning it back ON restores it; disabling the group cancels it again.
        repository.updateAppSettings { it.copy(showNextAlarmNotification = true) }
        assertNotNull(shadowOf(nm).getNotification(AlarmNotificationHelper.NEXT_ALARM_NOTIFICATION_ID))

        repository.setGroupEnabled(groupId, enabled = false)
        assertNull(shadowOf(nm).getNotification(AlarmNotificationHelper.NEXT_ALARM_NOTIFICATION_ID))
    }

    @Test
    fun snoozedNotification_usesAndroid17LiveUpdatePromotedOngoingChronometerAndCancelsOnDismiss() {
        val nm = context.getSystemService(NotificationManager::class.java)!!
        val now = timeProvider.nowEpochMillis()
        val snoozeEnd = now + 9 * 60_000L
        val payload = AlarmTriggerPayload(
            alarmId = 92L,
            groupId = 5L,
            groupName = "Workday",
            scheduledHour = 7,
            scheduledMinute = 0,
            triggerEpochMillis = snoozeEnd,
            isSnooze = true,
            remainingInGroupTodayCount = 2,
        )

        AlarmNotificationHelper.showSnoozedNotification(
            context = context,
            payload = payload,
            snoozeEndMillis = snoozeEnd,
            snoozeMinutes = 9,
            use24HourFormat = true,
            zoneId = utc,
        )

        val posted = shadowOf(nm).getNotification(AlarmNotificationHelper.snoozedNotificationId(92L))
        assertNotNull(posted)
        assertTrue((posted.flags and Notification.FLAG_ONGOING_EVENT) != 0)
        assertEquals(snoozeEnd, posted.`when`)
        assertTrue(posted.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false))
        // A fixed text would hide the running countdown in the status bar.
        assertNull(posted.shortCriticalText)
        assertEquals(listOf("Dismiss", "Skip 2 more"), posted.actions.map { it.title.toString() })

        // Firing ACTION_DISMISS_SNOOZED cancels snoozed notification cleanly.
        val receiver = UpcomingAlarmReceiver()
        receiver.onReceive(
            context,
            Intent(context, UpcomingAlarmReceiver::class.java).apply {
                action = UpcomingAlarmReceiver.ACTION_DISMISS_SNOOZED
                putExtra(AlarmTriggerPayload.EXTRA_ALARM_ID, 92L)
            },
        )
        assertNull(shadowOf(nm).getNotification(AlarmNotificationHelper.snoozedNotificationId(92L)))
    }

    @Test
    fun upcomingNotification_takesThePlaceOfTheNextAlarmNotification() {
        val nm = context.getSystemService(NotificationManager::class.java)!!
        val payload = AlarmTriggerPayload(
            alarmId = 93L, groupId = 5L, groupName = "Workday", scheduledHour = 7, scheduledMinute = 0,
            triggerEpochMillis = System.currentTimeMillis() + 600_000L,
        )
        AlarmNotificationHelper.showNextAlarmNotification(context, payload, zoneId = utc)
        assertNotNull(shadowOf(nm).getNotification(AlarmNotificationHelper.NEXT_ALARM_NOTIFICATION_ID))

        AlarmNotificationHelper.showUpcomingNotification(context, payload)
        AlarmNotificationHelper.showNextAlarmNotification(context, payload, zoneId = utc)

        assertNull(shadowOf(nm).getNotification(AlarmNotificationHelper.NEXT_ALARM_NOTIFICATION_ID))
        assertNotNull(shadowOf(nm).getNotification(AlarmNotificationHelper.upcomingNotificationId(93L)))
    }

    @Test
    fun singleAlarms_neverShowTheNameOfTheirHiddenGroup() {
        val payload = AlarmTriggerPayload(
            alarmId = 94L, groupId = 5L, groupName = AlarmRepositoryImpl.STANDALONE_GROUP_NAME, alarmLabel = "Nap",
            scheduledHour = 7, scheduledMinute = 0, triggerEpochMillis = timeProvider.nowEpochMillis(), remainingInGroupTodayCount = 2,
        )
        val notification = AlarmNotificationHelper.buildNextAlarmNotification(context, payload, zoneId = utc)
        assertEquals("Nap", notification.extras.getString(Notification.EXTRA_TEXT))
        assertEquals(listOf("Skip"), notification.actions.map { it.title.toString() })
    }

    @Test
    fun defaultVibrationPreviewer_previewsAllPatternsAndCancelsWithoutCrash() {
        val previewer = DefaultVibrationPreviewer(context)
        for (pattern in VibrationPattern.entries) {
            previewer.preview(pattern)
        }
        previewer.cancel()
    }

    private class FixedTimeProvider(
        private val nowMillis: Long,
        private val zone: ZoneId,
    ) : TimeProvider {
        override fun nowEpochMillis(): Long = nowMillis
        override fun zoneId(): ZoneId = zone
    }

    private class StubUpdateManager(
        var nextResult: UpdateCheckResult,
    ) : UpdateManager {
        var checkCalls = 0
        override suspend fun checkForUpdate(repoSlug: String, currentVersionName: String): UpdateCheckResult {
            checkCalls++
            return nextResult
        }
        override suspend fun downloadUpdate(release: ReleaseInfo, onProgress: (Int?) -> Unit): File =
            throw UnsupportedOperationException()
        override fun canInstall(): Boolean = false
        override fun requestInstallPermissionIntent(): Intent = Intent()
        override fun installUpdateIntent(apkFile: File): Intent = Intent()
        override fun launchInstall(apkFile: File): Boolean = false
        override fun isCheckDue(lastCheckEpochMillis: Long, nowEpochMillis: Long): Boolean = true
    }

    private class StubAppContainer(
        override val timeProvider: TimeProvider,
        override val repository: AlarmRepository,
        override val scheduler: AlarmScheduler,
        override val updateManager: UpdateManager,
    ) : AppContainer {
        override val ringingController: AlarmRingingController
            get() = throw UnsupportedOperationException()
        override val reliabilityChecker: ReliabilityChecker
            get() = throw UnsupportedOperationException()
        override val soundPreviewer: AlarmSoundPreviewer
            get() = throw UnsupportedOperationException()
        override val widgetAndTileUpdater: WidgetAndTileUpdater = object : WidgetAndTileUpdater {
            override fun notifyStateChanged() = Unit
        }
        override val weatherRepository: WeatherRepository
            get() = throw UnsupportedOperationException()
        override val vibrationPreviewer: VibrationPreviewer
            get() = throw UnsupportedOperationException()
    }
}
