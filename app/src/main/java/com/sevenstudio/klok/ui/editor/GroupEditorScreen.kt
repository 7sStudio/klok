package com.sevenstudio.klok.ui.editor

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sevenstudio.klok.R
import com.sevenstudio.klok.engine.PublicHolidayCalendar
import com.sevenstudio.klok.model.GroupPreset
import com.sevenstudio.klok.ui.common.ExpressiveChoiceChipRow
import com.sevenstudio.klok.ui.common.GroupColorPicker
import com.sevenstudio.klok.ui.common.GroupIconBadge
import com.sevenstudio.klok.ui.common.GroupIconPicker
import com.sevenstudio.klok.ui.common.ProgressiveVolumeSection
import com.sevenstudio.klok.ui.common.RepeatSchedulePicker
import com.sevenstudio.klok.ui.common.RingtoneUtils
import com.sevenstudio.klok.ui.common.SectionLabel
import com.sevenstudio.klok.ui.common.SunriseMinutesPicker
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.TimeFormatting
import com.sevenstudio.klok.ui.common.VibrationPatternPicker
import com.sevenstudio.klok.ui.common.hasGroupVisualIcon
import com.sevenstudio.klok.ui.common.rememberSoundDisplayName
import com.sevenstudio.klok.ui.theme.LocalCadenceDarkTheme
import com.sevenstudio.klok.ui.theme.toAccentPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupEditorScreen(
    viewModel: GroupEditorViewModel,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isPreviewing by viewModel.isPreviewing.collectAsStateWithLifecycle()
    val darkTheme = LocalCadenceDarkTheme.current
    val palette = uiState.color.toAccentPalette(darkTheme)
    val layoutDirection = LocalLayoutDirection.current
    var showDeleteConfirmation by remember { mutableStateOf(false) }

    DisposableEffect(viewModel) {
        onDispose { viewModel.stopSoundPreview() }
    }

    val ringtoneLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.updateSoundUri(RingtoneUtils.parseRingtonePickerResult(result.data))
        }
    }

    LaunchedEffect(uiState.isDone) {
        if (uiState.isDone) {
            onNavigateBack()
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag(TestTags.GROUP_EDITOR_SCREEN),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (uiState.isEditMode) "Edit group" else "New group",
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (uiState.isEditMode) {
                        IconButton(
                            onClick = { showDeleteConfirmation = true },
                            modifier = Modifier.testTag(TestTags.GROUP_EDITOR_DELETE_BUTTON),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete group",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 2.dp) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Button(
                        onClick = viewModel::save,
                        enabled = uiState.canSave,
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag(TestTags.GROUP_EDITOR_SAVE_BUTTON),
                        shape = CircleShape,
                    ) {
                        Text(
                            text = if (uiState.isEditMode) "Save" else "Create group",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        val listContentPadding = PaddingValues(
            start = innerPadding.calculateStartPadding(layoutDirection) + 16.dp,
            end = innerPadding.calculateEndPadding(layoutDirection) + 16.dp,
            top = innerPadding.calculateTopPadding() + 8.dp,
            bottom = innerPadding.calculateBottomPadding() + 24.dp,
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding),
            contentPadding = listContentPadding,
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!uiState.isEditMode) {
                item(key = "presets") {
                    AdaptiveEditorBlock {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionLabel(text = "Templates")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                GroupPreset.entries.forEach { preset ->
                                    val presetPalette = preset.color.toAccentPalette(darkTheme)
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(18.dp))
                                            .clickable { viewModel.createFromPreset(preset) },
                                        shape = RoundedCornerShape(18.dp),
                                        color = presetPalette.cardTint,
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                text = preset.displayName,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            Text(
                                                text = "${preset.times.size} alarms \u00B7 ${preset.schedule.shortLabel()}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "preview_and_name") {
                AdaptiveEditorBlock {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            color = palette.cardTint,
                        ) {
                            Row(
                                modifier = Modifier.padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                if (hasGroupVisualIcon(uiState.icon, uiState.customEmoji)) {
                                    GroupIconBadge(
                                        icon = uiState.icon,
                                        customEmoji = uiState.customEmoji,
                                        accentColor = uiState.color,
                                        size = 44.dp,
                                    )
                                }
                                Column {
                                    Text(
                                        text = uiState.name.ifBlank { "Untitled group" },
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "${uiState.defaultSchedule.shortLabel()} \u00B7 Snooze ${uiState.defaultSnoozeMinutes}m",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = uiState.name,
                            onValueChange = viewModel::updateName,
                            label = { Text("Group name") },
                            placeholder = { Text("e.g. Workday Morning") },
                            isError = uiState.errorMessage != null,
                            supportingText = uiState.errorMessage?.let { { Text(it) } },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(TestTags.GROUP_EDITOR_NAME_FIELD),
                            shape = RoundedCornerShape(16.dp),
                        )
                    }
                }
            }

            item(key = "color_and_icon") {
                AdaptiveEditorBlock {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SectionLabel(text = "Color")
                            GroupColorPicker(
                                selectedColor = uiState.color,
                                onColorSelected = viewModel::updateColor,
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SectionLabel(text = "Icon")
                            GroupIconPicker(
                                selectedIcon = uiState.icon,
                                accentColor = uiState.color,
                                onIconSelected = viewModel::updateIcon,
                            )
                            OutlinedTextField(
                                value = uiState.customEmoji,
                                onValueChange = viewModel::updateCustomEmoji,
                                label = { Text("Custom emoji (optional)") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(TestTags.GROUP_EDITOR_CUSTOM_EMOJI_FIELD),
                                shape = RoundedCornerShape(16.dp),
                            )
                        }
                    }
                }
            }

            item(key = "repeat") {
                AdaptiveEditorBlock {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionLabel(text = "Repeat")
                        RepeatSchedulePicker(
                            schedule = uiState.defaultSchedule,
                            onScheduleChange = viewModel::updateSchedule,
                            accentColor = palette.accent,
                            onAccentColor = palette.onAccent,
                        )
                    }
                }
            }

            item(key = "progressive_volume") {
                AdaptiveEditorBlock {
                    ProgressiveVolumeSection(
                        enabled = uiState.progressiveVolumeEnabled,
                        startPercent = uiState.progressiveStartPercent,
                        maxPercent = uiState.progressiveMaxPercent,
                        rampSeconds = uiState.defaultCrescendoSeconds,
                        onEnabledChange = viewModel::updateProgressiveVolumeEnabled,
                        onStartPercentChange = viewModel::updateProgressiveStartPercent,
                        onMaxPercentChange = viewModel::updateProgressiveMaxPercent,
                        onRampSecondsChange = viewModel::updateCrescendoSeconds,
                        isPreviewing = isPreviewing,
                        previewEnabled = !RingtoneUtils.isSilent(uiState.defaultSoundUri),
                        onTogglePreview = viewModel::toggleSoundPreview,
                    )
                }
            }

            item(key = "snooze") {
                AdaptiveEditorBlock {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Snooze", style = MaterialTheme.typography.titleSmall)
                                ExpressiveChoiceChipRow(
                                    options = listOf(5 to "5m", 9 to "9m", 10 to "10m", 15 to "15m"),
                                    selected = uiState.defaultSnoozeMinutes,
                                    onSelect = viewModel::updateSnoozeMinutes,
                                )
                            }

                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Shorten each snooze", style = MaterialTheme.typography.titleSmall)
                                    if (uiState.decreasingSnoozeEnabled) {
                                        Text(
                                            text = TimeFormatting.formatDecreasingSnoozePreview(uiState.defaultSnoozeMinutes),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                Switch(
                                    checked = uiState.decreasingSnoozeEnabled,
                                    onCheckedChange = viewModel::updateDecreasingSnoozeEnabled,
                                    modifier = Modifier.testTag(TestTags.GROUP_EDITOR_DECREASING_SNOOZE_SWITCH),
                                )
                            }

                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Max snoozes", style = MaterialTheme.typography.titleSmall)
                                ExpressiveChoiceChipRow(
                                    options = listOf(1 to "1", 3 to "3", 5 to "5", 0 to "Unlimited"),
                                    selected = uiState.defaultMaxSnoozeCount,
                                    onSelect = viewModel::updateMaxSnoozeCount,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "sound_and_wake") {
                AdaptiveEditorBlock {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            val isSilent = RingtoneUtils.isSilent(uiState.defaultSoundUri)
                            val soundDisplayName = rememberSoundDisplayName(uiState.defaultSoundUri)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        runCatching {
                                            ringtoneLauncher.launch(
                                                RingtoneUtils.buildAlarmRingtonePickerIntent(
                                                    currentUri = uiState.defaultSoundUri,
                                                    title = "Group alarm sound",
                                                )
                                            )
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(
                                        id = if (isSilent) R.drawable.ic_alarm_silent else R.drawable.ic_alarm_sound,
                                    ),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Sound", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = soundDisplayName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                FilterChip(
                                    selected = isSilent,
                                    onClick = {
                                        viewModel.updateSoundUri(if (isSilent) null else RingtoneUtils.SILENT_URI)
                                    },
                                    label = { Text("Silent", style = MaterialTheme.typography.labelMedium) },
                                    shape = RoundedCornerShape(12.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Vibration,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Text(
                                    text = "Vibrate",
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    checked = uiState.defaultVibrate,
                                    onCheckedChange = viewModel::updateVibrate,
                                )
                            }

                            if (uiState.defaultVibrate) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "Vibration pattern",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    VibrationPatternPicker(
                                        selected = uiState.vibrationPattern,
                                        onSelect = viewModel::updateVibrationPattern,
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RecordVoiceOver,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Text(
                                    text = "Read time aloud",
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    checked = uiState.spokenTimeEnabled,
                                    onCheckedChange = viewModel::updateSpokenTimeEnabled,
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.EventBusy,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Skip public holidays", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = if (uiState.holidayCountryCode.isNotBlank()) {
                                            val countryName = PublicHolidayCalendar.displayNameForCode(
                                                uiState.holidayCountryCode,
                                            ).ifBlank { uiState.holidayCountryCode }
                                            "$countryName calendar"
                                        } else {
                                            "Set country in Settings"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = uiState.skipPublicHolidays,
                                    onCheckedChange = viewModel::updateSkipPublicHolidays,
                                    modifier = Modifier.testTag(TestTags.GROUP_EDITOR_HOLIDAY_SWITCH),
                                )
                            }
                        }
                    }
                }
            }

            item(key = "sunrise") {
                AdaptiveEditorBlock {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WbSunny,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text("Gentle sunrise", style = MaterialTheme.typography.titleSmall)
                            }
                            SunriseMinutesPicker(
                                selectedMinutes = uiState.sunriseMinutes,
                                onSelect = viewModel::updateSunriseMinutes,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            modifier = Modifier.testTag(TestTags.DELETE_GROUP_CONFIRM_DIALOG),
            title = { Text("Delete \"${uiState.name.ifBlank { "Group" }}\"?", fontWeight = FontWeight.SemiBold) },
            text = {
                Text("Deletes this group and its alarms.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmation = false
                        viewModel.deleteGroup()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmation = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun AdaptiveEditorBlock(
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
