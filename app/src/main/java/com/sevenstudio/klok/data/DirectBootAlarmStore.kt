package com.sevenstudio.klok.data

import android.content.Context
import android.content.SharedPreferences
import android.os.UserManager
import androidx.core.content.edit
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.DismissMethod
import com.sevenstudio.klok.model.EarlyMornings
import com.sevenstudio.klok.model.FaceDownMode
import com.sevenstudio.klok.model.GroupColor
import com.sevenstudio.klok.model.GroupIcon
import com.sevenstudio.klok.model.VibrationPattern
import com.sevenstudio.klok.model.VolumeButtonAction
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherHour
import com.sevenstudio.klok.model.WeatherProvider
import com.sevenstudio.klok.model.WeatherSnapshot
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Snapshot of critical ringing & scheduling settings mirrored into Device-Protected Storage
 * so [com.sevenstudio.klok.engine.AlarmRingingService] and [com.sevenstudio.klok.engine.UpcomingAlarmReceiver]
 * behave accurately even during Direct Boot (before first unlock after reboot).
 */
data class DirectBootRingingSettings(
    val alarmVolumeFloorEnabled: Boolean = true,
    val alarmVolumeFloorPercent: Int = 70,
    val autoSilenceMinutes: Int = 15,
    val volumeButtonAction: VolumeButtonAction = VolumeButtonAction.SNOOZE,
    val flipToSnoozeEnabled: Boolean = true,
    val preAlarmNotificationMinutes: Int = 30,
    val spokenTimeEnabled: Boolean = false,
    val defaultSunriseMinutes: Int = 0,
    val holidayCountryCode: String = "",
    val defaultVibrationPattern: VibrationPattern = VibrationPattern.STANDARD,
    val wakeUpCheckMinutes: Int = 0,
    val showNextAlarmNotification: Boolean = true,
    val weatherBackdropEnabled: Boolean = false,
    val weatherProvider: WeatherProvider = WeatherProvider.OPEN_METEO,
    val weatherUseCurrentLocation: Boolean = false,
    val use24HourFormat: Boolean? = null,
    val dismissMethod: DismissMethod = DismissMethod.SLIDE,
    val awakeSkipRequiresHold: Boolean = AppSettings().awakeSkipRequiresHold,
    val useDynamicColor: Boolean = AppSettings().useDynamicColor,
    val goodnightCheckEnabled: Boolean = true,
    val eveningHour: Int = 21,
    val faceDownMode: FaceDownMode = FaceDownMode.OFF,
    val weatherEarlyMinutes: Int = 0,
) {
    /** The subset of settings the ringing screen needs, readable before first unlock. */
    fun toAppSettings(): AppSettings = AppSettings(
        volumeButtonAction = volumeButtonAction,
        flipToSnoozeEnabled = flipToSnoozeEnabled,
        weatherBackdropEnabled = weatherBackdropEnabled,
        use24HourFormat = use24HourFormat,
        dismissMethod = dismissMethod,
        awakeSkipRequiresHold = awakeSkipRequiresHold,
        useDynamicColor = useDynamicColor,
    )
}

/** An alarm action taken before first unlock, waiting to be written to the database. */
data class DirectBootOutcome(
    val alarmId: Long,
    val groupId: Long,
    val action: Action,
    /** SNOOZED: when it rings again. SKIPPED_NEXT: the skipped trigger. SKIPPED_GROUP: end of that day. */
    val untilEpochMillis: Long = 0L,
    val snoozeCount: Int = 0,
) {
    enum class Action { DISMISSED, SNOOZED, SKIPPED_NEXT, SKIPPED_GROUP }
}

/**
 * Persists a lightweight mirror of currently scheduled alarms and ringing settings in
 * Device-Protected Storage (`context.createDeviceProtectedStorageContext()`).
 *
 * When a Pixel device reboots overnight (e.g. automatic Android update) and enters
 * `ACTION_LOCKED_BOOT_COMPLETED` before the user unlocks, Credential-Encrypted Room
 * storage is inaccessible. This mirror allows `BootCompletedReceiver` to immediately
 * re-register every exact alarm with `AlarmManager.setAlarmClock`.
 */
