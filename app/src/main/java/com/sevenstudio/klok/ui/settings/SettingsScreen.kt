package com.sevenstudio.klok.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.engine.Evening
import com.sevenstudio.klok.engine.NightQuiet
import com.sevenstudio.klok.engine.PublicHolidayCalendar
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.DismissMethod
import com.sevenstudio.klok.model.FaceDownMode
import com.sevenstudio.klok.model.ReliabilityStatus
import com.sevenstudio.klok.model.ThemeMode
import com.sevenstudio.klok.model.UpdateState
import com.sevenstudio.klok.model.VibrationPattern
import com.sevenstudio.klok.model.VolumeButtonAction
import com.sevenstudio.klok.ui.common.SunriseMinutesPicker
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.VibrationPatternPicker
import com.sevenstudio.klok.ui.home.MessageHost
import com.sevenstudio.klok.ui.kit.ButtonKind
import com.sevenstudio.klok.ui.kit.ChoiceRow
import com.sevenstudio.klok.ui.kit.KlokButton
import com.sevenstudio.klok.ui.kit.KlokIcons
import com.sevenstudio.klok.ui.kit.KlokSlider
import com.sevenstudio.klok.ui.kit.Page
import com.sevenstudio.klok.ui.kit.PlateShape
import com.sevenstudio.klok.ui.kit.Section
import com.sevenstudio.klok.ui.kit.SettingRow
import com.sevenstudio.klok.ui.kit.SwitchRow
import com.sevenstudio.klok.ui.kit.ValueRow
import com.sevenstudio.klok.ui.kit.WordButton
import com.sevenstudio.klok.ui.ringing.WeatherPreviewActivity
import com.sevenstudio.klok.ui.ringing.formatCompactLabel
import com.sevenstudio.klok.ui.theme.Klok
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    val context = LocalContext.current
    val messages = remember { SnackbarHostState() }
    var choosingCountry by remember { mutableStateOf(false) }
    var choosingCity by remember { mutableStateOf(false) }
    var choosingSource by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshReliability()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(viewModel) { viewModel.toastMessages.collect { messages.showSnackbar(it) } }

    var part by rememberSaveable { mutableStateOf(Part.ALL) }
    BackHandler(enabled = part != Part.ALL) { part = Part.ALL }

    Box(Modifier.fillMaxSize().background(Klok.colors.ground)) {
        AnimatedContent(
            targetState = part,
            transitionSpec = {
                val deeper = targetState != Part.ALL
                (fadeIn(tween(180)) + slideInHorizontally(tween(220)) { if (deeper) it / 8 else -it / 8 }) togetherWith fadeOut(tween(90))
            },
            label = "part",
        ) { shown ->
            Page(
                title = shown.title,
                onBack = { if (shown == Part.ALL) onNavigateBack() else part = Part.ALL },
                modifier = Modifier.testTag(TestTags.SETTINGS_SCREEN),
                spacing = if (shown == Part.ALL) 28.dp else 6.dp,
            ) {
                when (shown) {
                    Part.ALL -> Overview(state, context, viewModel) { part = it }
                    Part.CHECKS -> for (check in checks(state.reliabilityStatus, viewModel)) CheckRow(check, context)
                    Part.RINGING -> Ringing(settings, viewModel)
                    Part.SOUND -> Sound(settings, viewModel)
                    Part.REMINDERS -> Reminders(settings, viewModel) { choosingCountry = true }
                    Part.NIGHT -> Night(settings, viewModel, context)
                    Part.WEATHER -> Weather(state, viewModel, { choosingCity = true }, { choosingSource = true }) {
                        context.startActivity(Intent(context, WeatherPreviewActivity::class.java))
                    }
                    Part.WIDGETS -> Widgets()
                    Part.THEME -> Look(settings, viewModel)
                    Part.UPDATES -> Updates(state, viewModel)
                }
            }
        }
        MessageHost(messages, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    if (choosingCountry) {
        HolidayCountrySheet(settings.holidayCountryCode, viewModel::setHolidayCountryCode) { choosingCountry = false }
    }
    if (choosingSource) {
        WeatherSourceSheet(settings.weatherProvider, viewModel::setWeatherProvider) { choosingSource = false }
    }
    if (choosingCity) {
        WeatherPlaceSheet(
            state = state,
            viewModel = viewModel,
            onOpenLocationSettings = {
                context.safeLaunchSettings(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            },
            onDismiss = {
                viewModel.clearWeatherCitySearch()
                choosingCity = false
            },
        )
    }

    UpdateDialog(
        state = state.updateState,
        onDownload = viewModel::downloadUpdate,
        onRequestInstallPermission = { context.safeLaunchSettings(viewModel.installPermissionIntent()) },
        onInstallApk = viewModel::launchInstallFromPath,
        onSkipVersion = viewModel::skipUpdateVersion,
        onDismiss = viewModel::dismissUpdateDialog,
    )
}

private enum class Part(val title: String) {
    ALL("Settings"), CHECKS("Checks"), RINGING("Ringing"), SOUND("Sound"), REMINDERS("Reminders"), NIGHT("Night"),
    WEATHER("Weather"), WIDGETS("Widgets"), THEME("Theme"), UPDATES("Updates"),
}

@Composable
private fun ColumnScope.Overview(state: SettingsUiState, context: Context, viewModel: SettingsViewModel, onOpen: (Part) -> Unit) {
    val settings = state.settings
    val failing = checks(state.reliabilityStatus, viewModel).filterNot { it.passes }
    Column(Modifier.testTag(TestTags.RELIABILITY_HEALTH_BANNER)) {
        if (failing.isEmpty()) {
            ReadyPlate { onOpen(Part.CHECKS) }
        } else {
            Text(
                if (state.reliabilityStatus.hasCriticalIssues) "Alarms may not ring" else "Almost ready",
                style = Klok.type.heading,
            )
            for (check in failing) CheckRow(check, context)
        }
    }
    Column {
        ValueRow(KlokIcons.Alarm, "Ringing", { onOpen(Part.RINGING) })
        ValueRow(KlokIcons.Volume, "Sound", { onOpen(Part.SOUND) })
        ValueRow(
            KlokIcons.Bell, "Reminders", { onOpen(Part.REMINDERS) },
            value = when {
                !settings.showNextAlarmNotification || settings.preAlarmNotificationMinutes == 0 -> "Off"
                else -> "${settings.preAlarmNotificationMinutes} min"
            },
        )
        ValueRow(
            KlokIcons.Sleep, "Night", { onOpen(Part.NIGHT) }, Modifier.testTag(TestTags.SETTINGS_NIGHT_ROW),
            value = if (settings.goodnightCheckEnabled || settings.faceDownMode != FaceDownMode.OFF) eveningWord(settings.eveningHour, settings, context) else "Off",
        )
        ValueRow(
            KlokIcons.Cloud, "Weather", { onOpen(Part.WEATHER) },
            value = if (settings.weatherBackdropEnabled) settings.weatherCityName.ifBlank { "On" } else "Off",
        )
        ValueRow(KlokIcons.Widget, "Widgets", { onOpen(Part.WIDGETS) })
        ValueRow(KlokIcons.Contrast, "Theme", { onOpen(Part.THEME) }, value = settings.themeMode.word)
        ValueRow(KlokIcons.Update, "Updates", { onOpen(Part.UPDATES) }, value = state.currentVersionName)
    }
    KlokButton(
        "Test alarm", viewModel::triggerTestAlarmNow, icon = KlokIcons.Play,
        modifier = Modifier.fillMaxWidth().testTag(TestTags.RELIABILITY_TEST_ALARM_BUTTON),
    )
}

/** The one thing worth knowing about an alarm clock. */
@Composable
private fun ReadyPlate(onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(PlateShape)
            .background(Klok.colors.raised)
            .clickable(onClickLabel = "Show checks", onClick = onClick)
            .padding(18.dp)
            .testTag(TestTags.SETTINGS_RELIABILITY_TOGGLE),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(Klok.colors.sun), contentAlignment = Alignment.Center) {
            Icon(KlokIcons.Check, null, tint = Klok.colors.onSun, modifier = Modifier.size(26.dp))
        }
        Text("Ready to ring", style = Klok.type.heading, modifier = Modifier.weight(1f))
        Icon(KlokIcons.Next, null, tint = Klok.colors.dim, modifier = Modifier.size(18.dp))
    }
}

