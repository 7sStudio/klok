package com.sevenstudio.klok.engine

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.sevenstudio.klok.contract.AlarmRepository
import com.sevenstudio.klok.contract.ReliabilityChecker
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.ReliabilityStatus
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine

/**
 * Inspects Android 12–17 alarm reliability prerequisites (Exact Alarm, Notifications + Channel,
 * Full-Screen Intent, Battery Optimization exemption, DND state, ringer mode, and `STREAM_ALARM`
 * volume) and builds safe one-tap Settings intents.
 */
class ReliabilityCheckerImpl(
    context: Context,
    private val repository: AlarmRepository,
    private val directBootStore: DirectBootAlarmStore,
) : ReliabilityChecker {

    private val appContext = context.applicationContext
    private val alarmManager: AlarmManager? = appContext.getSystemService(AlarmManager::class.java)
    private val notificationManager: NotificationManager? =
        appContext.getSystemService(NotificationManager::class.java)
    private val powerManager: PowerManager? = appContext.getSystemService(PowerManager::class.java)
    private val audioManager: AudioManager? = appContext.getSystemService(AudioManager::class.java)

    @Volatile
    private var totalSilenceAttempted = false

    private val refreshNonce = MutableStateFlow(0L)

    override fun observeStatus(): Flow<ReliabilityStatus> =
        combine(repository.observeAppSettings(), refreshNonce, doNotDisturbChanges()) { settings, _, _ ->
            inspectSystemStatus(
                alarmVolumeFloorEnabled = settings.alarmVolumeFloorEnabled,
                alarmVolumeFloorPercent = settings.alarmVolumeFloorPercent,
            )
        }

    /** Do Not Disturb is often switched from the shade, which never pauses or resumes the app. */
    private fun doNotDisturbChanges(): Flow<Unit> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent?) {
                trySend(Unit)
            }
        }
        val filter = IntentFilter(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED).apply {
            addAction(NotificationManager.ACTION_NOTIFICATION_POLICY_CHANGED)
        }
        ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        send(Unit)
        awaitClose { appContext.unregisterReceiver(receiver) }
    }

    override fun getCurrentStatus(): ReliabilityStatus {
        val mirrored = directBootStore.getRingingSettings()
        return inspectSystemStatus(
            alarmVolumeFloorEnabled = mirrored.alarmVolumeFloorEnabled,
            alarmVolumeFloorPercent = mirrored.alarmVolumeFloorPercent,
        )
    }

    override fun refresh() {
        refreshNonce.value = refreshNonce.value + 1L
    }

    override fun exactAlarmSettingsIntent(): Intent {
        val packageUri = Uri.parse("package:${appContext.packageName}")
        val primary = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri)
        return resolveOrFallback(primary, appDetailsSettingsIntent())
    }

    override fun fullScreenIntentSettingsIntent(): Intent {
        val packageUri = Uri.parse("package:${appContext.packageName}")
        val primary = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri)
        return resolveOrFallback(primary, notificationSettingsIntent())
    }

    override fun notificationSettingsIntent(): Intent {
        val primary = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)
        }
        return resolveOrFallback(primary, appDetailsSettingsIntent())
    }

    override fun batteryOptimizationSettingsIntent(): Intent {
        val packageUri = Uri.parse("package:${appContext.packageName}")
        val directRequest = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri)
        val fallbackList = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        return resolveOrFallback(directRequest, resolveOrFallback(fallbackList, appDetailsSettingsIntent()))
    }

    override fun soundSettingsIntent(): Intent {
        val primary = Intent(Settings.ACTION_SOUND_SETTINGS)
        return resolveOrFallback(primary, Intent(Settings.ACTION_SETTINGS))
    }

    override fun appInfoIntent(): Intent = appDetailsSettingsIntent()

    override fun totalSilenceSettingsIntent(): Intent {
        totalSilenceAttempted = true
        val packageUri = Uri.parse("package:${appContext.packageName}")
        return resolveOrFallback(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri), appDetailsSettingsIntent())
    }

    override fun dismissTotalSilenceOffer() {
        directBootStore.totalSilenceOfferDismissed = true
        refresh()
    }

    private fun inspectSystemStatus(
        alarmVolumeFloorEnabled: Boolean,
        alarmVolumeFloorPercent: Int,
    ): ReliabilityStatus {
        val canExact = runCatching {
            alarmManager?.canScheduleExactAlarms() ?: true
        }.getOrDefault(true)

        val notificationsEnabled = runCatching {
            val appEnabled = NotificationManagerCompat.from(appContext).areNotificationsEnabled()
            val runtimeGranted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            val channelBlocked = AlarmNotificationHelper.isChannelBlocked(appContext)
            appEnabled && runtimeGranted && !channelBlocked
        }.getOrDefault(true)

        val canFullScreen = runCatching {
            notificationManager?.canUseFullScreenIntent() ?: true
        }.getOrDefault(true)

        val ignoringBattery = runCatching {
            powerManager?.isIgnoringBatteryOptimizations(appContext.packageName) ?: true
        }.getOrDefault(true)

        val alarmVolume = runCatching {
            audioManager?.getStreamVolume(AudioManager.STREAM_ALARM) ?: 5
        }.getOrDefault(5)

        val alarmMaxVolume = runCatching {
            audioManager?.getStreamMaxVolume(AudioManager.STREAM_ALARM) ?: 7
        }.getOrDefault(7)

        val isDndActive = runCatching {
            val filter = notificationManager?.currentInterruptionFilter
                ?: NotificationManager.INTERRUPTION_FILTER_ALL
            filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
                filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        }.getOrDefault(false)

        val isMutedOrVibrate = runCatching {
            val mode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
            mode != AudioManager.RINGER_MODE_NORMAL
        }.getOrDefault(false)

        return ReliabilityStatus(
            canScheduleExactAlarms = canExact,
            notificationsEnabled = notificationsEnabled,
            canUseFullScreenIntent = canFullScreen,
            ignoringBatteryOptimizations = ignoringBattery,
            alarmStreamVolume = alarmVolume,
            alarmStreamMaxVolume = alarmMaxVolume,
            isDndActive = isDndActive,
            isDeviceMutedOrVibrate = isMutedOrVibrate,
            alarmVolumeFloorEnabled = alarmVolumeFloorEnabled,
            alarmVolumeFloorPercent = alarmVolumeFloorPercent,
            canRingInTotalSilence = Settings.canDrawOverlays(appContext),
            alarmsSilencedByDnd = AlarmOutput.alarmsAreSilenced(appContext),
            totalSilenceOfferDismissed = directBootStore.totalSilenceOfferDismissed,
            totalSilenceAttempted = totalSilenceAttempted,
        )
    }

    private fun appDetailsSettingsIntent(): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${appContext.packageName}"))

    private fun resolveOrFallback(primary: Intent, fallback: Intent): Intent {
        val resolves = runCatching {
            primary.resolveActivity(appContext.packageManager) != null
        }.getOrDefault(false)
        return if (resolves) primary else fallback
    }
}
