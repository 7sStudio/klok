package com.sevenstudio.klok.engine

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.service.notification.Condition
import android.service.notification.ZenDeviceEffects
import android.service.notification.ZenPolicy
import android.util.Log
import androidx.core.content.edit
import com.sevenstudio.klok.MainActivity
import com.sevenstudio.klok.R
import com.sevenstudio.klok.model.FaceDownMode

/**
 * Klok's own mode in Settings > Modes, for the night.
 *
 * Android keeps the type "Bedtime" for Digital Wellbeing and lets no app switch on the mode of another.
 * So [FaceDownMode.BEDTIME] is a mode with the same effects: quiet, grey, dark and dim.
 * [FaceDownMode.DO_NOT_DISTURB] is only quiet. Alarms get through either way.
 */
internal object NightQuiet {
    private const val TAG = "NightQuiet"
    private const val PREFS = "klok_night_quiet"
    private const val KEY_RULE = "rule"
    private const val KEY_MODE = "mode"
    private val CONDITION: Uri = Uri.parse("condition://com.sevenstudio.klok/night")

    fun word(mode: FaceDownMode): String = if (mode == FaceDownMode.BEDTIME) "Bedtime" else "Do Not Disturb"

    fun isAllowed(context: Context): Boolean = manager(context)?.isNotificationPolicyAccessGranted == true

    fun isOn(context: Context): Boolean {
        val id = prefs(context).getString(KEY_RULE, null) ?: return false
        return runCatching { manager(context)?.getAutomaticZenRuleState(id) == Condition.STATE_TRUE }.getOrDefault(false)
    }

    /** @return false when it was left alone, because another mode is on or permission is missing. */
    fun turnOn(context: Context, mode: FaceDownMode): Boolean {
        val manager = manager(context) ?: return false
        if (mode == FaceDownMode.OFF || !manager.isNotificationPolicyAccessGranted) return false
        val filter = manager.currentInterruptionFilter
        if (filter != NotificationManager.INTERRUPTION_FILTER_ALL && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN) return false
        return runCatching {
            val id = rule(context, manager, mode) ?: return false
            manager.setAutomaticZenRuleState(id, Condition(CONDITION, "Face down", Condition.STATE_TRUE, Condition.SOURCE_USER_ACTION))
            true
        }.onFailure { Log.w(TAG, "Unable to turn on $mode", it) }.getOrDefault(false)
    }

    fun turnOff(context: Context) {
        val id = prefs(context).getString(KEY_RULE, null) ?: return
        runCatching {
            manager(context)?.setAutomaticZenRuleState(id, Condition(CONDITION, "", Condition.STATE_FALSE, Condition.SOURCE_USER_ACTION))
        }.onFailure { Log.w(TAG, "Unable to turn off", it) }
    }

    /** The user may have changed or deleted the mode in Settings; what they changed there stays. */
    private fun rule(context: Context, manager: NotificationManager, mode: FaceDownMode): String? {
        val saved = prefs(context).getString(KEY_RULE, null)?.takeIf { manager.getAutomaticZenRule(it) != null }
        if (saved != null && prefs(context).getString(KEY_MODE, null) == mode.name) return saved
        val bedtime = mode == FaceDownMode.BEDTIME
        val rule = AutomaticZenRule.Builder(if (bedtime) "Klok bedtime" else "Klok night", CONDITION)
            .setType(AutomaticZenRule.TYPE_OTHER)
            .setConfigurationActivity(ComponentName(context, MainActivity::class.java))
            .setIconResId(R.drawable.ic_klok_nap)
            .setTriggerDescription("Phone face down in the evening")
            .setManualInvocationAllowed(true)
            .setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            .setZenPolicy(ZenPolicy.Builder().allowAlarms(true).showFullScreenIntent(true).build())
            .setDeviceEffects(
                ZenDeviceEffects.Builder()
                    .setShouldDisplayGrayscale(bedtime)
                    .setShouldDimWallpaper(bedtime)
                    .setShouldUseNightMode(bedtime)
                    .setShouldSuppressAmbientDisplay(bedtime)
                    .build(),
            )
            .build()
        val id = if (saved != null) saved.also { manager.updateAutomaticZenRule(it, rule) } else manager.addAutomaticZenRule(rule)
        prefs(context).edit(commit = true) { putString(KEY_RULE, id).putString(KEY_MODE, mode.name) }
        return id
    }

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    private fun prefs(context: Context) =
        context.applicationContext.createDeviceProtectedStorageContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