private val DismissMethod.word: String
    get() = when (this) {
        DismissMethod.SLIDE -> "Slide"
        DismissMethod.TAP -> "Tap"
        DismissMethod.HOLD -> "Hold"
        DismissMethod.MATH_EASY -> "Math"
    }

private val ThemeMode.word: String
    get() = when (this) {
        ThemeMode.SYSTEM -> "Auto"
        ThemeMode.LIGHT -> "Light"
        ThemeMode.DARK -> "Dark"
    }

@Composable
private fun Ringing(settings: AppSettings, viewModel: SettingsViewModel) {
    ChoiceRow(
        "Dismiss", listOf(DismissMethod.SLIDE, DismissMethod.TAP, DismissMethod.HOLD, DismissMethod.MATH_EASY).map { it to it.word },
        settings.dismissMethod, viewModel::setDismissMethod,
    )
    ChoiceRow(
        "Volume keys",
        listOf(
            VolumeButtonAction.SNOOZE to "Snooze", VolumeButtonAction.DISMISS to "Dismiss",
            VolumeButtonAction.ADJUST_VOLUME to "Volume", VolumeButtonAction.DO_NOTHING to "Off",
        ),
        settings.volumeButtonAction, viewModel::setVolumeButtonAction,
    )
    ChoiceRow(
        "Stop after", listOf(5 to "5", 10 to "10", 15 to "15", 30 to "30 min", 0 to "Never"),
        settings.autoSilenceMinutes, viewModel::setAutoSilenceMinutes,
    )
    ChoiceRow(
        "Wake-up check", listOf(0 to "Off", 3 to "3", 5 to "5", 10 to "10 min"),
        settings.wakeUpCheckMinutes, viewModel::setWakeUpCheckMinutes,
        detail = "Rings again if you don't answer", itemTestTag = { TestTags.wakeUpCheckChip(it) },
    )
    SwitchRow("Flip to snooze", settings.flipToSnoozeEnabled, viewModel::setFlipToSnoozeEnabled)
    SwitchRow("Hold to skip", settings.awakeSkipRequiresHold, viewModel::setAwakeSkipRequiresHold)
}

