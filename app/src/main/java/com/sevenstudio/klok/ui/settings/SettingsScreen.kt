package com.sevenstudio.klok.ui.settings

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AlarmOn
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sevenstudio.klok.model.DismissMethod
import com.sevenstudio.klok.model.ReliabilityStatus
import com.sevenstudio.klok.model.ThemeMode
import com.sevenstudio.klok.model.UpdateState
import com.sevenstudio.klok.model.VolumeButtonAction
import com.sevenstudio.klok.ui.common.ExpressiveChoiceChipRow
import com.sevenstudio.klok.ui.common.SectionLabel
import com.sevenstudio.klok.ui.common.SingleRowChoiceChipRow
import com.sevenstudio.klok.ui.common.SunriseMinutesPicker
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.VibrationPatternPicker
import kotlin.math.roundToInt

private val HOLIDAY_COUNTRY_OPTIONS: List<Pair<String, String>> = listOf(
    "" to "Off",
    "FR" to "FR",
    "US" to "US",
    "GB" to "GB",
    "DE" to "DE",
    "CA" to "CA",
    "ES" to "ES",
    "IT" to "IT",
    "NL" to "NL",
    "BE" to "BE",
    "CH" to "CH",
    "AU" to "AU",
    "JP" to "JP",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val layoutDirection = LocalLayoutDirection.current
    val snackbarHostState = remember { SnackbarHostState() }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshReliability()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(viewModel) {
        viewModel.toastMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag(TestTags.SETTINGS_SCREEN),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Settings",
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(
                        onClick = viewModel::triggerTestAlarmNow,
                        modifier = Modifier.testTag(TestTags.RELIABILITY_TEST_ALARM_BUTTON),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Test alarm")
                    }
                    IconButton(onClick = viewModel::refreshReliability) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh health checks")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        val listContentPadding = PaddingValues(
            start = innerPadding.calculateStartPadding(layoutDirection) + 16.dp,
            end = innerPadding.calculateEndPadding(layoutDirection) + 16.dp,
            top = innerPadding.calculateTopPadding() + 8.dp,
            bottom = innerPadding.calculateBottomPadding() + 28.dp,
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding),
            contentPadding = listContentPadding,
            verticalArrangement = Arrangement.spacedBy(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val status = uiState.reliabilityStatus

            if (status.hasCriticalIssues) {
                item(key = "critical_reliability_banner") {
                    AdaptiveSettingsBlock {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(TestTags.RELIABILITY_HEALTH_BANNER),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Text(
                                    text = "${status.issues.size} critical permission${if (status.issues.size > 1) "s" else ""} needed",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                }
            }

            // Reliability: ONE borderless grouped surface with 0.5dp inset dividers
            item(key = "reliability_section") {
                AdaptiveSettingsBlock {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionLabel(text = "Reliability")

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                ReliabilityListRow(
                                    icon = Icons.Rounded.AlarmOn,
                                    title = "Exact alarms",
                                    subtitle = if (status.canScheduleExactAlarms) "Allowed" else "Needs permission",
                                    isHealthy = status.canScheduleExactAlarms,
                                    actionLabel = "Allow",
                                    onClick = { context.safeLaunchSettings(viewModel.exactAlarmSettingsIntent()) },
                                    modifier = Modifier.testTag(TestTags.RELIABILITY_EXACT_CARD),
                                )
                                InsetRowDivider()
                                ReliabilityListRow(
                                    icon = Icons.Rounded.NotificationsActive,
                                    title = "Notifications",
                                    subtitle = if (status.notificationsEnabled) "DND bypass ready" else "Needs permission",
                                    isHealthy = status.notificationsEnabled,
                                    actionLabel = "Allow",
                                    onClick = { context.safeLaunchSettings(viewModel.notificationSettingsIntent()) },
                                    modifier = Modifier.testTag(TestTags.RELIABILITY_NOTIFICATIONS_CARD),
                                )
                                InsetRowDivider()
                                ReliabilityListRow(
                                    icon = Icons.Rounded.Fullscreen,
                                    title = "Lock screen alerts",
                                    subtitle = if (status.canUseFullScreenIntent) "Full-screen ready" else "Needs permission",
                                    isHealthy = status.canUseFullScreenIntent,
                                    actionLabel = "Allow",
                                    onClick = { context.safeLaunchSettings(viewModel.fullScreenIntentSettingsIntent()) },
                                    modifier = Modifier.testTag(TestTags.RELIABILITY_FULLSCREEN_CARD),
                                )
                                InsetRowDivider()
                                val volumeOk = !status.isAlarmVolumeLow || status.alarmVolumeFloorEnabled
                                val volumeSubtitle = buildString {
                                    append("Alarm ${status.alarmVolumePercent}%")
                                    if (status.isDndActive) append(" \u00B7 DND on")
                                }
                                ReliabilityListRow(
                                    icon = if (status.isDndActive) Icons.Rounded.DoNotDisturbOn else Icons.AutoMirrored.Rounded.VolumeUp,
                                    title = "DND & volume",
                                    subtitle = volumeSubtitle,
                                    isHealthy = volumeOk,
                                    actionLabel = "Fix",
                                    onClick = { context.safeLaunchSettings(viewModel.soundSettingsIntent()) },
                                    modifier = Modifier.testTag(TestTags.RELIABILITY_SOUND_DND_CARD),
                                )
                                InsetRowDivider()
                                ReliabilityListRow(
                                    icon = Icons.Rounded.BatteryChargingFull,
                                    title = "Battery",
                                    subtitle = if (status.ignoringBatteryOptimizations) "Unrestricted" else "Battery restricted",
                                    isHealthy = status.ignoringBatteryOptimizations,
                                    actionLabel = "Fix",
                                    onClick = { context.safeLaunchSettings(viewModel.batteryOptimizationSettingsIntent()) },
                                    modifier = Modifier.testTag(TestTags.RELIABILITY_BATTERY_CARD),
                                )
                            }
                        }
                    }
                }
            }

            // Ringing Controls
            item(key = "ringing_section") {
                AdaptiveSettingsBlock {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionLabel(text = "Ringing")

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Volume keys", style = MaterialTheme.typography.titleSmall)
                                    val volumeOptions = listOf(
                                        VolumeButtonAction.SNOOZE to "Snooze",
                                        VolumeButtonAction.DISMISS to "Dismiss",
                                        VolumeButtonAction.ADJUST_VOLUME to "Volume",
                                        VolumeButtonAction.DO_NOTHING to "Off",
                                    )
                                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                        volumeOptions.forEachIndexed { index, (action, label) ->
                                            SegmentedButton(
                                                selected = uiState.settings.volumeButtonAction == action,
                                                onClick = { viewModel.setVolumeButtonAction(action) },
                                                shape = SegmentedButtonDefaults.itemShape(
                                                    index = index,
                                                    count = volumeOptions.size,
                                                ),
                                                icon = {},
                                            ) {
                                                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }

                                SectionRowDivider()

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Flip to snooze", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = "Turn face-down",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = uiState.settings.flipToSnoozeEnabled,
                                        onCheckedChange = viewModel::setFlipToSnoozeEnabled,
                                    )
                                }

                                SectionRowDivider()

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Dismiss guard", style = MaterialTheme.typography.titleSmall)
                                    val dismissOptions = listOf(
                                        DismissMethod.TAP to "Tap",
                                        DismissMethod.SLIDE to "Slide",
                                        DismissMethod.HOLD to "Hold 2s",
                                        DismissMethod.MATH_EASY to "Math",
                                    )
                                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                        dismissOptions.forEachIndexed { index, (method, label) ->
                                            SegmentedButton(
                                                selected = uiState.settings.dismissMethod == method,
                                                onClick = { viewModel.setDismissMethod(method) },
                                                shape = SegmentedButtonDefaults.itemShape(
                                                    index = index,
                                                    count = dismissOptions.size,
                                                ),
                                                icon = {},
                                            ) {
                                                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }

                                SectionRowDivider()

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Hold to skip rest",
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Switch(
                                        checked = uiState.settings.awakeSkipRequiresHold,
                                        onCheckedChange = viewModel::setAwakeSkipRequiresHold,
                                    )
                                }

                                SectionRowDivider()

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Wake-up check", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "Confirm after dismiss",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    val wakeOptions = listOf(0 to "Off", 3 to "3m", 5 to "5m", 10 to "10m")
                                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                        wakeOptions.forEachIndexed { index, (minutes, label) ->
                                            SegmentedButton(
                                                selected = uiState.settings.wakeUpCheckMinutes == minutes,
                                                onClick = { viewModel.setWakeUpCheckMinutes(minutes) },
                                                shape = SegmentedButtonDefaults.itemShape(
                                                    index = index,
                                                    count = wakeOptions.size,
                                                ),
                                                icon = {},
                                                modifier = Modifier.testTag(TestTags.wakeUpCheckChip(minutes)),
                                            ) {
                                                Text(label, maxLines = 1)
                                            }
                                        }
                                    }
                                }

                                SectionRowDivider()

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Upcoming alert", style = MaterialTheme.typography.titleSmall)
                                    val upcomingOptions = listOf(0 to "Off", 15 to "15m", 30 to "30m", 60 to "60m")
                                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                        upcomingOptions.forEachIndexed { index, (minutes, label) ->
                                            SegmentedButton(
                                                selected = uiState.settings.preAlarmNotificationMinutes == minutes,
                                                onClick = { viewModel.setPreAlarmNotificationMinutes(minutes) },
                                                shape = SegmentedButtonDefaults.itemShape(
                                                    index = index,
                                                    count = upcomingOptions.size,
                                                ),
                                                icon = {},
                                            ) {
                                                Text(label, maxLines = 1)
                                            }
                                        }
                                    }
                                }

                                SectionRowDivider()

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Read time aloud",
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Switch(
                                        checked = uiState.settings.spokenTimeEnabled,
                                        onCheckedChange = viewModel::setSpokenTimeEnabled,
                                    )
                                }

                                SectionRowDivider()

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Vibration pattern", style = MaterialTheme.typography.titleSmall)
                                    VibrationPatternPicker(
                                        selected = uiState.settings.defaultVibrationPattern,
                                        onSelect = viewModel::setDefaultVibrationPattern,
                                    )
                                }

                                SectionRowDivider()

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Gentle sunrise", style = MaterialTheme.typography.titleSmall)
                                    SunriseMinutesPicker(
                                        selectedMinutes = uiState.settings.defaultSunriseMinutes,
                                        onSelect = viewModel::setDefaultSunriseMinutes,
                                    )
                                }

                                SectionRowDivider()

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Public holidays", style = MaterialTheme.typography.titleSmall)
                                    SingleRowChoiceChipRow(
                                        options = HOLIDAY_COUNTRY_OPTIONS,
                                        selected = uiState.settings.holidayCountryCode.uppercase(),
                                        onSelect = viewModel::setHolidayCountryCode,
                                        chipTestTag = { TestTags.holidayCountryChip(it) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Sound Protection & Auto-Silence
            item(key = "sound_section") {
                AdaptiveSettingsBlock {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionLabel(text = "Sound")

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Volume floor", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = "Boost muted alarms",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = uiState.settings.alarmVolumeFloorEnabled,
                                        onCheckedChange = viewModel::setAlarmVolumeFloorEnabled,
                                        modifier = Modifier.testTag(TestTags.SETTINGS_VOLUME_FLOOR_SWITCH),
                                    )
                                }

                                if (uiState.settings.alarmVolumeFloorEnabled) {
                                    Column {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text("Minimum volume", style = MaterialTheme.typography.labelMedium)
                                            Text(
                                                text = "${uiState.settings.alarmVolumeFloorPercent}%",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                        Slider(
                                            value = uiState.settings.alarmVolumeFloorPercent.toFloat(),
                                            onValueChange = { viewModel.setAlarmVolumeFloorPercent(it.roundToInt()) },
                                            valueRange = 20f..100f,
                                        )
                                    }
                                }

                                SectionRowDivider()

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Auto-silence", style = MaterialTheme.typography.titleSmall)
                                    ExpressiveChoiceChipRow(
                                        options = listOf(
                                            5 to "5m",
                                            10 to "10m",
                                            15 to "15m",
                                            30 to "30m",
                                            0 to "Never",
                                        ),
                                        selected = uiState.settings.autoSilenceMinutes,
                                        onSelect = viewModel::setAutoSilenceMinutes,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Appearance
            item(key = "appearance_section") {
                AdaptiveSettingsBlock {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionLabel(text = "Appearance")

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Theme", style = MaterialTheme.typography.titleSmall)
                                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                        ThemeMode.entries.forEachIndexed { index, mode ->
                                            SegmentedButton(
                                                selected = uiState.settings.themeMode == mode,
                                                onClick = { viewModel.setThemeMode(mode) },
                                                shape = SegmentedButtonDefaults.itemShape(
                                                    index = index,
                                                    count = ThemeMode.entries.size,
                                                ),
                                                icon = {},
                                            ) {
                                                Text(mode.displayName)
                                            }
                                        }
                                    }
                                }

                                SectionRowDivider()

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Dynamic color",
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Switch(
                                        checked = uiState.settings.useDynamicColor,
                                        onCheckedChange = viewModel::setUseDynamicColor,
                                        modifier = Modifier.testTag(TestTags.SETTINGS_DYNAMIC_COLOR_SWITCH),
                                    )
                                }

                                SectionRowDivider()

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Clock format", style = MaterialTheme.typography.titleSmall)
                                    val formatOptions = listOf(
                                        null to "System",
                                        false to "12h",
                                        true to "24h",
                                    )
                                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                        formatOptions.forEachIndexed { index, (value, label) ->
                                            SegmentedButton(
                                                selected = uiState.settings.use24HourFormat == value,
                                                onClick = { viewModel.setUse24HourFormat(value) },
                                                shape = SegmentedButtonDefaults.itemShape(
                                                    index = index,
                                                    count = formatOptions.size,
                                                ),
                                                icon = {},
                                            ) {
                                                Text(label)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // App Updates (GitHub Releases)
            item(key = "updates_section") {
                AdaptiveSettingsBlock {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionLabel(text = "Updates")

                        AppUpdatesCard(
                            uiState = uiState,
                            onToggleAutoCheck = viewModel::setAutoUpdateCheckEnabled,
                            onRepoChanged = viewModel::setGithubRepo,
                            onCheckNow = viewModel::checkForUpdates,
                        )
                    }
                }
            }
        }
    }

    UpdateDialog(
        state = uiState.updateState,
        onDownload = viewModel::downloadUpdate,
        onRequestInstallPermission = { context.safeLaunchSettings(viewModel.installPermissionIntent()) },
        onInstallApk = viewModel::launchInstallFromPath,
        onSkipVersion = viewModel::skipUpdateVersion,
        onDismiss = viewModel::dismissUpdateDialog,
    )
}

@Composable
private fun AdaptiveSettingsBlock(
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth(),
        ) {
            content()
        }
    }
}

