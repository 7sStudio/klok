package com.sevenstudio.klok.ui.editor

import android.app.Activity
import android.media.RingtoneManager
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sevenstudio.klok.R
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.VibrationPattern
import com.sevenstudio.klok.ui.common.ExpressiveChoiceChipRow
import com.sevenstudio.klok.ui.common.ProgressiveVolumeSection
import com.sevenstudio.klok.ui.common.RepeatSchedulePicker
import com.sevenstudio.klok.ui.common.RingtoneUtils
import com.sevenstudio.klok.ui.common.SectionLabel
import com.sevenstudio.klok.ui.common.SingleRowChoiceChipRow
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.rememberSoundDisplayName
import com.sevenstudio.klok.ui.common.toVectorIcon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmEditorScreen(
    viewModel: AlarmEditorViewModel,
    settings: AppSettings,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isPreviewing by viewModel.isPreviewing.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val use24Hour = settings.use24HourFormat ?: DateFormat.is24HourFormat(context)
    var useKeyboardMode by remember { mutableStateOf(false) }

    DisposableEffect(viewModel) {
        onDispose { viewModel.stopSoundPreview() }
    }

    val ringtoneLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val parsed = RingtoneUtils.parseRingtonePickerResult(result.data)
            viewModel.updateSoundUriOverride(parsed)
        }
    }

    LaunchedEffect(uiState.isDone) {
        if (uiState.isDone) {
            onNavigateBack()
        }
    }

    key(uiState.pickerResetKey, use24Hour) {
        val timePickerState = rememberTimePickerState(
            initialHour = uiState.hour,
            initialMinute = uiState.minute,
            is24Hour = use24Hour,
        )

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag(TestTags.ALARM_EDITOR_SCREEN),
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = if (uiState.isEditMode) "Edit alarm" else "New alarm",
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { useKeyboardMode = !useKeyboardMode },
                            modifier = Modifier.testTag(TestTags.ALARM_EDITOR_TIME_MODE_TOGGLE),
                        ) {
                            Icon(
                                imageVector = if (useKeyboardMode) Icons.Rounded.Schedule else Icons.Rounded.Keyboard,
                                contentDescription = if (useKeyboardMode) "Use clock dial" else "Type time with keyboard",
                            )
                        }
                        if (uiState.isEditMode) {
                            IconButton(
                                onClick = viewModel::deleteAlarm,
                                modifier = Modifier.testTag(TestTags.ALARM_EDITOR_DELETE_BUTTON),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete alarm",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    },
                )
            },
            bottomBar = {
                Surface(tonalElevation = 3.dp, shadowElevation = 4.dp) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Button(
                            onClick = {
                                viewModel.save(
                                    currentHour = timePickerState.hour,
                                    currentMinute = timePickerState.minute,
                                )
                            },
                            enabled = uiState.canSave,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag(TestTags.ALARM_EDITOR_SAVE_BUTTON),
                            shape = RoundedCornerShape(18.dp),
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (uiState.isEditMode) "Save" else "Add",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (useKeyboardMode) {
                            TimeInput(state = timePickerState)
                        } else {
                            TimePicker(state = timePickerState)
                        }
                    }
                }

                if (uiState.availableGroups.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionLabel(text = "Group")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            uiState.availableGroups.forEach { gwa ->
                                val vector = gwa.group.icon.toVectorIcon()
                                val emoji = gwa.group.customEmoji?.trim().orEmpty()
                                FilterChip(
                                    selected = uiState.selectedGroupId == gwa.group.id,
                                    onClick = { viewModel.selectGroup(gwa.group.id) },
                                    leadingIcon = when {
                                        emoji.isNotEmpty() -> {
                                            { Text(emoji, fontSize = 14.sp) }
                                        }
                                        vector != null -> {
                                            {
                                                Icon(
                                                    imageVector = vector,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                        else -> null
                                    },
                                    label = { Text(gwa.group.name) },
                                    shape = RoundedCornerShape(14.dp),
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = uiState.label,
                    onValueChange = viewModel::updateLabel,
                    label = { Text("Label") },
                    placeholder = { Text("Optional") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(TestTags.ALARM_EDITOR_LABEL_FIELD),
                    shape = RoundedCornerShape(16.dp),
                )

                val groupDefaultSchedule = uiState.selectedGroup?.defaultSchedule ?: RepeatSchedule.WEEKDAYS
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SectionLabel(
                            text = "Repeat",
                            subtitle = if (uiState.scheduleOverride == null) {
                                "Group (${groupDefaultSchedule.shortLabel()})"
                            } else {
                                "Custom"
                            },
                            modifier = Modifier.weight(1f),
                        )
                        if (uiState.scheduleOverride != null) {
                            TextButton(onClick = viewModel::useGroupDefaultSchedule) {
                                Text("Use group")
                            }
                        }
                    }

                    RepeatSchedulePicker(
                        schedule = uiState.scheduleOverride ?: groupDefaultSchedule,
                        onScheduleChange = { newSchedule ->
                            if (newSchedule == groupDefaultSchedule) {
                                viewModel.useGroupDefaultSchedule()
                            } else {
                                viewModel.updateCustomSchedule(newSchedule)
                            }
                        },
                    )
                }

                val effectiveSoundUri = if (uiState.hasExplicitSoundOverride) {
                    uiState.soundUriOverride
                } else {
                    uiState.selectedGroup?.defaultSoundUri
                }
                val isSilent = RingtoneUtils.isSilent(effectiveSoundUri)

                ProgressiveVolumeSection(
                    enabled = uiState.effectiveProgressiveEnabled,
                    startPercent = uiState.effectiveProgressiveStart,
                    maxPercent = uiState.effectiveProgressiveMax,
                    rampSeconds = uiState.effectiveCrescendoSeconds,
                    onEnabledChange = viewModel::updateProgressiveEnabledOverride,
                    onStartPercentChange = viewModel::updateProgressiveStartOverride,
                    onMaxPercentChange = viewModel::updateProgressiveMaxOverride,
                    onRampSecondsChange = { viewModel.updateCrescendoSecondsOverride(it) },
                    isPreviewing = isPreviewing,
                    previewEnabled = !isSilent,
                    onTogglePreview = viewModel::toggleSoundPreview,
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        val soundDisplay = rememberSoundDisplayName(
                            soundUri = effectiveSoundUri,
                            prefix = if (!uiState.hasExplicitSoundOverride) "Group" else null,
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    runCatching {
                                        ringtoneLauncher.launch(
                                            RingtoneUtils.buildAlarmRingtonePickerIntent(
                                                currentUri = effectiveSoundUri,
                                                title = "Alarm sound",
                                            )
                                        )
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag(TestTags.ALARM_EDITOR_SOUND_BUTTON),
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
                                    text = soundDisplay,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            FilterChip(
                                selected = isSilent,
                                onClick = {
                                    if (isSilent) {
                                        if (RingtoneUtils.isSilent(uiState.selectedGroup?.defaultSoundUri)) {
                                            val defaultUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.toString()
                                            viewModel.updateSoundUriOverride(defaultUri)
                                        } else {
                                            viewModel.clearSoundOverride()
                                        }
                                    } else {
                                        viewModel.updateSoundUriOverride(RingtoneUtils.SILENT_URI)
                                    }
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Vibrate", style = MaterialTheme.typography.titleSmall)
                            }
                            Switch(
                                checked = uiState.effectiveVibrate,
                                onCheckedChange = viewModel::updateVibrate,
                                modifier = Modifier.testTag(TestTags.ALARM_EDITOR_VIBRATE_SWITCH),
                            )
                        }

                        if (uiState.effectiveVibrate) {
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
                                val patternOptions = buildList<Pair<VibrationPattern?, String>> {
                                    add(null to "Group default")
                                    VibrationPattern.entries.forEach { add(it to it.displayName) }
                                }
                                SingleRowChoiceChipRow(
                                    options = patternOptions,
                                    selected = uiState.vibrationPatternOverride,
                                    onSelect = viewModel::updateVibrationPatternOverride,
                                    chipTestTag = { pattern ->
                                        TestTags.vibrationPatternChip(pattern?.name ?: "DEFAULT")
                                    },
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Read time aloud", style = MaterialTheme.typography.titleSmall)
                            }
                            Switch(
                                checked = uiState.effectiveSpokenTime,
                                onCheckedChange = viewModel::updateSpokenTime,
                            )
                        }

                        if (uiState.effectiveSchedule.isOneShot) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoDelete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Delete after ring", style = MaterialTheme.typography.titleSmall)
                                }
                                Switch(
                                    checked = uiState.deleteAfterRing,
                                    onCheckedChange = viewModel::updateDeleteAfterRing,
                                )
                            }
                        }
                    }
                }

                val groupSnooze = uiState.selectedGroup?.defaultSnoozeMinutes ?: 9
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel(text = "Snooze")
                    ExpressiveChoiceChipRow(
                        options = listOf(
                            null to "Group (${groupSnooze}m)",
                            5 to "5 min",
                            9 to "9 min",
                            10 to "10 min",
                            15 to "15 min",
                        ),
                        selected = uiState.snoozeMinutesOverride,
                        onSelect = viewModel::updateSnoozeMinutesOverride,
                    )
                }

                if (uiState.errorMessage != null) {
                    Text(
                        text = uiState.errorMessage!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