class DirectBootAlarmStore(context: Context) {

    private val deContext: Context = context.applicationContext.createDeviceProtectedStorageContext()
    private val prefs: SharedPreferences = deContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    fun saveSnapshot(payload: AlarmTriggerPayload) {
        synchronized(lock) {
            val map = readSnapshotsLocked().toMutableMap()
            map[payload.alarmId] = payload
            writeSnapshotsLocked(map.values.toList())
        }
    }

    fun removeSnapshot(alarmId: Long) {
        synchronized(lock) {
            val map = readSnapshotsLocked().toMutableMap()
            if (map.remove(alarmId) != null) {
                writeSnapshotsLocked(map.values.toList())
            }
        }
    }

    /**
     * Atomically replaces all stored snapshots and returns the IDs of alarms that were
     * previously mirrored but are no longer present (so stale PendingIntents can be cancelled).
     */
    fun replaceAllSnapshots(payloads: List<AlarmTriggerPayload>): Set<Long> {
        synchronized(lock) {
            val previousIds = readSnapshotsLocked().keys
            val nextIds = payloads.map { it.alarmId }.toSet()
            writeSnapshotsLocked(payloads)
            return previousIds - nextIds
        }
    }

    fun getAllSnapshots(): List<AlarmTriggerPayload> = synchronized(lock) {
        readSnapshotsLocked().values.sortedBy { it.triggerEpochMillis }
    }

    var totalSilenceOfferDismissed: Boolean
        get() = prefs.getBoolean(KEY_TOTAL_SILENCE_OFFER_DISMISSED, false)
        set(value) = prefs.edit { putBoolean(KEY_TOTAL_SILENCE_OFFER_DISMISSED, value) }

    fun saveRingingSettings(settings: AppSettings) {
        synchronized(lock) {
            val editor = prefs.edit()
                .putBoolean(KEY_VOLUME_FLOOR_ENABLED, settings.alarmVolumeFloorEnabled)
                .putInt(KEY_VOLUME_FLOOR_PERCENT, settings.alarmVolumeFloorPercent)
                .putInt(KEY_AUTO_SILENCE_MINUTES, settings.autoSilenceMinutes)
                .putString(KEY_VOLUME_BUTTON_ACTION, settings.volumeButtonAction.name)
                .putBoolean(KEY_FLIP_TO_SNOOZE, settings.flipToSnoozeEnabled)
                .putInt(KEY_PRE_ALARM_MINUTES, settings.preAlarmNotificationMinutes)
                .putBoolean(KEY_SPOKEN_TIME_ENABLED, settings.spokenTimeEnabled)
                .putInt(KEY_DEFAULT_SUNRISE_MINUTES, settings.defaultSunriseMinutes)
                .putString(KEY_HOLIDAY_COUNTRY_CODE, settings.holidayCountryCode)
                .putString(KEY_DEFAULT_VIBRATION_PATTERN, settings.defaultVibrationPattern.name)
                .putInt(KEY_WAKE_UP_CHECK_MINUTES, settings.wakeUpCheckMinutes)
                .putBoolean(KEY_SHOW_NEXT_ALARM_NOTIFICATION, settings.showNextAlarmNotification)
                .putBoolean(KEY_WEATHER_BACKDROP_ENABLED, settings.weatherBackdropEnabled)
                .putString(KEY_WEATHER_PROVIDER, settings.weatherProvider.name)
                .putBoolean(KEY_WEATHER_USE_CURRENT_LOCATION, settings.weatherUseCurrentLocation)
                .putString(KEY_DISMISS_METHOD, settings.dismissMethod.name)
                .putBoolean(KEY_AWAKE_SKIP_HOLD, settings.awakeSkipRequiresHold)
                .putBoolean(KEY_DYNAMIC_COLOR, settings.useDynamicColor)
                .putBoolean(KEY_GOODNIGHT_CHECK, settings.goodnightCheckEnabled)
                .putInt(KEY_EVENING_HOUR, settings.eveningHour)
                .putString(KEY_FACE_DOWN_MODE, settings.faceDownMode.name)
                .putInt(KEY_WEATHER_EARLY_MINUTES, settings.weatherEarlyMinutes)
            if (settings.use24HourFormat == null) {
                editor.remove(KEY_USE_24_HOUR)
            } else {
                editor.putBoolean(KEY_USE_24_HOUR, settings.use24HourFormat)
            }
            editor.apply()
        }
    }