@Composable
private fun Sound(settings: AppSettings, viewModel: SettingsViewModel) {
    SwitchRow(
        "Minimum volume", settings.alarmVolumeFloorEnabled, viewModel::setAlarmVolumeFloorEnabled,
        detail = if (settings.alarmVolumeFloorEnabled) "${settings.alarmVolumeFloorPercent}%" else "Off",
        switchModifier = Modifier.testTag(TestTags.SETTINGS_VOLUME_FLOOR_SWITCH),
    )
    AnimatedVisibility(settings.alarmVolumeFloorEnabled) {
        KlokSlider(settings.alarmVolumeFloorPercent, viewModel::setAlarmVolumeFloorPercent, 20..100, "Minimum volume")
    }
    SwitchRow("Say the time", settings.spokenTimeEnabled, viewModel::setSpokenTimeEnabled)
    ChoiceRow(
        "Vibration", VibrationPattern.entries.map { it to it.displayName },
        settings.defaultVibrationPattern, viewModel::setDefaultVibrationPattern, detail = "For new groups",
    )
    ChoiceRow(
        "Screen sunrise", listOf(0 to "Off", 1 to "1", 3 to "3", 5 to "5 min"),
        settings.defaultSunriseMinutes, viewModel::setDefaultSunriseMinutes, detail = "For new groups",
    )
}

@Composable
private fun Reminders(settings: AppSettings, viewModel: SettingsViewModel, onChooseCountry: () -> Unit) {
    SwitchRow(
        "Next alarm", settings.showNextAlarmNotification, viewModel::setShowNextAlarmNotification,
        detail = "Silent notification",
        switchModifier = Modifier.testTag(TestTags.SETTINGS_SHOW_NEXT_ALARM_SWITCH),
    )
    AnimatedVisibility(settings.showNextAlarmNotification) {
        ChoiceRow(
            "Before", listOf(0 to "Off", 15 to "15", 30 to "30 min", 60 to "1 h"),
            settings.preAlarmNotificationMinutes, viewModel::setPreAlarmNotificationMinutes,
        )
    }
    ValueRow(
        KlokIcons.Calendar, "Holidays", onChooseCountry, Modifier.testTag(TestTags.SETTINGS_HOLIDAY_COUNTRY_ROW),
        value = PublicHolidayCalendar.displayNameForCode(settings.holidayCountryCode).ifBlank { "Off" },
    )
}

