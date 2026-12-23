package com.sevenstudio.klok.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AlarmOn
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sevenstudio.klok.engine.PublicHolidayCalendar
import com.sevenstudio.klok.model.DismissMethod
import com.sevenstudio.klok.model.ReliabilityStatus
import com.sevenstudio.klok.model.ThemeMode
import com.sevenstudio.klok.model.UpdateState
import com.sevenstudio.klok.model.VolumeButtonAction
import com.sevenstudio.klok.model.WeatherCity
import com.sevenstudio.klok.model.WeatherProvider
import com.sevenstudio.klok.ui.common.ConnectedButtonGroupRow
import com.sevenstudio.klok.ui.common.SectionLabel
import com.sevenstudio.klok.ui.common.SunriseMinutesPicker
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.VibrationPatternPicker
import com.sevenstudio.klok.ui.ringing.WeatherPreviewActivity
import com.sevenstudio.klok.ui.ringing.formatCompactLabel
import com.sevenstudio.klok.ui.theme.LocalCadenceDarkTheme
import kotlin.math.roundToInt

private data class ReliabilityCheckItem(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val isHealthy: Boolean,
    val actionLabel: String,
    val testTag: String,
    val onClick: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val layoutDirection = LocalLayoutDirection.current
    val darkTheme = LocalCadenceDarkTheme.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showAllReliabilityChecks by remember { mutableStateOf(false) }
    var showHolidayCountrySheet by remember { mutableStateOf(false) }
    var showWeatherCitySheet by remember { mutableStateOf(false) }
    var showWeatherProviderSheet by remember { mutableStateOf(false) }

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

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .testTag(TestTags.SETTINGS_SCREEN),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = "Settings",
                        fontWeight = FontWeight.Normal,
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
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = RoundedCornerShape(28.dp),
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    actionColor = MaterialTheme.colorScheme.inversePrimary,
                    dismissActionContentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        },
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
                                    text = status.criticalIssueCount.let { count ->
                                        "$count critical permission${if (count > 1) "s" else ""} needed"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                }
            }

            // Collapsible Reliability Card:
            // - Healthy: single green check row, expandable on tap
            // - Unhealthy: failing checks shown immediately + toggle for passing checks
            item(key = "reliability_section") {
                AdaptiveSettingsBlock {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionLabel(text = "Reliability")

                        ReliabilityCollapsibleCard(
                            status = status,
                            darkTheme = darkTheme,
                            expanded = showAllReliabilityChecks,
                            onToggleExpanded = { showAllReliabilityChecks = !showAllReliabilityChecks },
                            checks = buildReliabilityChecks(
                                status = status,
                                context = context,
                                viewModel = viewModel,
                            ),
                        )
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
                                    ConnectedButtonGroupRow(
                                        options = listOf(
                                            VolumeButtonAction.SNOOZE to "Snooze",
                                            VolumeButtonAction.DISMISS to "Dismiss",
                                            VolumeButtonAction.ADJUST_VOLUME to "Volume",
                                            VolumeButtonAction.DO_NOTHING to "Off",
                                        ),
                                        selected = uiState.settings.volumeButtonAction,
                                        onSelect = viewModel::setVolumeButtonAction,
                                    )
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
                                    ConnectedButtonGroupRow(
                                        options = listOf(
                                            DismissMethod.TAP to "Tap",
                                            DismissMethod.SLIDE to "Slide",
                                            DismissMethod.HOLD to "Hold 2s",
                                            DismissMethod.MATH_EASY to "Math",
                                        ),
                                        selected = uiState.settings.dismissMethod,
                                        onSelect = viewModel::setDismissMethod,
                                    )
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
                                    ConnectedButtonGroupRow(
                                        options = listOf(0 to "Off", 3 to "3m", 5 to "5m", 10 to "10m"),
                                        selected = uiState.settings.wakeUpCheckMinutes,
                                        onSelect = viewModel::setWakeUpCheckMinutes,
                                        itemTestTag = { TestTags.wakeUpCheckChip(it) },
                                    )
                                }

                                SectionRowDivider()

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Show next alarm", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = "Silent upcoming notification",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = uiState.settings.showNextAlarmNotification,
                                        onCheckedChange = viewModel::setShowNextAlarmNotification,
                                        modifier = Modifier.testTag(TestTags.SETTINGS_SHOW_NEXT_ALARM_SWITCH),
                                    )
                                }

                                AnimatedVisibility(
                                    visible = uiState.settings.showNextAlarmNotification,
                                    enter = expandVertically(
                                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                                    ) + fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
                                    exit = shrinkVertically(
                                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                                    ) + fadeOut(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(top = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text("Upcoming lead time", style = MaterialTheme.typography.titleSmall)
                                        ConnectedButtonGroupRow(
                                            options = listOf(0 to "Off", 15 to "15m", 30 to "30m", 60 to "60m"),
                                            selected = uiState.settings.preAlarmNotificationMinutes,
                                            onSelect = viewModel::setPreAlarmNotificationMinutes,
                                        )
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

                                // Public Holidays searchable country picker row
                                val holidayDisplay = PublicHolidayCalendar.displayNameForCode(
                                    uiState.settings.holidayCountryCode,
                                ).ifBlank { "Off" }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { showHolidayCountrySheet = true }
                                        .padding(vertical = 4.dp)
                                        .testTag(TestTags.SETTINGS_HOLIDAY_COUNTRY_ROW),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Public,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Public holidays", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = holidayDisplay,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                    ConnectedButtonGroupRow(
                                        options = listOf(
                                            5 to "5m",
                                            10 to "10m",
                                            15 to "15m",
                                            30 to "30m",
                                            0 to "Off",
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

            // Appearance (Dynamic Color toggle, Clock format, Weather Backdrop opt-in)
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
                                    ConnectedButtonGroupRow(
                                        options = ThemeMode.entries.map { it to it.displayName },
                                        selected = uiState.settings.themeMode,
                                        onSelect = viewModel::setThemeMode,
                                    )
                                }

                                SectionRowDivider()

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Dynamic color", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = "Match wallpaper palette",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = uiState.settings.useDynamicColor,
                                        onCheckedChange = viewModel::setUseDynamicColor,
                                        modifier = Modifier.testTag(TestTags.SETTINGS_DYNAMIC_COLOR_SWITCH),
                                    )
                                }

                                SectionRowDivider()

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Clock format", style = MaterialTheme.typography.titleSmall)
                                    ConnectedButtonGroupRow(
                                        options = listOf(
                                            null to "System",
                                            false to "12h",
                                            true to "24h",
                                        ),
                                        selected = uiState.settings.use24HourFormat,
                                        onSelect = viewModel::setUse24HourFormat,
                                    )
                                }

                                SectionRowDivider()

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Weather backdrop", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = "Ringing screen & hero",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = uiState.settings.weatherBackdropEnabled,
                                        onCheckedChange = viewModel::setWeatherBackdropEnabled,
                                        modifier = Modifier.testTag(TestTags.SETTINGS_WEATHER_SWITCH),
                                    )
                                }

                                AnimatedVisibility(
                                    visible = uiState.settings.weatherBackdropEnabled,
                                    enter = expandVertically(
                                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                                    ) + fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
                                    exit = shrinkVertically(
                                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                                    ) + fadeOut(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        val weatherCityLabel = when {
                                            uiState.settings.weatherUseCurrentLocation && uiState.settings.weatherCityName.isNotBlank() ->
                                                "${uiState.settings.weatherCityName} (Current)"
                                            uiState.settings.weatherUseCurrentLocation -> "Current location"
                                            uiState.settings.weatherCityName.isNotBlank() -> uiState.settings.weatherCityName
                                            else -> "Choose city or location"
                                        }
                                        val cachedSummary = uiState.currentWeather?.formatCompactLabel()
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { showWeatherCitySheet = true }
                                                .padding(vertical = 4.dp)
                                                .testTag(TestTags.SETTINGS_WEATHER_CITY_ROW),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (uiState.settings.weatherUseCurrentLocation) {
                                                    Icons.Rounded.MyLocation
                                                } else {
                                                    Icons.Rounded.LocationCity
                                                },
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp),
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Location", style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    text = if (!cachedSummary.isNullOrBlank() &&
                                                        (uiState.settings.weatherCityName.isNotBlank() || uiState.settings.weatherUseCurrentLocation)
                                                    ) {
                                                        "$weatherCityLabel \u00B7 $cachedSummary"
                                                    } else {
                                                        weatherCityLabel
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.Rounded.ChevronRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }

                                        SectionRowDivider()

                                        val provider = uiState.settings.weatherProvider
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { showWeatherProviderSheet = true }
                                                .padding(vertical = 4.dp)
                                                .testTag(TestTags.SETTINGS_WEATHER_PROVIDER_ROW),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Cloud,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp),
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Weather source", style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    text = "${provider.displayName} \u00B7 ${provider.subtitle}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.Rounded.ChevronRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }

                                        SectionRowDivider()

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable {
                                                    context.startActivity(Intent(context, WeatherPreviewActivity::class.java))
                                                }
                                                .padding(vertical = 4.dp)
                                                .testTag(TestTags.SETTINGS_WEATHER_PREVIEW_ROW),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Visibility,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp),
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Preview scenes", style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    text = "See every weather and time of day",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.Rounded.ChevronRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // App Updates (Hardcoded 7sStudio/klok GitHub Releases)
            item(key = "updates_section") {
                AdaptiveSettingsBlock {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionLabel(text = "Updates")

                        AppUpdatesCard(
                            uiState = uiState,
                            onToggleAutoCheck = viewModel::setAutoUpdateCheckEnabled,
                            onCheckNow = viewModel::checkForUpdates,
                        )
                    }
                }
            }
        }
    }

    if (showHolidayCountrySheet) {
        HolidayCountryPickerSheet(
            selectedCode = uiState.settings.holidayCountryCode.uppercase(),
            onSelect = { code ->
                viewModel.setHolidayCountryCode(code)
                showHolidayCountrySheet = false
            },
            onDismiss = { showHolidayCountrySheet = false },
        )
    }

    if (showWeatherCitySheet) {
        WeatherCityPickerSheet(
            currentCityName = uiState.settings.weatherCityName,
            results = uiState.citySearchResults,
            isSearching = uiState.isSearchingCities,
            isLocating = uiState.isLocatingCity,
            locationFeedback = uiState.locationFeedback,
            onQueryChange = { viewModel.searchWeatherCities(it) },
            onSearchImmediate = { viewModel.searchWeatherCities(it, debounceMs = 0L) },
            onUseCurrentLocation = {
                viewModel.useCurrentLocation(
                    onResolved = { showWeatherCitySheet = false },
                )
            },
            onOpenLocationSettings = {
                context.safeLaunchSettings(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            },
            onLocationPermissionDenied = viewModel::onLocationPermissionDenied,
            onSelectCity = { city ->
                viewModel.selectWeatherCity(city)
                showWeatherCitySheet = false
            },
            onClearCity = {
                viewModel.selectWeatherCity(null)
                showWeatherCitySheet = false
            },
            onDismiss = {
                viewModel.clearWeatherCitySearch()
                showWeatherCitySheet = false
            },
        )
    }

    if (showWeatherProviderSheet) {
        WeatherProviderPickerSheet(
            selected = uiState.settings.weatherProvider,
            onSelect = { provider ->
                viewModel.setWeatherProvider(provider)
                showWeatherProviderSheet = false
            },
            onDismiss = { showWeatherProviderSheet = false },
        )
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

private fun buildReliabilityChecks(
    status: ReliabilityStatus,
    context: Context,
    viewModel: SettingsViewModel,
): List<ReliabilityCheckItem> {
    val volumeOk = !status.isAlarmVolumeLow || status.alarmVolumeFloorEnabled
    val volumeSubtitle = buildString {
        append("Alarm ${status.alarmVolumePercent}%")
        if (status.isDndActive) append(" \u00B7 DND on")
    }
    return listOf(
        ReliabilityCheckItem(
            icon = Icons.Rounded.AlarmOn,
            title = "Exact alarms",
            subtitle = if (status.canScheduleExactAlarms) "Allowed" else "Needs permission",
            isHealthy = status.canScheduleExactAlarms,
            actionLabel = "Allow",
            testTag = TestTags.RELIABILITY_EXACT_CARD,
            onClick = { context.safeLaunchSettings(viewModel.exactAlarmSettingsIntent()) },
        ),
        ReliabilityCheckItem(
            icon = Icons.Rounded.NotificationsActive,
            title = "Notifications",
            subtitle = if (status.notificationsEnabled) "DND bypass ready" else "Needs permission",
            isHealthy = status.notificationsEnabled,
            actionLabel = "Allow",
            testTag = TestTags.RELIABILITY_NOTIFICATIONS_CARD,
            onClick = { context.safeLaunchSettings(viewModel.notificationSettingsIntent()) },
        ),
        ReliabilityCheckItem(
            icon = Icons.Rounded.Fullscreen,
            title = "Lock screen alerts",
            subtitle = if (status.canUseFullScreenIntent) "Full-screen ready" else "Needs permission",
            isHealthy = status.canUseFullScreenIntent,
            actionLabel = "Allow",
            testTag = TestTags.RELIABILITY_FULLSCREEN_CARD,
            onClick = { context.safeLaunchSettings(viewModel.fullScreenIntentSettingsIntent()) },
        ),
        ReliabilityCheckItem(
            icon = if (status.isDndActive) Icons.Rounded.DoNotDisturbOn else Icons.AutoMirrored.Rounded.VolumeUp,
            title = "DND & volume",
            subtitle = volumeSubtitle,
            isHealthy = volumeOk,
            actionLabel = "Fix",
            testTag = TestTags.RELIABILITY_SOUND_DND_CARD,
            onClick = { context.safeLaunchSettings(viewModel.soundSettingsIntent()) },
        ),
        ReliabilityCheckItem(
            icon = Icons.Rounded.BatteryChargingFull,
            title = "Battery",
            subtitle = if (status.ignoringBatteryOptimizations) "Unrestricted" else "Battery restricted",
            isHealthy = status.ignoringBatteryOptimizations,
            actionLabel = "Fix",
            testTag = TestTags.RELIABILITY_BATTERY_CARD,
            onClick = { context.safeLaunchSettings(viewModel.batteryOptimizationSettingsIntent()) },
        ),
        ReliabilityCheckItem(
            icon = Icons.Rounded.DoNotDisturbOn,
            title = "Total silence",
            subtitle = when {
                status.canRingInTotalSilence -> "Rings there too"
                status.needsRestrictedSettingsHelp ->
                    "Denied? In App info, tap the three dots, then Allow restricted settings"
                else -> "Alarms make no sound there"
            },
            isHealthy = status.canRingInTotalSilence,
            actionLabel = "Allow",
            testTag = TestTags.RELIABILITY_TOTAL_SILENCE_CARD,
            onClick = { context.safeLaunchSettings(viewModel.totalSilenceSettingsIntent()) },
        ),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReliabilityCollapsibleCard(
    status: ReliabilityStatus,
    darkTheme: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    checks: List<ReliabilityCheckItem>,
) {
    val healthyGreen = if (darkTheme) Color(0xFF81C784) else Color(0xFF2E7D32)
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "reliabilityChevron",
    )

    val failingChecks = remember(checks) { checks.filter { !it.isHealthy } }
    val passingChecks = remember(checks) { checks.filter { it.isHealthy } }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (status.isFullyHealthy) {
                // Collapsed single healthy summary row with green check
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onToggleExpanded)
                        .padding(horizontal = 16.dp, vertical = 16.dp)
                        .testTag(TestTags.SETTINGS_RELIABILITY_TOGGLE),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = healthyGreen,
                        modifier = Modifier.size(24.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "All checks passing",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${checks.size} of ${checks.size} ready",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Collapse checks" else "Show all checks",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.rotate(chevronRotation),
                    )
                }

                AnimatedVisibility(
                    visible = expanded,
                    enter = expandVertically(
                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                    ) + fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
                    exit = shrinkVertically(
                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                    ) + fadeOut(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        checks.forEach { item ->
                            InsetRowDivider()
                            ReliabilityListRow(
                                item = item,
                                healthyTint = healthyGreen,
                            )
                        }
                    }
                }
            } else {
                // Show failing checks directly at the top
                failingChecks.forEachIndexed { idx, item ->
                    if (idx > 0) InsetRowDivider()
                    ReliabilityListRow(
                        item = item,
                        healthyTint = healthyGreen,
                    )
                }

                if (passingChecks.isNotEmpty()) {
                    InsetRowDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onToggleExpanded)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag(TestTags.SETTINGS_RELIABILITY_TOGGLE),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (expanded) {
                                "Hide passing checks"
                            } else {
                                "Show ${passingChecks.size} passing"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(20.dp)
                                .rotate(chevronRotation),
                        )
                    }

                    AnimatedVisibility(
                        visible = expanded,
                        enter = expandVertically(
                            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                        ) + fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
                        exit = shrinkVertically(
                            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                        ) + fadeOut(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            passingChecks.forEach { item ->
                                InsetRowDivider()
                                ReliabilityListRow(
                                    item = item,
                                    healthyTint = healthyGreen,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HolidayCountryPickerSheet(
    selectedCode: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }

    val filteredCountries = remember(query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            PublicHolidayCalendar.SUPPORTED_COUNTRIES
        } else {
            PublicHolidayCalendar.SUPPORTED_COUNTRIES.filter { option ->
                option.name.contains(trimmed, ignoreCase = true) ||
                    option.code.contains(trimmed, ignoreCase = true)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag(TestTags.SETTINGS_HOLIDAY_COUNTRY_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Public holidays",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search country") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (query.isBlank() || "off".contains(query.trim(), ignoreCase = true)) {
                    item(key = "country_off") {
                        HolidayCountryOptionRow(
                            title = "Off",
                            code = "",
                            selected = selectedCode.isBlank(),
                            onClick = { onSelect("") },
                        )
                    }
                }
                items(
                    items = filteredCountries,
                    key = { it.code },
                ) { option ->
                    HolidayCountryOptionRow(
                        title = option.name,
                        code = option.code,
                        selected = selectedCode.equals(option.code, ignoreCase = true),
                        onClick = { onSelect(option.code) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HolidayCountryOptionRow(
    title: String,
    code: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(TestTags.holidayCountryChip(code)),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            Color.Transparent
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.weight(1f),
            )
            if (code.isNotBlank()) {
                Text(
                    text = code,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WeatherCityPickerSheet(
    currentCityName: String,
    results: List<WeatherCity>,
    isSearching: Boolean,
    isLocating: Boolean,
    locationFeedback: LocationFeedback?,
    onQueryChange: (String) -> Unit,
    onSearchImmediate: (String) -> Unit,
    onUseCurrentLocation: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onLocationPermissionDenied: () -> Unit,
    onSelectCity: (WeatherCity) -> Unit,
    onClearCity: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            onUseCurrentLocation()
        } else {
            onLocationPermissionDenied()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag(TestTags.SETTINGS_WEATHER_CITY_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Weather location",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                if (currentCityName.isNotBlank()) {
                    TextButton(onClick = onClearCity) {
                        Text("Clear")
                    }
                }
            }

            // 1-tap Coarse Current Location CTA
            FilledTonalButton(
                onClick = {
                    val hasPermission = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasPermission) {
                        onUseCurrentLocation()
                    } else {
                        locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    }
                },
                enabled = !isLocating,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag(TestTags.SETTINGS_WEATHER_USE_LOCATION_BUTTON),
                shape = RoundedCornerShape(16.dp),
            ) {
                if (isLocating) {
                    ContainedLoadingIndicator(modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Locating\u2026")
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Use current location", fontWeight = FontWeight.Medium)
                }
            }

            if (locationFeedback != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = locationFeedback.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        if (locationFeedback.showOpenLocationSettings) {
                            TextButton(
                                onClick = onOpenLocationSettings,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "Open settings",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    onQueryChange(it)
                },
                placeholder = { Text("Search city (e.g. Paris, Algiers)") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isSearching) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    query = ""
                                    onQueryChange("")
                                },
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear")
                            }
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = { onSearchImmediate(query) },
                ),
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            // Fixed-height results container so the sheet never shifts or jumps while typing
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp),
            ) {
                when {
                    isSearching -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            ContainedLoadingIndicator()
                        }
                    }
                    results.isNotEmpty() -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(
                                items = results,
                                key = { "${it.name}_${it.country}_${it.latitude}_${it.longitude}" },
                            ) { city ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { onSelectCity(city) },
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = city.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        if (city.country.isNotBlank()) {
                                            Text(
                                                text = city.country,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    query.trim().length >= 2 -> {
                        Text(
                            text = "No matching cities",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                    else -> {
                        Text(
                            text = "Type a city name or use approximate location",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WeatherProviderPickerSheet(
    selected: WeatherProvider,
    onSelect: (WeatherProvider) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag(TestTags.SETTINGS_WEATHER_PROVIDER_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Weather source",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 4.dp),
            )

            WeatherProvider.entries.forEach { provider ->
                val isSelected = provider == selected
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSelect(provider) }
                        .testTag(TestTags.weatherProviderOption(provider.name)),
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = provider.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                            Text(
                                text = provider.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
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
    item: ReliabilityCheckItem,
    healthyTint: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = item.onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(item.testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = null,
            tint = if (item.isHealthy) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.error
            },
            modifier = Modifier.size(24.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (item.isHealthy) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
        }
        if (item.isHealthy) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Ready",
                tint = healthyTint,
                modifier = Modifier.size(20.dp),
            )
        } else {
            FilledTonalButton(
                onClick = item.onClick,
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(item.actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AppUpdatesCard(
    uiState: SettingsUiState,
    onToggleAutoCheck: (Boolean) -> Unit,
    onCheckNow: () -> Unit,
) {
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
                    ContainedLoadingIndicator(
                        modifier = Modifier.size(24.dp),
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
