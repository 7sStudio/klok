package com.sevenstudio.klok.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import com.sevenstudio.klok.AlarmRingingActivity
import com.sevenstudio.klok.MainActivity
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.ReleaseInfo
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Manages Klok's notification channels (high-priority DND-bypassing ringing channel and
 * silent low-priority pre-alarm upcoming channel) and builds lockscreen notifications.
 */
object AlarmNotificationHelper {

    const val CHANNEL_ID = "klok_alarm_ringing_v1"
    /** Used instead of [CHANNEL_ID] while the ringing screen itself is in view: no popup over it. */
    const val ON_SCREEN_CHANNEL_ID = "klok_alarm_on_screen_v1"
    const val UPCOMING_CHANNEL_ID = "klok_upcoming_v1"
    const val UPDATES_CHANNEL_ID = "klok_updates_v1"
    const val WAKE_UP_CHECK_CHANNEL_ID = "klok_wakeup_check_v1"
    private const val LEGACY_CHANNEL_ID = "cadence_alarm_ringing_v1"
    const val NOTIFICATION_ID = 7001
    const val UPDATE_NOTIFICATION_ID = 7002
    const val SUNRISE_NOTIFICATION_ID = 7003
    const val NEXT_ALARM_NOTIFICATION_ID = 7004
    const val EXTRA_OPEN_UPDATE_CHECK = "com.sevenstudio.klok.extra.OPEN_UPDATE_CHECK"

    @Volatile
    private var activeSunriseAlarmId: Long = -1L

    private const val UPCOMING_NOTIFICATION_BASE_ID = 20_000
    private const val WAKE_UP_CHECK_NOTIFICATION_BASE_ID = 30_000
    private const val SNOOZED_NOTIFICATION_BASE_ID = 40_000
    private const val MISSED_NOTIFICATION_BASE_ID = 50_000
    private const val NOTIFICATION_ACCENT_COLOR = 0xFFFFC23D.toInt()
    private const val RC_FULL_SCREEN = 7101
    private const val RC_DISMISS = 7102
    private const val RC_SNOOZE = 7103
    private const val RC_AWAKE_SKIP = 7104
    private const val RC_SUNRISE_FULL_SCREEN = 7105
    private const val RC_UPCOMING_OPEN = 7200
    private const val RC_UPDATE_OPEN = 7300
    private const val RC_NEXT_ALARM_OPEN = 7400
    private const val RC_SNOOZED_OPEN = 7500
    private const val RC_MISSED_OPEN = 7600
    private const val RC_UPCOMING_DISMISS_BASE = 2_000_000
    private const val RC_UPCOMING_AWAKE_BASE = 3_000_000
    private const val RC_WAKE_UP_CONFIRM_BASE = 5_000_000
    private const val RC_SNOOZED_DISMISS_BASE = 6_000_000
    private const val RC_NEXT_DISMISS_BASE = 7_000_000
    private const val RC_NEXT_SKIP_BASE = 8_000_000

