package com.sevenstudio.klok.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.DismissMethod
import com.sevenstudio.klok.model.FaceDownMode
import com.sevenstudio.klok.model.GroupColor
import com.sevenstudio.klok.model.GroupIcon
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.ThemeMode
import com.sevenstudio.klok.model.VibrationPattern
import com.sevenstudio.klok.model.VolumeButtonAction
import com.sevenstudio.klok.model.WeatherProvider

@Entity(tableName = "alarm_groups")
data class AlarmGroupEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val colorName: String,
    val iconName: String,
    val customEmoji: String? = null,
    val isEnabled: Boolean,
    val defaultScheduleBitmask: Int,
    val defaultSnoozeMinutes: Int,
    val defaultMaxSnoozeCount: Int,
    val defaultCrescendoSeconds: Int,
    val defaultVibrate: Boolean,
    val vibrationPattern: String = VibrationPattern.STANDARD.name,
    val defaultSoundUri: String?,
    val defaultMinVolumePercent: Int,
    val progressiveVolumeEnabled: Boolean = true,
    val progressiveStartPercent: Int = 20,
    val progressiveMaxPercent: Int = 90,
    val spokenTimeEnabled: Boolean = false,
    val sunriseMinutes: Int = 0,
    val skipPublicHolidays: Boolean = false,
    val isStandalone: Boolean = false,
    val wakeUpCheckMinutesOverride: Int? = null,
    val decreasingSnoozeEnabled: Boolean = false,
    val skippedUntilEpochMillis: Long?,
    val sortOrder: Int,
    val createdAtEpochMillis: Long,
)

@Entity(
    tableName = "alarms",
    foreignKeys = [
        ForeignKey(
            entity = AlarmGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["group_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["group_id"])],
)
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "group_id")
    val groupId: Long,
    val hour: Int,
    val minute: Int,
    val label: String,
    val isEnabled: Boolean,
    val scheduleOverrideBitmask: Int?,
    val soundUriOverride: String?,
    val vibrateOverride: Boolean?,
    val vibrationPatternOverride: String? = null,
    val snoozeMinutesOverride: Int?,
    val maxSnoozeCountOverride: Int?,
    val crescendoSecondsOverride: Int?,
    val progressiveVolumeEnabledOverride: Boolean? = null,
    val progressiveStartPercentOverride: Int? = null,
    val progressiveMaxPercentOverride: Int? = null,
    val spokenTimeOverride: Boolean? = null,
    val decreasingSnoozeOverride: Boolean? = null,
    val deleteAfterRing: Boolean = false,
    val skippedUntilEpochMillis: Long?,
    val snoozedUntilEpochMillis: Long?,
    val currentSnoozeCount: Int,
    val createdAtEpochMillis: Long,
)

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey
    val id: Int = SINGLETON_ID,
    val themeModeName: String,
    val useDynamicColor: Boolean,
    val use24HourFormat: Boolean?,
    val alarmVolumeFloorEnabled: Boolean,
    val alarmVolumeFloorPercent: Int,
    val autoSilenceMinutes: Int,
    val dismissRequiresSlide: Boolean,
    val volumeButtonActionName: String = VolumeButtonAction.SNOOZE.name,
    val flipToSnoozeEnabled: Boolean = true,
    val dismissMethodName: String = DismissMethod.SLIDE.name,
    val awakeSkipRequiresHold: Boolean = true,
    val preAlarmNotificationMinutes: Int = 30,
    val spokenTimeEnabled: Boolean = false,
    val defaultSunriseMinutes: Int = 0,
    val holidayCountryCode: String = "",
    val defaultVibrationPattern: String = VibrationPattern.STANDARD.name,
    val wakeUpCheckMinutes: Int = 0,
    val showNextAlarmNotification: Boolean = true,
    val weatherBackdropEnabled: Boolean = false,
    val weatherCityName: String = "",
    val weatherLatitude: Double? = null,
    val weatherLongitude: Double? = null,
    val weatherProvider: String = WeatherProvider.OPEN_METEO.name,
    val weatherUseCurrentLocation: Boolean = false,
    val autoUpdateCheckEnabled: Boolean = true,
    val githubRepo: String = "",
    val lastUpdateCheckEpochMillis: Long = 0L,
    val dismissedUpdateVersion: String? = null,
    val goodnightCheckEnabled: Boolean = true,
    val eveningHour: Int = 21,
    val faceDownMode: String = FaceDownMode.OFF.name,
    val weatherEarlyMinutes: Int = 0,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

data class GroupWithAlarmsRelation(
    @Embedded
    val group: AlarmGroupEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "group_id",
    )
    val alarms: List<AlarmEntity>,
)

