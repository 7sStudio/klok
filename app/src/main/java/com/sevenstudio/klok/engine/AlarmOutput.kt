package com.sevenstudio.klok.engine

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.VibrationAttributes

/**
 * How a ringing alarm reaches the user.
 *
 * Do Not Disturb normally lets alarms through, but "Total silence" and custom modes that exclude
 * alarms mute [AudioAttributes.USAGE_ALARM] and alarm vibration for every app. An alarm the user
 * set must still wake them, so in those modes Klok rings with the accessibility usage, which
 * Do Not Disturb never mutes.
 */
enum class AlarmOutput(
    val audioUsage: Int,
    val stream: Int,
    val vibrationUsage: Int,
) {
    ALARM(
        AudioAttributes.USAGE_ALARM,
        AudioManager.STREAM_ALARM,
        VibrationAttributes.USAGE_ALARM,
    ),
    DO_NOT_DISTURB_BYPASS(
        AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY,
        AudioManager.STREAM_ACCESSIBILITY,
        VibrationAttributes.USAGE_ACCESSIBILITY,
    ),
    ;

    companion object {
        fun current(context: Context): AlarmOutput =
            if (alarmsAreSilenced(context)) DO_NOT_DISTURB_BYPASS else ALARM

        /** True while the active Do Not Disturb mode silences alarms. */
        fun alarmsAreSilenced(context: Context): Boolean {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return false
            return runCatching {
                when (manager.currentInterruptionFilter) {
                    NotificationManager.INTERRUPTION_FILTER_NONE -> true
                    NotificationManager.INTERRUPTION_FILTER_PRIORITY ->
                        manager.consolidatedNotificationPolicy.priorityCategories and
                            NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS == 0
                    else -> false
                }
            }.getOrDefault(false)
        }
    }
}
