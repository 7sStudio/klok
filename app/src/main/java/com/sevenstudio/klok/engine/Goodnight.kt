package com.sevenstudio.klok.engine

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.sevenstudio.klok.CadenceApplication
import com.sevenstudio.klok.MainActivity
import com.sevenstudio.klok.R
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.FaceDownMode
import com.sevenstudio.klok.system.dayInSentence
import com.sevenstudio.klok.ui.common.TimeFormatting
import java.time.Instant
import java.time.ZoneId
import kotlin.math.ceil

/** What there is to say about the coming night. */
internal data class NightCheck(
    val title: String,
    val text: String,
    val problem: Problem = Problem.NONE,
    val ringsAtEpochMillis: Long = 0L,
) {
    enum class Problem { NONE, BATTERY, CANNOT_RING }
}

/**
 * The goodnight check: "6:45 am tomorrow, all set", or what still has to be done for that to be true.
 * Good news arrives silently; only a problem makes a sound, while there is time to solve it.
 */
internal object Goodnight {

    /** An idle phone loses 1 to 1.5 % an hour; the rest allows for an older battery and a cold room. */
    private const val PERCENT_PER_HOUR = 2.0
    private const val RESERVE_PERCENT = 5
    private const val NIGHT_MS = 16 * 3_600_000L
    private val WAKING_HOURS = 3..14
    private const val EXTRA_TOLD = "klok.goodnight.told"

    private const val RC_OPEN = 7800
    private const val RC_BATTERY_SAVER = 7801
    private const val RC_QUIET_OFF = 7802

    /** The alarm that ends this night, or else whatever rings within it. */
    fun nextAlarm(payloads: List<AlarmTriggerPayload>, now: Long, zone: ZoneId): AlarmTriggerPayload? {
        val tonight = payloads.filter { it.triggerEpochMillis in (now + 1)..(now + NIGHT_MS) }.sortedBy { it.triggerEpochMillis }
        return tonight.firstOrNull { Instant.ofEpochMilli(it.triggerEpochMillis).atZone(zone).hour in WAKING_HOURS } ?: tonight.firstOrNull()
    }

    fun batteryNeededPercent(now: Long, until: Long): Int =
        ceil((until - now) / 3_600_000.0 * PERCENT_PER_HOUR).toInt() + RESERVE_PERCENT

    fun check(
        next: AlarmTriggerPayload,
        name: String,
        time: String,
        now: Long,
        zone: ZoneId,
        batteryPercent: Int,
        plugged: Boolean,
        canRing: Boolean,
    ): NightCheck {
        val at = "$time ${dayInSentence(next.triggerEpochMillis, now, zone)}"
        return when {
            !canRing -> NightCheck(
                "Your alarm may not ring", "$at. Tap to see what is missing.",
                NightCheck.Problem.CANNOT_RING, next.triggerEpochMillis,
            )
            !plugged && batteryPercent < batteryNeededPercent(now, next.triggerEpochMillis) -> NightCheck(
                "Charge your phone tonight", "$batteryPercent% may not last until $at.",
                NightCheck.Problem.BATTERY, next.triggerEpochMillis,
            )
            else -> NightCheck(
                "$at, all set",
                listOf(name, next.earlyNote, TimeFormatting.spellCountdown(next.triggerEpochMillis, now)).filter { it.isNotBlank() }
                    .joinToString(", ").replaceFirstChar { it.uppercase() },
                ringsAtEpochMillis = next.triggerEpochMillis,
            )
        }
    }