fun AlarmGroupEntity.toDomain(): AlarmGroup = AlarmGroup(
    id = id,
    name = name,
    color = GroupColor.fromNameOrDefault(colorName),
    icon = GroupIcon.fromNameOrDefault(iconName),
    customEmoji = customEmoji,
    isEnabled = isEnabled,
    defaultSchedule = RepeatSchedule.fromBitmask(defaultScheduleBitmask),
    defaultSnoozeMinutes = defaultSnoozeMinutes,
    defaultMaxSnoozeCount = defaultMaxSnoozeCount,
    defaultCrescendoSeconds = defaultCrescendoSeconds,
    defaultVibrate = defaultVibrate,
    vibrationPattern = VibrationPattern.fromNameOrDefault(vibrationPattern),
    defaultSoundUri = defaultSoundUri,
    defaultMinVolumePercent = defaultMinVolumePercent,
    progressiveVolumeEnabled = progressiveVolumeEnabled,
    progressiveStartPercent = progressiveStartPercent,
    progressiveMaxPercent = progressiveMaxPercent,
    spokenTimeEnabled = spokenTimeEnabled,
    sunriseMinutes = sunriseMinutes,
    skipPublicHolidays = skipPublicHolidays,
    isStandalone = isStandalone,
    wakeUpCheckMinutesOverride = wakeUpCheckMinutesOverride,
    decreasingSnoozeEnabled = decreasingSnoozeEnabled,
    skippedUntilEpochMillis = skippedUntilEpochMillis,
    sortOrder = sortOrder,
    createdAtEpochMillis = createdAtEpochMillis,
)

fun AlarmGroup.toEntity(): AlarmGroupEntity = AlarmGroupEntity(
    id = id,
    name = name,
    colorName = color.name,
    iconName = icon.name,
    customEmoji = customEmoji,
    isEnabled = isEnabled,
    defaultScheduleBitmask = defaultSchedule.toBitmask(),
    defaultSnoozeMinutes = defaultSnoozeMinutes,
    defaultMaxSnoozeCount = defaultMaxSnoozeCount,
    defaultCrescendoSeconds = defaultCrescendoSeconds,
    defaultVibrate = defaultVibrate,
    vibrationPattern = vibrationPattern.name,
    defaultSoundUri = defaultSoundUri,
    defaultMinVolumePercent = defaultMinVolumePercent,
    progressiveVolumeEnabled = progressiveVolumeEnabled,
    progressiveStartPercent = progressiveStartPercent,
    progressiveMaxPercent = progressiveMaxPercent,
    spokenTimeEnabled = spokenTimeEnabled,
    sunriseMinutes = sunriseMinutes,
    skipPublicHolidays = skipPublicHolidays,
    isStandalone = isStandalone,
    wakeUpCheckMinutesOverride = wakeUpCheckMinutesOverride,
    decreasingSnoozeEnabled = decreasingSnoozeEnabled,
    skippedUntilEpochMillis = skippedUntilEpochMillis,
    sortOrder = sortOrder,
    createdAtEpochMillis = createdAtEpochMillis,
)

fun AlarmEntity.toDomain(): AlarmItem = AlarmItem(
    id = id,
    groupId = groupId,
    hour = hour,
    minute = minute,
    label = label,
    isEnabled = isEnabled,
    scheduleOverride = scheduleOverrideBitmask?.let { RepeatSchedule.fromBitmask(it) },
    soundUriOverride = soundUriOverride,
    vibrateOverride = vibrateOverride,
    vibrationPatternOverride = vibrationPatternOverride?.let { VibrationPattern.fromNameOrDefault(it) },
    snoozeMinutesOverride = snoozeMinutesOverride,
    maxSnoozeCountOverride = maxSnoozeCountOverride,
    crescendoSecondsOverride = crescendoSecondsOverride,
    progressiveVolumeEnabledOverride = progressiveVolumeEnabledOverride,
    progressiveStartPercentOverride = progressiveStartPercentOverride,
    progressiveMaxPercentOverride = progressiveMaxPercentOverride,
    spokenTimeOverride = spokenTimeOverride,
    decreasingSnoozeOverride = decreasingSnoozeOverride,
    deleteAfterRing = deleteAfterRing,
    skippedUntilEpochMillis = skippedUntilEpochMillis,
    snoozedUntilEpochMillis = snoozedUntilEpochMillis,
    currentSnoozeCount = currentSnoozeCount,
    createdAtEpochMillis = createdAtEpochMillis,
)

fun AlarmItem.toEntity(): AlarmEntity = AlarmEntity(
    id = id,
    groupId = groupId,
    hour = hour,
    minute = minute,
    label = label,
    isEnabled = isEnabled,
    scheduleOverrideBitmask = scheduleOverride?.toBitmask(),
    soundUriOverride = soundUriOverride,
    vibrateOverride = vibrateOverride,
    vibrationPatternOverride = vibrationPatternOverride?.name,
    snoozeMinutesOverride = snoozeMinutesOverride,
    maxSnoozeCountOverride = maxSnoozeCountOverride,
    crescendoSecondsOverride = crescendoSecondsOverride,
    progressiveVolumeEnabledOverride = progressiveVolumeEnabledOverride,
    progressiveStartPercentOverride = progressiveStartPercentOverride,
    progressiveMaxPercentOverride = progressiveMaxPercentOverride,
    spokenTimeOverride = spokenTimeOverride,
    decreasingSnoozeOverride = decreasingSnoozeOverride,
    deleteAfterRing = deleteAfterRing,
    skippedUntilEpochMillis = skippedUntilEpochMillis,
    snoozedUntilEpochMillis = snoozedUntilEpochMillis,
    currentSnoozeCount = currentSnoozeCount,
    createdAtEpochMillis = createdAtEpochMillis,
)