@Composable
private fun InsetRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 56.dp, end = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
    )
}

@Composable
private fun SectionRowDivider() {
    HorizontalDivider(
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
    )
}

@Composable
private fun ReliabilityListRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isHealthy: Boolean,
    actionLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isHealthy) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.error
            },
            modifier = Modifier.size(24.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (isHealthy) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
        }
        if (isHealthy) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Ready",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.size(20.dp),
            )
        } else {
            FilledTonalButton(
                onClick = onClick,
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun AppUpdatesCard(
    uiState: SettingsUiState,
    onToggleAutoCheck: (Boolean) -> Unit,
    onRepoChanged: (String) -> Unit,
    onCheckNow: () -> Unit,
) {
    var repoText by remember(uiState.settings.githubRepo) { mutableStateOf(uiState.settings.githubRepo) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(TestTags.SETTINGS_UPDATE_CARD),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SystemUpdate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Klok v${uiState.currentVersionName}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                    )
                    val statusSubtitle = when (val st = uiState.updateState) {
                        UpdateState.Checking -> "Checking\u2026"
                        UpdateState.UpToDate -> "Up to date \u00B7 ${uiState.effectiveGithubRepo}"
                        UpdateState.NotConfigured -> "No repository set"
                        is UpdateState.Available -> "v${st.release.versionName} available"
                        is UpdateState.Failed -> st.message.ifBlank { "Check failed" }
                        else -> "${uiState.effectiveGithubRepo} \u00B7 App updates"
                    }
                    Text(
                        text = statusSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Auto-check",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = uiState.settings.autoUpdateCheckEnabled,
                    onCheckedChange = onToggleAutoCheck,
                )
            }

            OutlinedTextField(
                value = repoText,
                onValueChange = {
                    repoText = it
                    onRepoChanged(it)
                },
                label = { Text("GitHub repo") },
                placeholder = { Text(uiState.defaultGithubRepo.ifBlank { "owner/repo" }) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
            )

            FilledTonalButton(
                onClick = onCheckNow,
                enabled = uiState.updateState !is UpdateState.Checking &&
                    uiState.updateState !is UpdateState.Downloading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag(TestTags.SETTINGS_CHECK_UPDATE_BUTTON),
                shape = RoundedCornerShape(50),
            ) {
                if (uiState.updateState is UpdateState.Checking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Checking\u2026")
                } else {
                    Text("Check for updates", fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

private fun Context.safeLaunchSettings(intent: Intent) {
    val launched = runCatching {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        true
    }.getOrDefault(false)
    if (!launched) {
        runCatching {
            val fallback = Intent(android.provider.Settings.ACTION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(fallback)
        }
    }
}