    /** Looks at alarms, permissions and battery as they are now; null when nothing rings tonight. */
    fun look(context: Context, store: DirectBootAlarmStore, now: Long, zone: ZoneId): NightCheck? {
        val next = nextAlarm(store.getAllSnapshots(), now, zone) ?: return null
        val at = Instant.ofEpochMilli(next.triggerEpochMillis).atZone(zone)
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val canRing = !DirectBootAlarmStore.isUserUnlocked(context) || runCatching {
            val status = (context.applicationContext as CadenceApplication).container.reliabilityChecker.getCurrentStatus()
            !status.hasCriticalIssues
        }.getOrDefault(true)
        return check(
            next = next,
            name = with(AlarmNotificationHelper) { next.name() },
            time = AlarmNotificationHelper.formatAlarmTime(context, at.hour, at.minute, store.getRingingSettings().use24HourFormat),
            now = now,
            zone = zone,
            batteryPercent = if (level < 0 || scale <= 0) 100 else level * 100 / scale,
            plugged = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0,
            canRing = canRing,
        )
    }

    fun post(context: Context, check: NightCheck?) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (check == null && !FaceDownWatchService.isRunning) {
            runCatching { manager.cancel(NOTIFICATION_ID) }
            return
        }
        val told = told(context)
        val isNews = check != null && check.problem != NightCheck.Problem.NONE && check.problem.name != told
        runCatching {
            // It says when the next alarm rings, so nothing else has to.
            if (check != null) AlarmNotificationHelper.cancelNextAlarmNotification(context)
            manager.notify(NOTIFICATION_ID, notification(context, check, alert = isNews, told = told))
        }
    }

    /** The problem the user has already heard about, as long as the notification is still there. */
    fun told(context: Context): String? = runCatching {
        context.getSystemService(NotificationManager::class.java)?.activeNotifications
            ?.firstOrNull { it.id == NOTIFICATION_ID }?.notification?.extras?.getString(EXTRA_TOLD)
    }.getOrNull()

    /** One notification for the whole night, shared with [FaceDownWatchService], which must show one while it listens. */
    fun notification(context: Context, check: NightCheck?, alert: Boolean = false, told: String? = null): Notification {
        AlarmNotificationHelper.ensureNotificationChannel(context)
        val mode = DirectBootAlarmStore(context).getRingingSettings().faceDownMode
        val isQuiet = NightQuiet.isOn(context)
        val watching = FaceDownWatchService.isRunning && mode != FaceDownMode.OFF
        val problem = check?.problem ?: NightCheck.Problem.NONE
        val hint = "Lay the phone face down for ${NightQuiet.word(mode)}"
        val title: String
        val text: String
        when {
            problem != NightCheck.Problem.NONE -> { title = check!!.title; text = check.text }
            isQuiet -> { title = "${NightQuiet.word(mode)} is on"; text = check?.title ?: "Until morning" }
            check != null -> { title = check.title; text = check.text }
            else -> { title = hint; text = "" }
        }
        val open = PendingIntent.getActivity(
            context, RC_OPEN,
            Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, AlarmNotificationHelper.GOODNIGHT_CHANNEL_ID)
            .setSmallIcon(if (isQuiet) R.drawable.ic_klok_nap else R.drawable.ic_klok_alarm)
            .setColor(AlarmNotificationHelper.NOTIFICATION_ACCENT_COLOR)
            .setContentTitle(title)
            .setContentText(text)
            .apply {
                if (watching && !isQuiet && check != null) setStyle(NotificationCompat.BigTextStyle().bigText("$text\n$hint"))
                if (check != null) setTimeoutAfter((check.ringsAtEpochMillis - System.currentTimeMillis()).coerceAtLeast(1_000L))
                if (problem == NightCheck.Problem.BATTERY) {
                    addAction(
                        0, "Battery saver",
                        PendingIntent.getActivity(
                            context, RC_BATTERY_SAVER,
                            Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        ),
                    )
                }
                if (isQuiet) addAction(0, "Turn off", EveningReceiver.pendingIntent(context, EveningReceiver.ACTION_QUIET_OFF, RC_QUIET_OFF))
            }
            // Only a problem that made itself heard counts as told; the watch below may show it silently first.
            .addExtras(android.os.Bundle().apply { putString(EXTRA_TOLD, if (alert) problem.name else told) })
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setShowWhen(false)
            .setSilent(!alert)
            .setContentIntent(open)
            .build()
    }

    const val NOTIFICATION_ID = 7006
}