private fun eveningWord(hour: Int, settings: AppSettings, context: Context): String =
    if (settings.use24HourFormat ?: DateFormat.is24HourFormat(context)) "%02d:00".format(hour) else "${(hour + 11) % 12 + 1} ${if (hour < 12) "am" else "pm"}"

@Composable
private fun Night(settings: AppSettings, viewModel: SettingsViewModel, context: Context) {
    SwitchRow(
        "Goodnight check", settings.goodnightCheckEnabled, viewModel::setGoodnightCheckEnabled,
        detail = "Next alarm, and whether the battery lasts",
        switchModifier = Modifier.testTag(TestTags.SETTINGS_GOODNIGHT_SWITCH),
    )
    ChoiceRow(
        "Phone face down",
        listOf(FaceDownMode.OFF to "Off", FaceDownMode.BEDTIME to "Bedtime", FaceDownMode.DO_NOT_DISTURB to "Do Not Disturb"),
        settings.faceDownMode, viewModel::setFaceDownMode,
        detail = when (settings.faceDownMode) {
            FaceDownMode.OFF -> "Turns on a quiet mode for the night"
            FaceDownMode.BEDTIME -> "Quiet, grey and dark until your alarm. Leaves other modes alone."
            FaceDownMode.DO_NOT_DISTURB -> "Quiet until your alarm. Leaves other modes alone."
        },
        itemTestTag = { TestTags.faceDownChip(it.name) },
    )
    // Asked again whenever the user comes back from the system page.
    val owner = LocalLifecycleOwner.current
    var allowed by remember { mutableStateOf(NightQuiet.isAllowed(context)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) allowed = NightQuiet.isAllowed(context) }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(allowed) {
        withContext(Dispatchers.IO) { Evening.sync(context.applicationContext, DirectBootAlarmStore(context), System.currentTimeMillis(), ZoneId.systemDefault()) }
    }
    AnimatedVisibility(settings.faceDownMode != FaceDownMode.OFF && !allowed) {
        SettingRow(title = "Permission", detail = "Let Klok turn on modes", icon = KlokIcons.Warning, onClick = { context.openModesAccess() }) {
            KlokButton("Allow", { context.openModesAccess() }, kind = ButtonKind.SUN, height = 44.dp)
        }
    }
    AnimatedVisibility(settings.goodnightCheckEnabled || settings.faceDownMode != FaceDownMode.OFF) {
        ChoiceRow(
            "Evening starts", listOf(20, 21, 22, 23).map { it to eveningWord(it, settings, context) },
            settings.eveningHour, viewModel::setEveningHour,
        )
    }
}

private fun Context.openModesAccess() = safeLaunchSettings(
    Intent("android.settings.NOTIFICATION_POLICY_ACCESS_DETAIL_SETTINGS", Uri.parse("package:$packageName"))
        .takeIf { it.resolveActivity(packageManager) != null }
        ?: Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
)

@Composable
private fun Weather(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onChooseCity: () -> Unit,
    onChooseSource: () -> Unit,
    onPreview: () -> Unit,
) {
    val settings = state.settings
    SwitchRow(
        "Live weather", settings.weatherBackdropEnabled, viewModel::setWeatherBackdropEnabled,
        detail = state.currentWeather?.takeIf { settings.weatherBackdropEnabled }?.formatCompactLabel(),
        switchModifier = Modifier.testTag(TestTags.SETTINGS_WEATHER_SWITCH),
    )
    AnimatedVisibility(settings.weatherBackdropEnabled) {
        Column {
            ValueRow(
                KlokIcons.Pin, "Place", onChooseCity, Modifier.testTag(TestTags.SETTINGS_WEATHER_CITY_ROW),
                value = settings.weatherCityName.ifBlank { "Choose" },
            )
            ValueRow(
                KlokIcons.Cloud, "Source", onChooseSource, Modifier.testTag(TestTags.SETTINGS_WEATHER_PROVIDER_ROW),
                value = settings.weatherProvider.displayName,
            )
            ChoiceRow(
                "Ring earlier", listOf(0 to "Off", 10 to "10", 15 to "15", 30 to "30 min"),
                settings.weatherEarlyMinutes, viewModel::setWeatherEarlyMinutes,
                detail = "On mornings with snow or heavy rain", itemTestTag = { TestTags.weatherEarlyChip(it) },
            )
        }
    }
    ValueRow(KlokIcons.Eye, "Preview", onPreview, Modifier.testTag(TestTags.SETTINGS_WEATHER_PREVIEW_ROW))
}