    private val FORMAT_24H: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
    private val FORMAT_12H: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())

    fun formatAlarmTime(
        context: Context,
        hour: Int,
        minute: Int,
        use24HourFormat: Boolean? = null,
    ): String {
        val is24Hour = use24HourFormat ?: runCatching { DateFormat.is24HourFormat(context) }.getOrDefault(false)
        val localTime = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        return if (is24Hour) localTime.format(FORMAT_24H) else localTime.format(FORMAT_12H)
    }

    fun ensureNotificationChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_ID) }

        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Active alarms",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Full-screen alarm alerts"
                setBypassDnd(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                // Audio and vibration are driven directly by AlarmRingingService on USAGE_ALARM
                // (with progressive volume + TTS) so the channel itself stays silent.
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }

        if (manager.getNotificationChannel(ON_SCREEN_CHANNEL_ID) == null) {
            val onScreenChannel = NotificationChannel(
                ON_SCREEN_CHANNEL_ID,
                "Alarm on screen",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Replaces the popup while the alarm page is open"
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
            manager.createNotificationChannel(onScreenChannel)
        }

        if (manager.getNotificationChannel(UPCOMING_CHANNEL_ID) == null) {
            val upcomingChannel = NotificationChannel(
                UPCOMING_CHANNEL_ID,
                "Upcoming alarms",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Pre-alarm notifications"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
            manager.createNotificationChannel(upcomingChannel)
        }

        if (manager.getNotificationChannel(UPDATES_CHANNEL_ID) == null) {
            val updatesChannel = NotificationChannel(
                UPDATES_CHANNEL_ID,
                "App updates",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "New Klok releases from GitHub"
                setShowBadge(true)
            }
            manager.createNotificationChannel(updatesChannel)
        }

        if (manager.getNotificationChannel(WAKE_UP_CHECK_CHANNEL_ID) == null) {
            val wakeUpCheckChannel = NotificationChannel(
                WAKE_UP_CHECK_CHANNEL_ID,
                "Wake-up check",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Post-dismiss confirmation"
                setBypassDnd(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setSound(null, null)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 180L, 120L, 180L)
                setShowBadge(false)
            }
            manager.createNotificationChannel(wakeUpCheckChannel)
        }
    }

    fun isChannelBlocked(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val channel = manager.getNotificationChannel(CHANNEL_ID) ?: return false
        return channel.importance == NotificationManager.IMPORTANCE_NONE
    }

    /**
     * @param onScreen the ringing screen is in view, or certain to be in a moment. The notification
     * then only keeps the service alive: it neither pops up nor opens the screen.
     */
    fun buildRingingNotification(
        context: Context,
        payload: AlarmTriggerPayload,
        remainingInGroupCount: Int,
        use24HourFormat: Boolean? = null,
        onScreen: Boolean = false,
    ): Notification {
        ensureNotificationChannel(context)

        val fullScreenIntent = Intent(context, AlarmRingingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_NO_USER_ACTION
            payload.writeToIntent(this)
        }
        val fullScreenPi = PendingIntent.getActivity(
            context,
            RC_FULL_SCREEN,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val dismissPi = serviceActionPendingIntent(
            context = context,
            action = AlarmRingingService.ACTION_DISMISS,
            requestCode = RC_DISMISS,
        )
        val snoozePi = serviceActionPendingIntent(
            context = context,
            action = AlarmRingingService.ACTION_SNOOZE,
            requestCode = RC_SNOOZE,
        )
        val awakeSkipPi = serviceActionPendingIntent(
            context = context,
            action = AlarmRingingService.ACTION_AWAKE_SKIP_GROUP,
            requestCode = RC_AWAKE_SKIP,
        )

        val timeText = formatAlarmTime(
            context = context,
            hour = payload.scheduledHour,
            minute = payload.scheduledMinute,
            use24HourFormat = use24HourFormat,
        )
        val title = buildString {
            append(timeText)
            if (payload.groupName.isNotBlank()) {
                append(" \u00B7 ")
                append(payload.groupName)
            }
        }
        val contentText = when {
            payload.alarmLabel.isNotBlank() && remainingInGroupCount > 0 ->
                "${payload.alarmLabel} \u00B7 $remainingInGroupCount more today"
            payload.alarmLabel.isNotBlank() -> payload.alarmLabel
            remainingInGroupCount > 0 ->
                "$remainingInGroupCount more today"
            payload.isSnooze -> "Snoozed"
            else -> "Alarm ringing"
        }

        val builder = NotificationCompat.Builder(context, if (onScreen) ON_SCREEN_CHANNEL_ID else CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setColor(NOTIFICATION_ACCENT_COLOR)
            .setContentTitle(title)
            .setContentText(contentText)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(if (onScreen) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            // CRITICAL: Do NOT call .setSilent(true) here! Android 14–17 SystemUI suppresses
            // fullScreenIntent when a notification is marked silent. Audio/vibration are already
            // muted on the channel itself via setSound(null, null) + enableVibration(false).
            .setContentIntent(fullScreenPi)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, "Dismiss", dismissPi)

        if (!onScreen) {
            builder.setFullScreenIntent(fullScreenPi, true)
        }
        if (payload.canSnoozeAgain) {
            builder.addAction(0, "Snooze", snoozePi)
        }
        if (remainingInGroupCount > 0) {
            builder.addAction(0, "Skip rest", awakeSkipPi)
        }

        return builder.build()
    }

    /**
     * Posts a silent pre-alarm "Upcoming alarm" notification with 1-tap "Dismiss Early"
     * and (when additional alarms remain in the group today) "I'm Awake (Skip Group)".
     * Swiping away only clears the notification, leaving the alarm armed.
     */
    fun showUpcomingNotification(
        context: Context,
        payload: AlarmTriggerPayload,
        use24HourFormat: Boolean? = null,
    ) {
        ensureNotificationChannel(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPi = PendingIntent.getActivity(
            context,
            RC_UPCOMING_OPEN,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val rcOffset = (payload.alarmId and 0x0FFF_FFFFL).toInt()
        val dismissEarlyIntent = Intent(context, UpcomingAlarmReceiver::class.java).apply {
            action = UpcomingAlarmReceiver.ACTION_DISMISS_EARLY
            data = Uri.parse("klok://upcoming-dismiss/${payload.alarmId}")
            putExtra(AlarmTriggerPayload.EXTRA_ALARM_ID, payload.alarmId)
            putExtra(AlarmTriggerPayload.EXTRA_GROUP_ID, payload.groupId)
        }
        val dismissEarlyPi = PendingIntent.getBroadcast(
            context,
            RC_UPCOMING_DISMISS_BASE + rcOffset,
            dismissEarlyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val timeText = formatAlarmTime(
            context = context,
            hour = payload.scheduledHour,
            minute = payload.scheduledMinute,
            use24HourFormat = use24HourFormat,
        )
        val title = "Upcoming \u00B7 $timeText"
        val body = buildString {
            if (payload.groupName.isNotBlank()) append(payload.groupName)
            if (payload.alarmLabel.isNotBlank()) {
                if (isNotEmpty()) append(" \u00B7 ")
                append(payload.alarmLabel)
            }
            if (payload.remainingInGroupTodayCount > 0) {
                if (isNotEmpty()) append(" \u00B7 ")
                append("+${payload.remainingInGroupTodayCount} more")
            }
            if (isEmpty()) append("Tap to dismiss early")
        }

        val builder = NotificationCompat.Builder(context, UPCOMING_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setColor(NOTIFICATION_ACCENT_COLOR)
            .setContentTitle(title)
            .setContentText(body)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(false)
            .setAutoCancel(true)
            .setSilent(true)
            .setContentIntent(openAppPi)
            .addAction(0, "Dismiss early", dismissEarlyPi)

        if (payload.remainingInGroupTodayCount > 0 && payload.groupId > 0L) {
            val skipGroupIntent = Intent(context, UpcomingAlarmReceiver::class.java).apply {
                action = UpcomingAlarmReceiver.ACTION_AWAKE_SKIP_GROUP
                data = Uri.parse("klok://upcoming-awake/${payload.alarmId}")
                putExtra(AlarmTriggerPayload.EXTRA_ALARM_ID, payload.alarmId)
                putExtra(AlarmTriggerPayload.EXTRA_GROUP_ID, payload.groupId)
            }
            val skipGroupPi = PendingIntent.getBroadcast(
                context,
                RC_UPCOMING_AWAKE_BASE + rcOffset,
                skipGroupIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val totalClusterCount = payload.remainingInGroupTodayCount + 1
            builder.addAction(0, "Skip all ($totalClusterCount)", skipGroupPi)
        }

        runCatching {
            manager.notify(upcomingNotificationId(payload.alarmId), builder.build())
        }
    }

    fun cancelUpcomingNotification(context: Context, alarmId: Long) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.cancel(upcomingNotificationId(alarmId)) }
    }

    /**
     * Builds the silent Next-Alarm shade notification showing the next armed alarm time,
     * group name, "Dismiss" action, and conditional "Skip rest" action.
     */
    fun buildNextAlarmNotification(
        context: Context,
        payload: AlarmTriggerPayload,
        use24HourFormat: Boolean? = null,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Notification {
        ensureNotificationChannel(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPi = PendingIntent.getActivity(
            context,
            RC_NEXT_ALARM_OPEN,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val rcOffset = (payload.alarmId and 0x0FFF_FFFFL).toInt()
        val dismissIntent = Intent(context, UpcomingAlarmReceiver::class.java).apply {
            action = UpcomingAlarmReceiver.ACTION_DISMISS_EARLY
            data = Uri.parse("klok://next-dismiss/${payload.alarmId}")
            putExtra(AlarmTriggerPayload.EXTRA_ALARM_ID, payload.alarmId)
            putExtra(AlarmTriggerPayload.EXTRA_GROUP_ID, payload.groupId)
        }
        val dismissPi = PendingIntent.getBroadcast(
            context,
            RC_NEXT_DISMISS_BASE + rcOffset,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val triggerZoned = Instant.ofEpochMilli(payload.triggerEpochMillis).atZone(zoneId)
        val timeText = formatAlarmTime(
            context = context,
            hour = triggerZoned.hour,
            minute = triggerZoned.minute,
            use24HourFormat = use24HourFormat,
        )
        val title = "Next alarm \u00B7 $timeText"
        val body = buildString {
            if (payload.groupName.isNotBlank()) append(payload.groupName)
            if (payload.alarmLabel.isNotBlank()) {
                if (isNotEmpty()) append(" \u00B7 ")
                append(payload.alarmLabel)
            }
            if (isEmpty()) append("Tap to open Klok")
        }

        val builder = NotificationCompat.Builder(context, UPCOMING_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setColor(NOTIFICATION_ACCENT_COLOR)
            .setContentTitle(title)
            .setContentText(body)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(false)
            .setAutoCancel(false)
            .setSilent(true)
            .setContentIntent(openAppPi)
            .addAction(0, "Dismiss", dismissPi)

        if (payload.remainingInGroupTodayCount > 0 && payload.groupId > 0L) {
            val skipIntent = Intent(context, UpcomingAlarmReceiver::class.java).apply {
                action = UpcomingAlarmReceiver.ACTION_AWAKE_SKIP_GROUP
                data = Uri.parse("klok://next-skip/${payload.alarmId}")
                putExtra(AlarmTriggerPayload.EXTRA_ALARM_ID, payload.alarmId)
                putExtra(AlarmTriggerPayload.EXTRA_GROUP_ID, payload.groupId)
            }
            val skipPi = PendingIntent.getBroadcast(
                context,
                RC_NEXT_SKIP_BASE + rcOffset,
                skipIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "Skip rest", skipPi)
        }

        return builder.build()
    }

    fun showNextAlarmNotification(
        context: Context,
        payload: AlarmTriggerPayload,
        use24HourFormat: Boolean? = null,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val notification = buildNextAlarmNotification(context, payload, use24HourFormat, zoneId)
        runCatching { manager.notify(NEXT_ALARM_NOTIFICATION_ID, notification) }
    }

    fun cancelNextAlarmNotification(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.cancel(NEXT_ALARM_NOTIFICATION_ID) }
    }

    /**
     * Builds an Android 17 Live Update ongoing notification for an actively snoozed alarm
     * with a promoted live countdown chip and quick Dismiss / Skip rest actions.
     */
    fun buildSnoozedNotification(
        context: Context,
        payload: AlarmTriggerPayload,
        snoozeEndMillis: Long,
        snoozeMinutes: Int,
        use24HourFormat: Boolean? = null,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Notification {
        ensureNotificationChannel(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPi = PendingIntent.getActivity(
            context,
            RC_SNOOZED_OPEN,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val rcOffset = (payload.alarmId and 0x0FFF_FFFFL).toInt()
        val dismissIntent = Intent(context, UpcomingAlarmReceiver::class.java).apply {
            action = UpcomingAlarmReceiver.ACTION_DISMISS_SNOOZED
            data = Uri.parse("klok://snoozed-dismiss/${payload.alarmId}")
            putExtra(AlarmTriggerPayload.EXTRA_ALARM_ID, payload.alarmId)
            putExtra(AlarmTriggerPayload.EXTRA_GROUP_ID, payload.groupId)
        }
        val dismissPi = PendingIntent.getBroadcast(
            context,
            RC_SNOOZED_DISMISS_BASE + rcOffset,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val snoozeZoned = Instant.ofEpochMilli(snoozeEndMillis).atZone(zoneId)
        val timeText = formatAlarmTime(
            context = context,
            hour = snoozeZoned.hour,
            minute = snoozeZoned.minute,
            use24HourFormat = use24HourFormat,
        )
        val title = "Snoozed \u00B7 $timeText"
        val body = if (payload.groupName.isNotBlank()) {
            "${payload.groupName} \u00B7 Rings again at $timeText"
        } else {
            "Rings again at $timeText"
        }
        val safeMinutes = snoozeMinutes.coerceAtLeast(1)

        val builder = Notification.Builder(context, UPCOMING_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setColor(NOTIFICATION_ACCENT_COLOR)
            .setContentTitle(title)
            .setContentText(body)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setRequestPromotedOngoing(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setWhen(snoozeEndMillis)
            .setShowWhen(true)
            .setShortCriticalText("${safeMinutes}m")
            .setAutoCancel(false)
            .setContentIntent(openAppPi)
            .addAction(
                Notification.Action.Builder(
                    null as Icon?,
                    "Dismiss",
                    dismissPi,
                ).build(),
            )

        if (payload.remainingInGroupTodayCount > 0 && payload.groupId > 0L) {
            val skipIntent = Intent(context, UpcomingAlarmReceiver::class.java).apply {
                action = UpcomingAlarmReceiver.ACTION_AWAKE_SKIP_GROUP
                data = Uri.parse("klok://snoozed-skip/${payload.alarmId}")
                putExtra(AlarmTriggerPayload.EXTRA_ALARM_ID, payload.alarmId)
                putExtra(AlarmTriggerPayload.EXTRA_GROUP_ID, payload.groupId)
            }
            val skipPi = PendingIntent.getBroadcast(
                context,
                RC_UPCOMING_AWAKE_BASE + rcOffset,
                skipIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(
                Notification.Action.Builder(
                    null as Icon?,
                    "Skip rest",
                    skipPi,
                ).build(),
            )
        }

        return builder.build()
    }

    fun showSnoozedNotification(
        context: Context,
        payload: AlarmTriggerPayload,
        snoozeEndMillis: Long,
        snoozeMinutes: Int,
        use24HourFormat: Boolean? = null,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val notification = buildSnoozedNotification(
            context = context,
            payload = payload,
            snoozeEndMillis = snoozeEndMillis,
            snoozeMinutes = snoozeMinutes,
            use24HourFormat = use24HourFormat,
            zoneId = zoneId,
        )
        runCatching { manager.notify(snoozedNotificationId(payload.alarmId), notification) }
    }

    /** Tells the user about an alarm that rang unattended or came due while the phone was off. */
    fun showMissedNotification(
        context: Context,
        payload: AlarmTriggerPayload,
        use24HourFormat: Boolean? = null,
    ) {
        ensureNotificationChannel(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val openApp = PendingIntent.getActivity(
            context,
            RC_MISSED_OPEN,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val time = formatAlarmTime(context, payload.scheduledHour, payload.scheduledMinute, use24HourFormat)
        val detail = listOf(payload.groupName, payload.alarmLabel).filter { it.isNotBlank() }.joinToString(" \u00B7 ")
        val notification = NotificationCompat.Builder(context, UPCOMING_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setColor(NOTIFICATION_ACCENT_COLOR)
            .setContentTitle("Missed alarm \u00B7 $time")
            .setContentText(detail)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openApp)
            .build()
        runCatching { manager.notify(missedNotificationId(payload.alarmId), notification) }
    }

    internal fun missedNotificationId(alarmId: Long): Int =
        MISSED_NOTIFICATION_BASE_ID + ((alarmId and 0x0FFF_FFFFL).toInt())

    fun cancelSnoozedNotification(context: Context, alarmId: Long) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.cancel(snoozedNotificationId(alarmId)) }
    }

    internal fun snoozedNotificationId(alarmId: Long): Int =
        SNOOZED_NOTIFICATION_BASE_ID + ((alarmId and 0x0FFF_FFFFL).toInt())

    fun buildUpdateAvailableNotification(
        context: Context,
        release: ReleaseInfo,
    ): Notification {
        ensureNotificationChannel(context)
        val openUpdateIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_UPDATE_CHECK, true)
        }
        val openUpdatePi = PendingIntent.getActivity(
            context,
            RC_UPDATE_OPEN,
            openUpdateIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(context, UPDATES_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setColor(NOTIFICATION_ACCENT_COLOR)
            .setContentTitle("Klok v${release.versionName} available")
            .setContentText("Tap to download and install")
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openUpdatePi)
            .build()
    }

    fun showUpdateAvailableNotification(
        context: Context,
        release: ReleaseInfo,
    ) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val notification = buildUpdateAvailableNotification(context, release)
        runCatching {
            manager.notify(UPDATE_NOTIFICATION_ID, notification)
        }
    }

    fun cancelUpdateNotification(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.cancel(UPDATE_NOTIFICATION_ID) }
    }

    /**
     * Posts a high-priority full-screen sunrise wake notification on [CHANNEL_ID] so Android 14+
     * lockscreen devices wake smoothly into [AlarmRingingActivity] in sunrise mode.
     */
    fun showSunriseNotification(
        context: Context,
        payload: AlarmTriggerPayload,
        durationSeconds: Int,
        use24HourFormat: Boolean? = null,
    ) {
        ensureNotificationChannel(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val sunriseIntent = SunriseAlarmReceiver.createSunriseActivityIntent(
            context = context,
            payload = payload,
            durationSeconds = durationSeconds,
        )
        val fullScreenPi = PendingIntent.getActivity(
            context,
            RC_SUNRISE_FULL_SCREEN,
            sunriseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val timeText = formatAlarmTime(
            context = context,
            hour = payload.scheduledHour,
            minute = payload.scheduledMinute,
            use24HourFormat = use24HourFormat,
        )
        val title = "Sunrise \u00B7 $timeText"
        val contentText = payload.groupName.ifBlank { "Gentle wake in progress" }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setColor(NOTIFICATION_ACCENT_COLOR)
            .setContentTitle(title)
            .setContentText(contentText)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(fullScreenPi)
            .setFullScreenIntent(fullScreenPi, true)
            .build()

        activeSunriseAlarmId = payload.alarmId
        runCatching {
            manager.notify(SUNRISE_NOTIFICATION_ID, notification)
        }
    }

    fun cancelSunriseNotification(context: Context) {
        activeSunriseAlarmId = -1L
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.cancel(SUNRISE_NOTIFICATION_ID) }
    }

    fun cancelSunriseNotificationForAlarm(context: Context, alarmId: Long) {
        if (activeSunriseAlarmId == alarmId) {
            cancelSunriseNotification(context)
        }
    }

    /**
     * Posts a post-dismiss "Still awake?" check notification with 1-tap "I'm awake" confirmation
     * on [WAKE_UP_CHECK_CHANNEL_ID] (gentle vibration, DND bypass, no looping audio).
     */
    fun showWakeUpCheckNotification(
        context: Context,
        payload: AlarmTriggerPayload,
    ) {
        ensureNotificationChannel(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val rcOffset = (payload.alarmId and 0x0FFF_FFFFL).toInt()
        val confirmIntent = Intent(context, WakeUpCheckReceiver::class.java).apply {
            action = WakeUpCheckReceiver.ACTION_WAKE_UP_CHECK_CONFIRM
            data = Uri.parse("klok://wakeup-confirm/${payload.alarmId}")
            putExtra(AlarmTriggerPayload.EXTRA_ALARM_ID, payload.alarmId)
            putExtra(AlarmTriggerPayload.EXTRA_GROUP_ID, payload.groupId)
        }
        val confirmPi = PendingIntent.getBroadcast(
            context,
            RC_WAKE_UP_CONFIRM_BASE + rcOffset,
            confirmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val contentText = if (payload.groupName.isNotBlank()) {
            "${payload.groupName} \u00B7 Tap to confirm"
        } else {
            "Tap to confirm"
        }

        val notification = NotificationCompat.Builder(context, WAKE_UP_CHECK_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setColor(NOTIFICATION_ACCENT_COLOR)
            .setContentTitle("Still awake?")
            .setContentText(contentText)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(confirmPi)
            .addAction(0, "I'm awake", confirmPi)
            .build()

        runCatching {
            manager.notify(wakeUpCheckNotificationId(payload.alarmId), notification)
        }
    }

    fun cancelWakeUpCheckNotification(context: Context, alarmId: Long) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.cancel(wakeUpCheckNotificationId(alarmId)) }
    }

    internal fun wakeUpCheckNotificationId(alarmId: Long): Int =
        WAKE_UP_CHECK_NOTIFICATION_BASE_ID + ((alarmId and 0x0FFF_FFFFL).toInt())

    /**
     * Minimal silent notification used to satisfy Android's foreground service contract
     * if [AlarmRingingService] is started via `startForegroundService` with an invalid/empty intent
     * and needs to stop immediately without throwing `ForegroundServiceDidNotStartInTimeException`.
     */
    fun buildMinimalFallbackNotification(context: Context): Notification {
        ensureNotificationChannel(context)
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Klok")
            .setContentText("Finishing alarm check")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setOngoing(false)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    internal fun upcomingNotificationId(alarmId: Long): Int =
        UPCOMING_NOTIFICATION_BASE_ID + ((alarmId and 0x0FFF_FFFFL).toInt())

    private fun serviceActionPendingIntent(
        context: Context,
        action: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, AlarmRingingService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