fun AppSettingsEntity.toDomain(): AppSettings = AppSettings(
    themeMode = ThemeMode.entries.firstOrNull { it.name == themeModeName } ?: ThemeMode.SYSTEM,
    useDynamicColor = useDynamicColor,
    use24HourFormat = use24HourFormat,
    alarmVolumeFloorEnabled = alarmVolumeFloorEnabled,
    alarmVolumeFloorPercent = alarmVolumeFloorPercent,
    autoSilenceMinutes = autoSilenceMinutes,
    dismissRequiresSlide = dismissRequiresSlide,
    volumeButtonAction = VolumeButtonAction.entries.firstOrNull { it.name == volumeButtonActionName }
        ?: VolumeButtonAction.SNOOZE,
    flipToSnoozeEnabled = flipToSnoozeEnabled,
    dismissMethod = DismissMethod.entries.firstOrNull { it.name == dismissMethodName }
        ?: DismissMethod.SLIDE,
    awakeSkipRequiresHold = awakeSkipRequiresHold,
    preAlarmNotificationMinutes = preAlarmNotificationMinutes,
    spokenTimeEnabled = spokenTimeEnabled,
    defaultSunriseMinutes = defaultSunriseMinutes,
    holidayCountryCode = holidayCountryCode,
    defaultVibrationPattern = VibrationPattern.fromNameOrDefault(defaultVibrationPattern),
    wakeUpCheckMinutes = wakeUpCheckMinutes,
    showNextAlarmNotification = showNextAlarmNotification,
    weatherBackdropEnabled = weatherBackdropEnabled,
    weatherCityName = weatherCityName,
    weatherLatitude = weatherLatitude,
    weatherLongitude = weatherLongitude,
    weatherProvider = WeatherProvider.fromNameOrDefault(weatherProvider),
    weatherUseCurrentLocation = weatherUseCurrentLocation,
    autoUpdateCheckEnabled = autoUpdateCheckEnabled,
    githubRepo = githubRepo,
    lastUpdateCheckEpochMillis = lastUpdateCheckEpochMillis,
    dismissedUpdateVersion = dismissedUpdateVersion,
    goodnightCheckEnabled = goodnightCheckEnabled,
    eveningHour = eveningHour,
    faceDownMode = FaceDownMode.entries.firstOrNull { it.name == faceDownMode } ?: FaceDownMode.OFF,
    weatherEarlyMinutes = weatherEarlyMinutes,
)

fun AppSettings.toEntity(): AppSettingsEntity = AppSettingsEntity(
    id = AppSettingsEntity.SINGLETON_ID,
    themeModeName = themeMode.name,
    useDynamicColor = useDynamicColor,
    use24HourFormat = use24HourFormat,
    alarmVolumeFloorEnabled = alarmVolumeFloorEnabled,
    alarmVolumeFloorPercent = alarmVolumeFloorPercent,
    autoSilenceMinutes = autoSilenceMinutes,
    dismissRequiresSlide = dismissRequiresSlide,
    volumeButtonActionName = volumeButtonAction.name,
    flipToSnoozeEnabled = flipToSnoozeEnabled,
    dismissMethodName = dismissMethod.name,
    awakeSkipRequiresHold = awakeSkipRequiresHold,
    preAlarmNotificationMinutes = preAlarmNotificationMinutes,
    spokenTimeEnabled = spokenTimeEnabled,
    defaultSunriseMinutes = defaultSunriseMinutes,
    holidayCountryCode = holidayCountryCode,
    defaultVibrationPattern = defaultVibrationPattern.name,
    wakeUpCheckMinutes = wakeUpCheckMinutes,
    showNextAlarmNotification = showNextAlarmNotification,
    weatherBackdropEnabled = weatherBackdropEnabled,
    weatherCityName = weatherCityName,
    weatherLatitude = weatherLatitude,
    weatherLongitude = weatherLongitude,
    weatherProvider = weatherProvider.name,
    weatherUseCurrentLocation = weatherUseCurrentLocation,
    autoUpdateCheckEnabled = autoUpdateCheckEnabled,
    githubRepo = githubRepo,
    lastUpdateCheckEpochMillis = lastUpdateCheckEpochMillis,
    dismissedUpdateVersion = dismissedUpdateVersion,
    goodnightCheckEnabled = goodnightCheckEnabled,
    eveningHour = eveningHour,
    faceDownMode = faceDownMode.name,
    weatherEarlyMinutes = weatherEarlyMinutes,
)
