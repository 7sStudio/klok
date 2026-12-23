package com.sevenstudio.klok.engine

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sevenstudio.klok.MainActivity
import com.sevenstudio.klok.contract.TimeProvider
import com.sevenstudio.klok.data.AlarmRepositoryImpl
import com.sevenstudio.klok.data.CadenceDatabase
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.ReleaseInfo
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.ui.common.RingtoneUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class AlarmReliabilityEngineTest {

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
        database.close()
        AlarmWakeLock.release()
    }

    @Test
    fun scheduler_usesSetAlarmClock_andMirrorsToDirectBootStore() = runTest {
        val groupId = repository.createGroup(
            group = AlarmGroup(name = "Morning", isEnabled = true, defaultSchedule = RepeatSchedule.WEEKDAYS),
            initialAlarms = listOf(
                AlarmItem(groupId = 0, hour = 7, minute = 23, isEnabled = true),
                AlarmItem(groupId = 0, hour = 7, minute = 25, isEnabled = true),
            ),
        )
        val alarms = repository.getGroupWithAlarms(groupId)!!.alarms
        val alarmManager = context.getSystemService(AlarmManager::class.java)!!

        // Next alarm clock should be 07:23 UTC today
        val expected723 = ZonedDateTime.of(2026, 6, 10, 7, 23, 0, 0, utc).toInstant().toEpochMilli()
        val nextClock = alarmManager.nextAlarmClock
        assertNotNull(nextClock)
        assertEquals(expected723, nextClock!!.triggerTime)

        // Direct Boot store mirrors both alarms with accurate remainingInGroupTodayCount!
        val snapshots = directBootStore.getAllSnapshots()
        assertEquals(2, snapshots.size)
        assertEquals(1, snapshots.first { it.alarmId == alarms[0].id }.remainingInGroupTodayCount)
        assertEquals(0, snapshots.first { it.alarmId == alarms[1].id }.remainingInGroupTodayCount)

        // Turning group OFF cancels both alarms and clears Direct Boot mirror
        repository.setGroupEnabled(groupId, enabled = false)
        assertTrue(directBootStore.getAllSnapshots().isEmpty())
    }

    @Test
    fun directBootRestore_reschedulesOnlyFutureSnapshots() {
        val futureTrigger = timeProvider.nowEpochMillis() + 600_000L
        val pastTrigger = timeProvider.nowEpochMillis() - 600_000L

        directBootStore.replaceAllSnapshots(
            listOf(
                AlarmTriggerPayload(
                    alarmId = 501L,
                    groupId = 1L,
                    groupName = "Future",
                    scheduledHour = 7,
                    scheduledMinute = 10,
                    triggerEpochMillis = futureTrigger,
                ),
                AlarmTriggerPayload(
                    alarmId = 502L,
                    groupId = 1L,
                    groupName = "Past",
                    scheduledHour = 6,
                    scheduledMinute = 50,
                    triggerEpochMillis = pastTrigger,
                ),
            ),
        )

        val restoredCount = AlarmSchedulerImpl.rescheduleFromDirectBootStore(
            context = context,
            nowEpochMillis = timeProvider.nowEpochMillis(),
        )
        assertEquals(1, restoredCount)

        val alarmManager = context.getSystemService(AlarmManager::class.java)!!
        assertEquals(futureTrigger, alarmManager.nextAlarmClock?.triggerTime)
    }

    @Test
    fun alarmTriggerReceiver_validPayloadStartsForegroundService_invalidIgnored() {
        val receiver = AlarmTriggerReceiver()
        val appShadow = shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())

        // Disallowed action is ignored
        receiver.onReceive(context, Intent("com.example.SPOOFED_ACTION"))
        assertNull(appShadow.nextStartedService)

        // Valid trigger launches AlarmRingingService with intact payload
        val payload = AlarmTriggerPayload(
            alarmId = 42L,
            groupId = 7L,
            groupName = "Workday",
            scheduledHour = 7,
            scheduledMinute = 23,
            triggerEpochMillis = timeProvider.nowEpochMillis(),
            remainingInGroupTodayCount = 4,
        )
        val triggerIntent = Intent(context, AlarmTriggerReceiver::class.java).apply {
            action = AlarmTriggerReceiver.ACTION_ALARM_TRIGGER
            payload.writeToIntent(this)
        }
        receiver.onReceive(context, triggerIntent)

        val startedService = appShadow.nextStartedService
        assertNotNull(startedService)
        assertEquals(AlarmRingingService.ACTION_START_RINGING, startedService.action)
        val forwarded = AlarmTriggerPayload.fromIntent(startedService)
        assertEquals(payload, forwarded)
    }

    @Test
    fun bootCompletedReceiver_allowlistContainsAllRequiredSystemActions() {
        assertTrue(Intent.ACTION_BOOT_COMPLETED in BootCompletedReceiver.ALLOWED_ACTIONS)
        assertTrue(Intent.ACTION_LOCKED_BOOT_COMPLETED in BootCompletedReceiver.ALLOWED_ACTIONS)
        assertTrue(Intent.ACTION_MY_PACKAGE_REPLACED in BootCompletedReceiver.ALLOWED_ACTIONS)
        assertTrue(Intent.ACTION_TIME_CHANGED in BootCompletedReceiver.ALLOWED_ACTIONS)
        assertTrue(Intent.ACTION_TIMEZONE_CHANGED in BootCompletedReceiver.ALLOWED_ACTIONS)
        assertTrue(
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED in BootCompletedReceiver.ALLOWED_ACTIONS,
        )
        assertFalse("com.evil.FAKE_BOOT" in BootCompletedReceiver.ALLOWED_ACTIONS)
    }

    @Test
    fun alarmVolumeManager_boostsMutedStreamAndRestoresOriginalEvenAcrossOverlappingCalls() {
        val audioManager = context.getSystemService(AudioManager::class.java)!!
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        assertTrue(maxVol > 0)

        // Simulate user accidentally muting STREAM_ALARM to 0
        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, 0, 0)
        val volumeManager = AlarmVolumeManager(context)

        // First alarm rings -> boosts to 70% floor
        volumeManager.applyVolumeFloorIfNeeded(enabled = true, minVolumePercent = 70)
        val boosted = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        assertTrue("Expected boosted volume > 0, was $boosted", boosted > 0)

        // Overlapping second alarm rings -> must NOT clobber saved original volume (0)!
        volumeManager.applyVolumeFloorIfNeeded(enabled = true, minVolumePercent = 85)

        // On stop/dismiss -> restores true original volume (0)
        volumeManager.restoreVolumeIfOverridden()
        assertEquals(0, audioManager.getStreamVolume(AudioManager.STREAM_ALARM))
    }

    @Test
    fun reliabilityChecker_producesValidIntentsAndStatus() {
        val checker = ReliabilityCheckerImpl(context, repository, directBootStore)
        val status = checker.getCurrentStatus()
        assertTrue(status.alarmStreamMaxVolume >= 0)
        assertNotNull(checker.exactAlarmSettingsIntent().action)
        assertNotNull(checker.fullScreenIntentSettingsIntent().action)
        assertNotNull(checker.notificationSettingsIntent().action)
        assertNotNull(checker.batteryOptimizationSettingsIntent().action)
        assertNotNull(checker.soundSettingsIntent().action)
    }

    @Test
    fun progressiveVolumeStartGain_computesExpectedRatioAndRespectsToggle() {
        assertEquals(1.0f, AlarmAudioPlayer.computeProgressiveStartGain(false, 20, 90), 0.001f)
        assertEquals(20f / 90f, AlarmAudioPlayer.computeProgressiveStartGain(true, 20, 90), 0.001f)
        assertEquals(0.05f, AlarmAudioPlayer.computeProgressiveStartGain(true, 5, 100), 0.001f)
        assertEquals(1.0f, AlarmAudioPlayer.computeProgressiveStartGain(true, 80, 60), 0.001f)
    }

    @Test
    fun notificationTimeFormatter_respectsExplicit12hAnd24hSetting() {
        assertEquals("07:23", AlarmNotificationHelper.formatAlarmTime(context, 7, 23, use24HourFormat = true))
        assertEquals("20:05", AlarmNotificationHelper.formatAlarmTime(context, 20, 5, use24HourFormat = true))
        assertTrue(
            AlarmNotificationHelper.formatAlarmTime(context, 20, 5, use24HourFormat = false)
                .startsWith("8:05"),
        )
    }

    @Test
    fun upcomingAlarmReceiver_postsSilentPreAlarmNotificationOnShowAction() {
        val receiver = UpcomingAlarmReceiver()
        val payload = AlarmTriggerPayload(
            alarmId = 77L,
            groupId = 3L,
            groupName = "Morning",
            scheduledHour = 7,
            scheduledMinute = 23,
            triggerEpochMillis = timeProvider.nowEpochMillis() + 30 * 60_000L,
            remainingInGroupTodayCount = 5,
        )
        val intent = Intent(context, UpcomingAlarmReceiver::class.java).apply {
            action = UpcomingAlarmReceiver.ACTION_SHOW_UPCOMING
            payload.writeToIntent(this)
        }
        receiver.onReceive(context, intent)

        val nm = context.getSystemService(android.app.NotificationManager::class.java)!!
        val posted = shadowOf(nm).getNotification(AlarmNotificationHelper.upcomingNotificationId(77L))
        assertNotNull(posted)
        assertEquals(AlarmNotificationHelper.UPCOMING_CHANNEL_ID, posted.channelId)
        assertEquals(2, posted.actions.size) // Dismiss Early + I'm Awake (Skip 6)
    }

    @Test
    fun silentSoundSentinel_skipsAudioPlaybackAndDisplaysSilent() {
        assertTrue(AlarmAudioPlayer.isSilentSoundUri("silent"))
        assertTrue(AlarmAudioPlayer.isSilentSoundUri("SILENT"))
        assertTrue(AlarmAudioPlayer.isSilentSoundUri(""))
        assertFalse(AlarmAudioPlayer.isSilentSoundUri(null))
        assertFalse(AlarmAudioPlayer.isSilentSoundUri("content://media/internal/audio/media/1"))

        assertEquals(RingtoneUtils.SILENT_URI, RingtoneUtils.parseRingtonePickerResult(Intent()))
        assertEquals("Silent", RingtoneUtils.resolveSoundDisplayName(context, "silent"))
        assertEquals("Silent", RingtoneUtils.resolveSoundDisplayName(context, "SILENT"))

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val player = AlarmAudioPlayer(context, scope)
            var reportedGain = -1f
            player.start(
                soundUri = "silent",
                crescendoSeconds = 30,
                progressiveVolumeEnabled = true,
                onVolumeFractionChanged = { reportedGain = it },
            )
            assertEquals(0f, reportedGain, 0.0001f)
            player.stop()
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun ringingNotification_hasFullScreenIntentAndIsNotMarkedSilent() {
        val payload = AlarmTriggerPayload(
            alarmId = 88L,
            groupId = 2L,
            groupName = "Morning",
            scheduledHour = 7,
            scheduledMinute = 23,
            triggerEpochMillis = timeProvider.nowEpochMillis(),
            remainingInGroupTodayCount = 3,
        )
        val notification = AlarmNotificationHelper.buildRingingNotification(
            context = context,
            payload = payload,
            remainingInGroupCount = 3,
            use24HourFormat = false,
        )
        assertNotNull(notification.fullScreenIntent)
        assertEquals(
            androidx.core.app.NotificationCompat.GROUP_ALERT_ALL,
            androidx.core.app.NotificationCompat.getGroupAlertBehavior(notification),
        )
    }

    @Test
    fun ringingNotification_popsUpUnlessTheRingingScreenIsInView() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val payload = AlarmTriggerPayload(
            alarmId = 1L, groupId = 1L, groupName = "Workday", scheduledHour = 7, scheduledMinute = 23,
            triggerEpochMillis = 0L,
        )
        val manager = context.getSystemService(android.app.NotificationManager::class.java)

        val popup = AlarmNotificationHelper.buildRingingNotification(context, payload, remainingInGroupCount = 0)
        assertNotNull(popup.fullScreenIntent)
        assertEquals(
            android.app.NotificationManager.IMPORTANCE_HIGH,
            manager.getNotificationChannel(popup.channelId).importance,
        )

        val quiet = AlarmNotificationHelper.buildRingingNotification(
            context, payload, remainingInGroupCount = 0, onScreen = true,
        )
        assertEquals(null, quiet.fullScreenIntent)
        assertEquals(
            android.app.NotificationManager.IMPORTANCE_LOW,
            manager.getNotificationChannel(quiet.channelId).importance,
        )
        assertEquals(
            "Both must offer the same actions",
            popup.actions.map { it.title.toString() }, quiet.actions.map { it.title.toString() },
        )
    }

    @Test
    fun updateNotificationChannelAndBuilder_registersKlokUpdatesV1AndLaunchesMainActivity() {
        val release = ReleaseInfo(
            versionName = "1.1.0",
            notes = "Faster wake controls",
            apkUrl = "https://github.com/7sStudio/klok/releases/download/v1.1.0/Klok-v1.1.0.apk",
            apkSizeBytes = 12_000_000L,
        )

        AlarmNotificationHelper.showUpdateAvailableNotification(context, release)

        val nm = context.getSystemService(NotificationManager::class.java)!!
        val channel = nm.getNotificationChannel(AlarmNotificationHelper.UPDATES_CHANNEL_ID)
        assertNotNull(channel)
        assertEquals("App updates", channel.name.toString())
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, channel.importance)
        assertEquals("New Klok releases from GitHub", channel.description)

        val posted = shadowOf(nm).getNotification(AlarmNotificationHelper.UPDATE_NOTIFICATION_ID)
        assertNotNull(posted)
        assertEquals(AlarmNotificationHelper.UPDATES_CHANNEL_ID, posted.channelId)
        assertEquals("Klok v1.1.0 available", posted.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Tap to download and install", posted.extras.getString(Notification.EXTRA_TEXT))
        assertTrue((posted.flags and Notification.FLAG_AUTO_CANCEL) != 0)

        val launchIntent = shadowOf(posted.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, launchIntent.component?.className)
        assertTrue(launchIntent.getBooleanExtra(AlarmNotificationHelper.EXTRA_OPEN_UPDATE_CHECK, false))
    }

    private class FixedTimeProvider(
        private val nowMillis: Long,
        private val zone: ZoneId,
    ) : TimeProvider {
        override fun nowEpochMillis(): Long = nowMillis
        override fun zoneId(): ZoneId = zone
    }
}