@Composable
private fun Look(settings: AppSettings, viewModel: SettingsViewModel) {
    ChoiceRow("Colours", ThemeMode.entries.map { it to it.word }, settings.themeMode, viewModel::setThemeMode)
    ChoiceRow(
        "Clock", listOf(null to "Auto", false to "7:23 pm", true to "19:23"),
        settings.use24HourFormat, viewModel::setUse24HourFormat,
    )
}

@Composable
private fun Updates(state: SettingsUiState, viewModel: SettingsViewModel) {
    val checking = state.updateState is UpdateState.Checking
    SwitchRow(
        "Automatic", state.settings.autoUpdateCheckEnabled, viewModel::setAutoUpdateCheckEnabled,
        modifier = Modifier.testTag(TestTags.SETTINGS_UPDATE_CARD),
        detail = when (val update = state.updateState) {
            UpdateState.UpToDate -> "Up to date"
            is UpdateState.Available -> "${update.release.versionName} available"
            is UpdateState.Failed -> update.message.ifBlank { "Can't reach GitHub" }
            else -> "Version ${state.currentVersionName}"
        },
    )
    KlokButton(
        if (checking) "Checking\u2026" else "Check now", viewModel::checkForUpdates,
        enabled = !checking && state.updateState !is UpdateState.Downloading,
        modifier = Modifier.fillMaxWidth().testTag(TestTags.SETTINGS_CHECK_UPDATE_BUTTON),
    )
}

private class Check(
    val icon: ImageVector,
    val title: String,
    val problem: String?,
    val passes: Boolean,
    val tag: String,
    val open: () -> Intent,
)

private fun checks(status: ReliabilityStatus, viewModel: SettingsViewModel) = listOf(
    Check(KlokIcons.Alarm, "Exact time", null, status.canScheduleExactAlarms, TestTags.RELIABILITY_EXACT_CARD, viewModel::exactAlarmSettingsIntent),
    Check(KlokIcons.Bell, "Notifications", null, status.notificationsEnabled, TestTags.RELIABILITY_NOTIFICATIONS_CARD, viewModel::notificationSettingsIntent),
    Check(KlokIcons.Eye, "Lock screen", null, status.canUseFullScreenIntent, TestTags.RELIABILITY_FULLSCREEN_CARD, viewModel::fullScreenIntentSettingsIntent),
    Check(
        KlokIcons.Volume, "Volume", "Only ${status.alarmVolumePercent}%",
        !status.isAlarmVolumeLow || status.alarmVolumeFloorEnabled, TestTags.RELIABILITY_SOUND_DND_CARD, viewModel::soundSettingsIntent,
    ),
    Check(
        KlokIcons.Pause, "Battery", "Android may pause Klok",
        status.ignoringBatteryOptimizations, TestTags.RELIABILITY_BATTERY_CARD, viewModel::batteryOptimizationSettingsIntent,
    ),
    Check(
        KlokIcons.Mute, "Total silence",
        if (status.needsRestrictedSettingsHelp) "Denied? App info \u203A \u22EE \u203A Allow restricted settings" else "No sound in that mode",
        status.canRingInTotalSilence, TestTags.RELIABILITY_TOTAL_SILENCE_CARD, viewModel::totalSilenceSettingsIntent,
    ),
)

@Composable
private fun CheckRow(check: Check, context: Context) {
    SettingRow(
        title = check.title,
        detail = check.problem.takeUnless { check.passes },
        icon = check.icon,
        onClick = { context.safeLaunchSettings(check.open()) },
        modifier = Modifier.testTag(check.tag),
    ) {
        if (check.passes) {
            Icon(KlokIcons.Check, "Fine", tint = Klok.colors.ink, modifier = Modifier.size(22.dp))
        } else {
            KlokButton("Fix", { context.safeLaunchSettings(check.open()) }, kind = ButtonKind.SUN, height = 44.dp)
        }
    }
}

internal fun Context.safeLaunchSettings(intent: Intent) {
    val opened = runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    if (!opened) {
        runCatching {
            startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
