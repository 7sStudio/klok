package com.sevenstudio.klok.model

enum class ThemeMode(val displayName: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

enum class VolumeButtonAction(val displayName: String) {
    SNOOZE("Snooze"),
    DISMISS("Dismiss"),
    ADJUST_VOLUME("Adjust volume"),
    DO_NOTHING("Do nothing"),
}

enum class DismissMethod(
    val displayName: String,
    val subtitle: String,
) {
    TAP("Tap", "Single tap"),
    SLIDE("Slide", "Swipe across to dismiss"),
    HOLD("Hold 2s", "Press and hold 2s"),
    MATH_EASY("Math", "Solve quick addition"),
}

/** What laying the phone face down in the evening switches on. */
enum class FaceDownMode { OFF, BEDTIME, DO_NOT_DISTURB }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val useDynamicColor: Boolean = true,
    /** Null follows Android system 24-hour preference. */
    val use24HourFormat: Boolean? = null,
    /** Automatically boosts muted/low STREAM_ALARM during ringing and restores afterward. */
    val alarmVolumeFloorEnabled: Boolean = true,
    val alarmVolumeFloorPercent: Int = 70,
    /** Auto-silence ringing alarms after N minutes (0 = never). */
    val autoSilenceMinutes: Int = 15,
    /** Legacy boolean alias; prefer [dismissMethod]. */
    val dismissRequiresSlide: Boolean = false,
    /** Behavior of physical volume rocker keys while an alarm is ringing. */
    val volumeButtonAction: VolumeButtonAction = VolumeButtonAction.SNOOZE,
    /** Flipping the phone face-down while ringing triggers Snooze (requires face-up -> face-down transition). */
    val flipToSnoozeEnabled: Boolean = true,
    /** Anti-accidental dismissal guard on the full-screen ringing screen. */
    val dismissMethod: DismissMethod = DismissMethod.SLIDE,
    /** Guard "Skip rest" on ringing screen with hold/confirm to avoid accidental taps. */
    val awakeSkipRequiresHold: Boolean = true,
    /** Lead time in minutes for silent "Upcoming alarm" notification (0 = disabled; 15/30/60/120). */
    val preAlarmNotificationMinutes: Int = 30,
    /** Default offline TTS spoken time & label announcement on USAGE_ALARM. */
    val spokenTimeEnabled: Boolean = false,
    /** Default sunrise screen pre-brightening lead time in minutes (0 = off; 5/10/15/30). */
    val defaultSunriseMinutes: Int = 0,
    /** ISO-3166 country code for offline public holiday skip ("" = Off; e.g. US, FR, GB, DE, CA, ES, IT, NL, BE, CH, AU, JP). */
    val holidayCountryCode: String = "",
    /** Default haptic vibration pattern for alarms. */
    val defaultVibrationPattern: VibrationPattern = VibrationPattern.STANDARD,
    /** Post-dismiss wake-up check delay in minutes (0 = off; options: 0, 3, 5, 10). */
    val wakeUpCheckMinutes: Int = 0,
    /** Show silent pre-alarm upcoming notification in the notification shade. */
    val showNextAlarmNotification: Boolean = true,
    /** Optional weather backdrop on the OLED ringing screen. */
    val weatherBackdropEnabled: Boolean = false,
    val weatherProvider: WeatherProvider = WeatherProvider.OPEN_METEO,
    val weatherUseCurrentLocation: Boolean = false,
    val weatherCityName: String = "",
    val weatherLatitude: Double? = null,
    val weatherLongitude: Double? = null,
    /** Hourly GitHub release check on launch (defaults to 7sStudio/klok). */
    val autoUpdateCheckEnabled: Boolean = true,
    /** Optional "owner/repo" override; falls back to BuildConfig.GITHUB_REPO or 7sStudio/klok. */
    val githubRepo: String = "",
    val lastUpdateCheckEpochMillis: Long = 0L,
    val dismissedUpdateVersion: String? = null,
    /** In the evening, say when the next alarm rings and whether anything stands in its way. */
    val goodnightCheckEnabled: Boolean = true,
    /** Hour from which it is evening, for the goodnight check and for [faceDownMode]. */
    val eveningHour: Int = 21,
    val faceDownMode: FaceDownMode = FaceDownMode.OFF,
    /** Ring this much earlier on mornings with snow or heavy rain (0 = off). Needs live weather. */
    val weatherEarlyMinutes: Int = 0,
) {
    /** Alias for [useDynamicColor]; dynamic Material You colors are always on in Android 17+. */
    val dynamicColorEnabled: Boolean get() = useDynamicColor
}