    fun getRingingSettings(): DirectBootRingingSettings = synchronized(lock) {
        val actionName = prefs.getString(KEY_VOLUME_BUTTON_ACTION, VolumeButtonAction.SNOOZE.name)
        val defaultPatternName = prefs.getString(KEY_DEFAULT_VIBRATION_PATTERN, VibrationPattern.STANDARD.name)
        val use24 = if (prefs.contains(KEY_USE_24_HOUR)) {
            prefs.getBoolean(KEY_USE_24_HOUR, false)
        } else {
            null
        }
        DirectBootRingingSettings(
            alarmVolumeFloorEnabled = prefs.getBoolean(KEY_VOLUME_FLOOR_ENABLED, true),
            alarmVolumeFloorPercent = prefs.getInt(KEY_VOLUME_FLOOR_PERCENT, 70),
            autoSilenceMinutes = prefs.getInt(KEY_AUTO_SILENCE_MINUTES, 15),
            volumeButtonAction = VolumeButtonAction.entries.firstOrNull { it.name == actionName }
                ?: VolumeButtonAction.SNOOZE,
            flipToSnoozeEnabled = prefs.getBoolean(KEY_FLIP_TO_SNOOZE, true),
            preAlarmNotificationMinutes = prefs.getInt(KEY_PRE_ALARM_MINUTES, 30),
            spokenTimeEnabled = prefs.getBoolean(KEY_SPOKEN_TIME_ENABLED, false),
            defaultSunriseMinutes = prefs.getInt(KEY_DEFAULT_SUNRISE_MINUTES, 0).coerceIn(0, 60),
            holidayCountryCode = prefs.getString(KEY_HOLIDAY_COUNTRY_CODE, "").orEmpty(),
            defaultVibrationPattern = VibrationPattern.fromNameOrDefault(defaultPatternName),
            wakeUpCheckMinutes = prefs.getInt(KEY_WAKE_UP_CHECK_MINUTES, 0).coerceAtLeast(0),
            showNextAlarmNotification = prefs.getBoolean(KEY_SHOW_NEXT_ALARM_NOTIFICATION, true),
            weatherBackdropEnabled = prefs.getBoolean(KEY_WEATHER_BACKDROP_ENABLED, false),
            weatherProvider = WeatherProvider.fromNameOrDefault(
                prefs.getString(KEY_WEATHER_PROVIDER, WeatherProvider.OPEN_METEO.name),
            ),
            weatherUseCurrentLocation = prefs.getBoolean(KEY_WEATHER_USE_CURRENT_LOCATION, false),
            use24HourFormat = use24,
            dismissMethod = DismissMethod.entries.firstOrNull { it.name == prefs.getString(KEY_DISMISS_METHOD, null) }
                ?: DismissMethod.SLIDE,
            awakeSkipRequiresHold = prefs.getBoolean(KEY_AWAKE_SKIP_HOLD, AppSettings().awakeSkipRequiresHold),
            useDynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, AppSettings().useDynamicColor),
            goodnightCheckEnabled = prefs.getBoolean(KEY_GOODNIGHT_CHECK, true),
            eveningHour = prefs.getInt(KEY_EVENING_HOUR, 21).coerceIn(0, 23),
            faceDownMode = FaceDownMode.entries.firstOrNull { it.name == prefs.getString(KEY_FACE_DOWN_MODE, null) }
                ?: FaceDownMode.OFF,
            weatherEarlyMinutes = prefs.getInt(KEY_WEATHER_EARLY_MINUTES, 0).coerceIn(0, 60),
        )
    }

    fun saveWeatherSnapshot(snapshot: WeatherSnapshot?) {
        synchronized(lock) {
            if (snapshot == null) {
                prefs.edit().remove(KEY_WEATHER_SNAPSHOT_JSON).apply()
            } else {
                val obj = JSONObject().apply {
                    put("cityName", snapshot.cityName)
                    put("temperatureCelsius", snapshot.temperatureCelsius)
                    put("condition", snapshot.condition.name)
                    put("isDay", snapshot.isDay)
                    put("fetchedAtEpochMillis", snapshot.fetchedAtEpochMillis)
                    put("intensity", snapshot.intensity.toDouble())
                    snapshot.cloudCover?.let { put("cloudCover", it.toDouble()) }
                    put("windSpeedKmh", snapshot.windSpeedKmh.toDouble())
                    put("hasHail", snapshot.hasHail)
                    snapshot.latitude?.let { put("latitude", it) }
                    snapshot.longitude?.let { put("longitude", it) }
                    put("hourly", JSONArray().apply { snapshot.hourly.forEach { put(it.toJsonObject()) } })
                }
                prefs.edit().putString(KEY_WEATHER_SNAPSHOT_JSON, obj.toString()).apply()
            }
        }
    }

    fun getWeatherSnapshot(): WeatherSnapshot? = synchronized(lock) {
        val raw = prefs.getString(KEY_WEATHER_SNAPSHOT_JSON, null) ?: return@synchronized null
        runCatching {
            val obj = JSONObject(raw)
            val cityName = obj.optString("cityName", "")
            val temp = obj.optDouble("temperatureCelsius", Double.NaN)
            if (cityName.isBlank() || temp.isNaN()) return@runCatching null
            val conditionName = obj.optString("condition", WeatherCondition.CLOUDY.name)
            val condition = WeatherCondition.entries.firstOrNull { it.name == conditionName }
                ?: WeatherCondition.CLOUDY
            WeatherSnapshot(
                cityName = cityName,
                temperatureCelsius = temp,
                condition = condition,
                isDay = obj.optBoolean("isDay", true),
                fetchedAtEpochMillis = obj.optLong("fetchedAtEpochMillis", 0L),
                intensity = obj.optDouble("intensity", 0.5).toFloat(),
                cloudCover = obj.floatOrNull("cloudCover"),
                windSpeedKmh = obj.optDouble("windSpeedKmh", 10.0).toFloat(),
                hasHail = obj.optBoolean("hasHail", false),
                latitude = obj.optDouble("latitude", Double.NaN).takeUnless { it.isNaN() },
                longitude = obj.optDouble("longitude", Double.NaN).takeUnless { it.isNaN() },
                hourly = obj.optJSONArray("hourly")?.let { array ->
                    (0 until array.length()).mapNotNull { array.optJSONObject(it)?.toWeatherHourOrNull() }
                }.orEmpty(),
            )
        }.getOrNull()
    }

    private fun JSONObject.floatOrNull(name: String): Float? =
        optDouble(name, Double.NaN).takeUnless { it.isNaN() }?.toFloat()

    private fun WeatherHour.toJsonObject(): JSONObject = JSONObject().apply {
        put("t", epochMillis)
        put("temp", temperatureCelsius)
        put("c", condition.name)
        put("i", intensity.toDouble())
        cloudCover?.let { put("cc", it.toDouble()) }
        put("w", windSpeedKmh.toDouble())
        if (hasHail) put("hail", true)
    }

    private fun JSONObject.toWeatherHourOrNull(): WeatherHour? {
        val condition = WeatherCondition.entries.firstOrNull { it.name == optString("c") } ?: return null
        return WeatherHour(
            epochMillis = optLong("t"),
            temperatureCelsius = optDouble("temp", 0.0),
            condition = condition,
            intensity = optDouble("i", 0.5).toFloat(),
            cloudCover = floatOrNull("cc"),
            windSpeedKmh = optDouble("w", 10.0).toFloat(),
            hasHail = optBoolean("hail", false),
        )
    }

    /** On which mornings alarms ring earlier, from the last forecast. Readable before first unlock. */
    fun earlyMornings(zoneId: ZoneId): EarlyMornings {
        val rung = readRungEarly()
        val minutes = prefs.getInt(KEY_WEATHER_EARLY_MINUTES, 0)
        if (minutes <= 0 || !prefs.getBoolean(KEY_WEATHER_BACKDROP_ENABLED, false)) {
            return if (rung.isEmpty()) EarlyMornings.NONE else EarlyMornings(rung = rung)
        }
        val raw = prefs.getString(KEY_WEATHER_SNAPSHOT_JSON, null)
        // Asked for once per alarm whenever something changes, while a forecast lasts for hours.
        val known = badDaysOfForecast?.takeIf { it.first == raw && it.second == zoneId }?.third
        val bad = known ?: EarlyMornings.badDays(getWeatherSnapshot()?.hourly.orEmpty(), zoneId)
            .also { badDaysOfForecast = Triple(raw, zoneId, it) }
        // Once an alarm rang early, a new forecast must not move the rest of that morning back.
        val begun = rung.values.map { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate() }
        return EarlyMornings(minutes, begun.associateWith { bad[it] } + bad, rung)
    }

    /** The alarm rang ahead of the time it is set for; it must not ring again when that time comes. */
    fun markRungEarly(alarmId: Long, setForEpochMillis: Long) {
        synchronized(lock) {
            val kept = readRungEarly().filterValues { setForEpochMillis - it < RUNG_EARLY_KEPT_MS } + (alarmId to setForEpochMillis)
            prefs.edit(commit = true) { putString(KEY_RUNG_EARLY, kept.entries.joinToString(",") { "${it.key}:${it.value}" }) }
        }
    }

    private fun readRungEarly(): Map<Long, Long> =
        prefs.getString(KEY_RUNG_EARLY, null).orEmpty().split(',').mapNotNull { entry ->
            val id = entry.substringBefore(':').toLongOrNull()
            val at = entry.substringAfter(':', "").toLongOrNull()
            if (id != null && at != null) id to at else null
        }.toMap()

    /**
     * Remembers what the user did with an alarm before first unlock, when Room is unreadable.
     * Only the latest action per alarm matters.
     */
    fun recordOutcome(outcome: DirectBootOutcome) {
        synchronized(lock) {
            val outcomes = readOutcomesLocked().filterNot { it.alarmId == outcome.alarmId } + outcome
            val array = JSONArray()
            outcomes.forEach {
                array.put(
                    JSONObject()
                        .put("alarmId", it.alarmId)
                        .put("groupId", it.groupId)
                        .put("action", it.action.name)
                        .put("untilEpochMillis", it.untilEpochMillis)
                        .put("snoozeCount", it.snoozeCount),
                )
            }
            // commit(): the process may be killed the moment the alarm service stops.
            prefs.edit(commit = true) { putString(KEY_OUTCOMES_JSON, array.toString()) }
        }
    }

    fun takeOutcomes(): List<DirectBootOutcome> = synchronized(lock) {
        val outcomes = readOutcomesLocked()
        if (outcomes.isNotEmpty()) prefs.edit(commit = true) { remove(KEY_OUTCOMES_JSON) }
        outcomes
    }

    private fun readOutcomesLocked(): List<DirectBootOutcome> {
        val raw = prefs.getString(KEY_OUTCOMES_JSON, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map { i ->
                val obj = array.getJSONObject(i)
                DirectBootOutcome(
                    alarmId = obj.getLong("alarmId"),
                    groupId = obj.getLong("groupId"),
                    action = DirectBootOutcome.Action.valueOf(obj.getString("action")),
                    untilEpochMillis = obj.getLong("untilEpochMillis"),
                    snoozeCount = obj.getInt("snoozeCount"),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun readSnapshotsLocked(): Map<Long, AlarmTriggerPayload> {
        val raw = prefs.getString(KEY_SNAPSHOTS_JSON, null) ?: return emptyMap()
        return try {
            val array = JSONArray(raw)
            val result = LinkedHashMap<Long, AlarmTriggerPayload>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val payload = obj.toPayloadOrNull() ?: continue
                result[payload.alarmId] = payload
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun writeSnapshotsLocked(payloads: List<AlarmTriggerPayload>) {
        val array = JSONArray()
        for (payload in payloads) {
            array.put(payload.toJsonObject())
        }
        prefs.edit().putString(KEY_SNAPSHOTS_JSON, array.toString()).apply()
    }

    private fun AlarmTriggerPayload.toJsonObject(): JSONObject = JSONObject().apply {
        put("alarmId", alarmId)
        put("groupId", groupId)
        put("groupName", groupName)
        put("groupColor", groupColor.name)
        put("groupIcon", groupIcon.name)
        if (groupCustomEmoji != null) {
            put("groupCustomEmoji", groupCustomEmoji)
        } else {
            put("groupCustomEmoji", JSONObject.NULL)
        }
        put("alarmLabel", alarmLabel)
        put("scheduledHour", scheduledHour)
        put("scheduledMinute", scheduledMinute)
        put("triggerEpochMillis", triggerEpochMillis)
        put("isSnooze", isSnooze)
        put("snoozeCount", snoozeCount)
        put("snoozeMinutes", snoozeMinutes)
        put("maxSnoozeCount", maxSnoozeCount)
        put("crescendoSeconds", crescendoSeconds)
        put("vibrate", vibrate)
        put("vibrationPattern", vibrationPattern.name)
        if (soundUri != null) {
            put("soundUri", soundUri)
        } else {
            put("soundUri", JSONObject.NULL)
        }
        put("minVolumePercent", minVolumePercent)
        put("remainingInGroupTodayCount", remainingInGroupTodayCount)
        put("progressiveVolumeEnabled", progressiveVolumeEnabled)
        put("progressiveStartPercent", progressiveStartPercent)
        put("progressiveMaxPercent", progressiveMaxPercent)
        put("spokenTimeEnabled", spokenTimeEnabled)
        put("deleteAfterRing", deleteAfterRing)
        put("sunriseMinutes", sunriseMinutes)
        put("wakeUpCheckMinutes", wakeUpCheckMinutes)
        put("isWakeUpCheckReRing", isWakeUpCheckReRing)
        put("decreasingSnoozeEnabled", decreasingSnoozeEnabled)
        put("earlyMinutes", earlyMinutes)
        put("earlyReason", earlyReason)
    }

    private fun JSONObject.toPayloadOrNull(): AlarmTriggerPayload? {
        val alarmId = optLong("alarmId", -1L)
        if (alarmId <= 0L) return null
        val soundUri = if (isNull("soundUri")) null else optString("soundUri", "")
        val customEmoji = if (isNull("groupCustomEmoji")) null else optString("groupCustomEmoji", "").ifBlank { null }
        val startPercent = optInt("progressiveStartPercent", 20).coerceIn(5, 100)
        val maxPercent = optInt("progressiveMaxPercent", 90).coerceIn(startPercent, 100)
        return AlarmTriggerPayload(
            alarmId = alarmId,
            groupId = optLong("groupId", -1L),
            groupName = optString("groupName", ""),
            groupColor = GroupColor.fromNameOrDefault(optString("groupColor", "")),
            groupIcon = GroupIcon.fromNameOrDefault(optString("groupIcon", "")),
            groupCustomEmoji = customEmoji,
            alarmLabel = optString("alarmLabel", ""),
            scheduledHour = optInt("scheduledHour", 7).coerceIn(0, 23),
            scheduledMinute = optInt("scheduledMinute", 0).coerceIn(0, 59),
            triggerEpochMillis = optLong("triggerEpochMillis", 0L),
            isSnooze = optBoolean("isSnooze", false),
            snoozeCount = optInt("snoozeCount", 0),
            snoozeMinutes = optInt("snoozeMinutes", 9),
            maxSnoozeCount = optInt("maxSnoozeCount", 3),
            crescendoSeconds = optInt("crescendoSeconds", 30),
            vibrate = optBoolean("vibrate", true),
            vibrationPattern = VibrationPattern.fromNameOrDefault(optString("vibrationPattern", "")),
            soundUri = soundUri,
            minVolumePercent = optInt("minVolumePercent", 70),
            remainingInGroupTodayCount = optInt("remainingInGroupTodayCount", 0),
            progressiveVolumeEnabled = optBoolean("progressiveVolumeEnabled", true),
            progressiveStartPercent = startPercent,
            progressiveMaxPercent = maxPercent,
            spokenTimeEnabled = optBoolean("spokenTimeEnabled", false),
            deleteAfterRing = optBoolean("deleteAfterRing", false),
            sunriseMinutes = optInt("sunriseMinutes", 0).coerceIn(0, 60),
            wakeUpCheckMinutes = optInt("wakeUpCheckMinutes", 0).coerceAtLeast(0),
            isWakeUpCheckReRing = optBoolean("isWakeUpCheckReRing", false),
            decreasingSnoozeEnabled = optBoolean("decreasingSnoozeEnabled", false),
            earlyMinutes = optInt("earlyMinutes", 0).coerceAtLeast(0),
            earlyReason = optString("earlyReason", ""),
        )
    }

    companion object {
        private const val PREFS_NAME = "cadence_direct_boot_store"
        private const val KEY_SNAPSHOTS_JSON = "scheduled_alarm_snapshots_v1"
        private const val KEY_VOLUME_FLOOR_ENABLED = "volume_floor_enabled"
        private const val KEY_VOLUME_FLOOR_PERCENT = "volume_floor_percent"
        private const val KEY_AUTO_SILENCE_MINUTES = "auto_silence_minutes"
        private const val KEY_VOLUME_BUTTON_ACTION = "volume_button_action"
        private const val KEY_FLIP_TO_SNOOZE = "flip_to_snooze"
        private const val KEY_PRE_ALARM_MINUTES = "pre_alarm_minutes"
        private const val KEY_SPOKEN_TIME_ENABLED = "spoken_time_enabled"
        private const val KEY_DEFAULT_SUNRISE_MINUTES = "default_sunrise_minutes"
        private const val KEY_HOLIDAY_COUNTRY_CODE = "holiday_country_code"
        private const val KEY_DEFAULT_VIBRATION_PATTERN = "default_vibration_pattern"
        private const val KEY_WAKE_UP_CHECK_MINUTES = "wake_up_check_minutes"
        private const val KEY_SHOW_NEXT_ALARM_NOTIFICATION = "show_next_alarm_notification"
        private const val KEY_WEATHER_BACKDROP_ENABLED = "weather_backdrop_enabled"
        private const val KEY_WEATHER_PROVIDER = "weather_provider"
        private const val KEY_WEATHER_USE_CURRENT_LOCATION = "weather_use_current_location"
        private const val KEY_WEATHER_SNAPSHOT_JSON = "weather_snapshot_v1"
        private const val KEY_OUTCOMES_JSON = "direct_boot_outcomes_v1"
        private const val KEY_DISMISS_METHOD = "dismiss_method"
        private const val KEY_AWAKE_SKIP_HOLD = "awake_skip_requires_hold"
        private const val KEY_DYNAMIC_COLOR = "use_dynamic_color"
        private const val KEY_TOTAL_SILENCE_OFFER_DISMISSED = "total_silence_offer_dismissed"
        private const val KEY_USE_24_HOUR = "use_24_hour_format"
        private const val KEY_GOODNIGHT_CHECK = "goodnight_check_enabled"
        private const val KEY_EVENING_HOUR = "evening_hour"
        private const val KEY_FACE_DOWN_MODE = "face_down_mode"
        private const val KEY_WEATHER_EARLY_MINUTES = "weather_early_minutes"
        private const val KEY_RUNG_EARLY = "rung_early_v1"
        private const val RUNG_EARLY_KEPT_MS = 12 * 3_600_000L

        @Volatile
        private var badDaysOfForecast: Triple<String?, ZoneId, Map<LocalDate, WeatherCondition>>? = null

        fun isUserUnlocked(context: Context): Boolean {
            val userManager = context.getSystemService(UserManager::class.java)
            return userManager?.isUserUnlocked ?: true
        }
    }
}
