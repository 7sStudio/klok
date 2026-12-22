package com.sevenstudio.klok.ui.editor

import android.app.Activity
import android.media.RingtoneManager
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sevenstudio.klok.R
import com.sevenstudio.klok.contract.AlarmSoundPreviewer
import com.sevenstudio.klok.contract.VibrationPreviewer
import com.sevenstudio.klok.engine.AlarmTimeCalculator
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.VibrationPattern
import com.sevenstudio.klok.ui.common.ExpressiveChoiceChipRow
import com.sevenstudio.klok.ui.common.ProgressiveVolumeSection
import com.sevenstudio.klok.ui.common.RepeatSchedulePicker
import com.sevenstudio.klok.ui.common.RingtoneUtils
import com.sevenstudio.klok.ui.common.SectionLabel
import com.sevenstudio.klok.ui.common.SingleRowChoiceChipRow
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.TimeFormatting
import com.sevenstudio.klok.ui.common.rememberSoundDisplayName
import com.sevenstudio.klok.ui.common.segmentedRowShape
import com.sevenstudio.klok.ui.common.toVectorIcon
import com.sevenstudio.klok.ui.theme.CadenceClockStyles
import com.sevenstudio.klok.ui.theme.LocalCadenceDarkTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalTime
import java.time.ZoneId

private enum class TimePickerInlineMode {
    COLLAPSED,
    KEYBOARD,
    DIAL,
}

private const val STANDALONE_TARGET_ID = -1L

/**
 * Ergonomic Material 3 [ModalBottomSheet] alarm editor right in the Pixel 10 thumb zone:
 * - Compact time header + quick -5m / -1m / +1m / +5m nudge chips + toggleable keypad/dial picker
 * - Label, Group selector (including Quick alarm standalone option), Repeat days,
 *   Progressive Alarm Sound with inline 3s preview, Sound picker (async IO),
 *   Vibration + Pattern picker, Snooze, Spoken Time (TTS), Auto-Delete one-shot
 * - Sticky Save + clean Delete button at bottom
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmOptionsBottomSheet(
    initialGroupId: Long,
    existingAlarm: AlarmItem?,
    availableGroups: List<GroupWithAlarms>,
    settings: AppSettings,
    onDismiss: () -> Unit,
    onSave: (AlarmItem) -> Unit,
    onDelete: ((AlarmItem) -> Unit)? = null,
    isStandalone: Boolean = false,
    onSaveStandalone: ((AlarmItem) -> Unit)? = null,
    soundPreviewer: AlarmSoundPreviewer? = null,
    vibrationPreviewer: VibrationPreviewer? = null,
    defaultHour: Int = LocalTime.now().hour,
    defaultMinute: Int = LocalTime.now().minute,
    initialExpandTimePicker: Boolean = false,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val use24Hour = settings.use24HourFormat ?: DateFormat.is24HourFormat(context)

    val fallbackPreviewFlow = remember { MutableStateFlow(false) }
    val isPreviewing by (soundPreviewer?.isPreviewing ?: fallbackPreviewFlow).collectAsStateWithLifecycle()

    DisposableEffect(soundPreviewer, vibrationPreviewer) {
        onDispose {
            soundPreviewer?.stopPreview()
            vibrationPreviewer?.cancel()
        }
    }

    val regularGroups = remember(availableGroups) {
        availableGroups.filter { !it.group.isStandalone }
    }
    val initialSelectedTarget = remember(initialGroupId, existingAlarm, isStandalone) {
        when {
            isStandalone && existingAlarm == null -> STANDALONE_TARGET_ID
            isStandalone && existingAlarm != null -> existingAlarm.groupId
            else -> existingAlarm?.groupId ?: initialGroupId
        }
    }

    var selectedGroupId by remember(initialSelectedTarget) {
        mutableLongStateOf(initialSelectedTarget)
    }
    var hour by remember(existingAlarm, defaultHour) {
        mutableIntStateOf(existingAlarm?.hour ?: defaultHour.coerceIn(0, 23))
    }
    var minute by remember(existingAlarm, defaultMinute) {
        mutableIntStateOf(existingAlarm?.minute ?: defaultMinute.coerceIn(0, 59))
    }
    var pickerResetKey by remember(existingAlarm) { mutableIntStateOf(0) }
    var pickerMode by remember(existingAlarm, initialExpandTimePicker) {
        mutableStateOf(
            if (existingAlarm == null || initialExpandTimePicker) {
                TimePickerInlineMode.KEYBOARD
            } else {
                TimePickerInlineMode.COLLAPSED
            },
        )
    }

    var label by remember(existingAlarm) { mutableStateOf(existingAlarm?.label.orEmpty()) }
    var scheduleOverride by remember(existingAlarm, isStandalone) {
        mutableStateOf(
            existingAlarm?.scheduleOverride ?: if (isStandalone && existingAlarm == null) RepeatSchedule.ONCE else null,
        )
    }
    var soundUriOverride by remember(existingAlarm) { mutableStateOf(existingAlarm?.soundUriOverride) }
    var hasExplicitSound by remember(existingAlarm) { mutableStateOf(existingAlarm?.soundUriOverride != null) }
    var vibrateOverride by remember(existingAlarm) { mutableStateOf(existingAlarm?.vibrateOverride) }
    var vibrationPatternOverride by remember(existingAlarm) {
        mutableStateOf(existingAlarm?.vibrationPatternOverride)
    }
    var snoozeMinutesOverride by remember(existingAlarm) { mutableStateOf(existingAlarm?.snoozeMinutesOverride) }
    var crescendoSecondsOverride by remember(existingAlarm) { mutableStateOf(existingAlarm?.crescendoSecondsOverride) }
    var progressiveEnabledOverride by remember(existingAlarm) {
        mutableStateOf(existingAlarm?.progressiveVolumeEnabledOverride)
    }
    var progressiveStartOverride by remember(existingAlarm) {
        mutableStateOf(existingAlarm?.progressiveStartPercentOverride)
    }
    var progressiveMaxOverride by remember(existingAlarm) {
        mutableStateOf(existingAlarm?.progressiveMaxPercentOverride)
    }
    var spokenTimeOverride by remember(existingAlarm) { mutableStateOf(existingAlarm?.spokenTimeOverride) }
    var deleteAfterRing by remember(existingAlarm) { mutableStateOf(existingAlarm?.deleteAfterRing ?: false) }

    val selectedGroup = availableGroups.firstOrNull { it.group.id == selectedGroupId }?.group
    val isTargetingStandalone = selectedGroupId == STANDALONE_TARGET_ID || selectedGroup?.isStandalone == true
    val groupSchedule = if (isTargetingStandalone) {
        RepeatSchedule.ONCE
    } else {
        selectedGroup?.defaultSchedule ?: RepeatSchedule.WEEKDAYS
    }
    val effectiveSchedule = scheduleOverride ?: groupSchedule
    val effectiveVibrate = vibrateOverride ?: (selectedGroup?.defaultVibrate ?: true)
    val effectiveSpokenTime = spokenTimeOverride ?: (selectedGroup?.spokenTimeEnabled ?: settings.spokenTimeEnabled)
    val effectiveProgEnabled = progressiveEnabledOverride ?: (selectedGroup?.progressiveVolumeEnabled ?: true)
    val effectiveProgStart = (progressiveStartOverride ?: (selectedGroup?.progressiveStartPercent ?: 20)).coerceIn(5, 95)
    val effectiveProgMax = (progressiveMaxOverride ?: (selectedGroup?.progressiveMaxPercent ?: 90))
        .coerceIn(maxOf(10, effectiveProgStart), 100)
    val effectiveRampSeconds = crescendoSecondsOverride ?: (selectedGroup?.defaultCrescendoSeconds ?: 30)
    val effectiveSoundUri = if (hasExplicitSound) {
        soundUriOverride
    } else {
        selectedGroup?.defaultSoundUri
    }
    val isSilent = RingtoneUtils.isSilent(effectiveSoundUri)

    var liveNowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            liveNowMillis = System.currentTimeMillis()
        }
    }
    val zoneId = remember { ZoneId.systemDefault() }
    val ringsInLabel = remember(
        hour,
        minute,
        effectiveSchedule,
        selectedGroup,
        settings.holidayCountryCode,
        liveNowMillis,
    ) {
        val previewGroup = (selectedGroup ?: AlarmGroup(name = "Preview", defaultSchedule = effectiveSchedule))
            .copy(isEnabled = true, skippedUntilEpochMillis = null)
        val previewAlarm = AlarmItem(
            groupId = previewGroup.id,
            hour = hour,
            minute = minute,
            isEnabled = true,
            scheduleOverride = effectiveSchedule,
        )
        val nextMillis = AlarmTimeCalculator.computeNextTriggerEpochMillis(
            alarm = previewAlarm,
            group = previewGroup,
            nowEpochMillis = liveNowMillis,
            zoneId = zoneId,
            holidayCountryCode = settings.holidayCountryCode,
        )
        nextMillis?.let { TimeFormatting.formatRingsInLabel(it, liveNowMillis, zoneId) }
    }

    val ringtoneLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val parsed = RingtoneUtils.parseRingtonePickerResult(result.data)
            soundUriOverride = parsed
            hasExplicitSound = parsed != null
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        modifier = Modifier.testTag(TestTags.ALARM_OPTIONS_SHEET),
    ) {
        key(pickerResetKey, use24Hour) {
            val timePickerState = rememberTimePickerState(
                initialHour = hour,
                initialMinute = minute,
                is24Hour = use24Hour,
            )

            // Sync TimePicker edits back to hour/minute
            LaunchedEffect(timePickerState.hour, timePickerState.minute) {
                hour = timePickerState.hour
                minute = timePickerState.minute
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
            ) {
                // Scrollable body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Header: Title + Time Display + Dial/Keypad toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = when {
                                    existingAlarm != null -> "Edit alarm"
                                    isTargetingStandalone -> "Quick alarm"
                                    else -> "New alarm"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            val parts = TimeFormatting.formatTimeParts(LocalTime.of(hour, minute), use24Hour)
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = parts.clockText,
                                    style = CadenceClockStyles.heroTime,
                                )
                                if (parts.meridiem != null) {
                                    Text(
                                        text = parts.meridiem,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(bottom = 5.dp),
                                    )
                                }
                            }
                            if (ringsInLabel != null) {
                                Text(
                                    text = ringsInLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .testTag(TestTags.ALARM_SHEET_RINGS_IN_TEXT),
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (pickerMode == TimePickerInlineMode.COLLAPSED) {
                                FilledTonalButton(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        pickerMode = TimePickerInlineMode.DIAL
                                    },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = "Edit",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            } else {
                                FilledTonalIconButton(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        pickerMode = if (pickerMode == TimePickerInlineMode.KEYBOARD) {
                                            TimePickerInlineMode.DIAL
                                        } else {
                                            TimePickerInlineMode.KEYBOARD
                                        }
                                    },
                                ) {
                                    Icon(
                                        imageVector = if (pickerMode == TimePickerInlineMode.KEYBOARD) {
                                            Icons.Rounded.Schedule
                                        } else {
                                            Icons.Rounded.Keyboard
                                        },
                                        contentDescription = if (pickerMode == TimePickerInlineMode.KEYBOARD) {
                                            "Clock dial"
                                        } else {
                                            "Type time"
                                        },
                                    )
                                }
                                FilledTonalButton(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        pickerMode = TimePickerInlineMode.COLLAPSED
                                    },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = "Done",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }

                    // Lightweight Quick-Nudge Chips: -5m, -1m, +1m, +5m
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(-5 to "-5m", -1 to "-1m", 1 to "+1m", 5 to "+5m").forEach { (delta, text) ->
                            OutlinedButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val total = ((hour * 60 + minute + delta) % 1440 + 1440) % 1440
                                    hour = total / 60
                                    minute = total % 60
                                    pickerResetKey++
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .testTag(TestTags.alarmSheetNudge(delta)),
                                shape = CircleShape,
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                                ),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            ) {
                                Text(
                                    text = text,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }

                    // Expandable Inline TimeInput / TimePicker (Pixel Clock 28.dp floating surface)
                    AnimatedVisibility(visible = pickerMode != TimePickerInlineMode.COLLAPSED) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(28.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 18.dp, horizontal = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                if (pickerMode == TimePickerInlineMode.KEYBOARD) {
                                    TimeInput(state = timePickerState)
                                } else {
                                    TimePicker(state = timePickerState)
                                }
                            }
                        }
                    }

                    // Label
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text("Label") },
                        placeholder = { Text("Optional") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(TestTags.ALARM_EDITOR_LABEL_FIELD),
                        shape = RoundedCornerShape(16.dp),
                    )

                    // Group Selector (supports moving between regular groups or keeping as Quick alarm)
                    val showGroupPicker = regularGroups.size > 1 || (isStandalone && regularGroups.isNotEmpty())
                    if (showGroupPicker) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SectionLabel(text = "Group")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (isStandalone) {
                                    val standaloneId = availableGroups.firstOrNull { it.group.isStandalone }?.group?.id
                                        ?: STANDALONE_TARGET_ID
                                    FilterChip(
                                        selected = isTargetingStandalone,
                                        onClick = { selectedGroupId = standaloneId },
                                        label = { Text("Quick alarm") },
                                        shape = RoundedCornerShape(14.dp),
                                    )
                                }
                                regularGroups.forEach { gwa ->
                                    val vector = gwa.group.icon.toVectorIcon()
                                    val emoji = gwa.group.customEmoji?.trim().orEmpty()
                                    FilterChip(
                                        selected = selectedGroupId == gwa.group.id,
                                        onClick = { selectedGroupId = gwa.group.id },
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

                    // Repeat Schedule
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SectionLabel(
                                text = "Repeat",
                                subtitle = when {
                                    isTargetingStandalone -> effectiveSchedule.shortLabel()
                                    scheduleOverride == null -> "Group (${groupSchedule.shortLabel()})"
                                    else -> "Custom"
                                },
                                modifier = Modifier.weight(1f),
                            )
                            if (!isTargetingStandalone && scheduleOverride != null) {
                                TextButton(onClick = { scheduleOverride = null }) {
                                    Text("Use group")
                                }
                            }
                        }
                        RepeatSchedulePicker(
                            schedule = effectiveSchedule,
                            onScheduleChange = { next ->
                                scheduleOverride = if (!isTargetingStandalone && next == groupSchedule) null else next
                            },
                            accentColor = MaterialTheme.colorScheme.primaryContainer,
                            onAccentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }

                    // Progressive Alarm Sound (Start % -> Max % + Ramp Duration + Inline 3s Preview)
                    ProgressiveVolumeSection(
                        enabled = effectiveProgEnabled,
                        startPercent = effectiveProgStart,
                        maxPercent = effectiveProgMax,
                        rampSeconds = effectiveRampSeconds,
                        onEnabledChange = { enabled ->
                            progressiveEnabledOverride = enabled
                            if (enabled && effectiveRampSeconds <= 0) {
                                crescendoSecondsOverride = 30
                            }
                        },
                        onStartPercentChange = { progressiveStartOverride = it },
                        onMaxPercentChange = { progressiveMaxOverride = it },
                        onRampSecondsChange = { crescendoSecondsOverride = it },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        isPreviewing = isPreviewing,
                        previewEnabled = !isSilent,
                        onTogglePreview = if (soundPreviewer != null) {
                            {
                                if (isPreviewing) {
                                    soundPreviewer.stopPreview()
                                } else {
                                    soundPreviewer.startPreview(
                                        soundUri = effectiveSoundUri,
                                        progressiveEnabled = effectiveProgEnabled,
                                        startPercent = effectiveProgStart,
                                        maxPercent = effectiveProgMax,
                                    )
                                }
                            }
                        } else {
                            null
                        },
                    )

                    // Pixel Clock M3 Expressive Segmented Tiles (2.dp gap, 20.dp outer / 4.dp inner corners, calm onSurfaceVariant icons)
                    val tileCount = if (effectiveSchedule.isOneShot) 4 else 3
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        val soundDisplay = rememberSoundDisplayName(
                            soundUri = effectiveSoundUri,
                            prefix = if (!hasExplicitSound && !isTargetingStandalone) "Group" else null,
                        )

                        // Tile 0: Sound
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(segmentedRowShape(0, tileCount))
                                .clickable {
                                    runCatching {
                                        ringtoneLauncher.launch(
                                            RingtoneUtils.buildAlarmRingtonePickerIntent(
                                                currentUri = effectiveSoundUri,
                                                title = "Alarm sound",
                                            ),
                                        )
                                    }
                                }
                                .testTag(TestTags.ALARM_EDITOR_SOUND_BUTTON),
                            shape = segmentedRowShape(0, tileCount),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(
                                        id = if (isSilent) R.drawable.ic_alarm_silent else R.drawable.ic_alarm_sound,
                                    ),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Text(
                                    text = "Sound",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = soundDisplay,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                                FilterChip(
                                    selected = isSilent,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        if (isSilent) {
                                            if (RingtoneUtils.isSilent(selectedGroup?.defaultSoundUri)) {
                                                val defaultUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.toString()
                                                soundUriOverride = defaultUri
                                                hasExplicitSound = defaultUri != null
                                            } else {
                                                soundUriOverride = null
                                                hasExplicitSound = false
                                            }
                                        } else {
                                            soundUriOverride = RingtoneUtils.SILENT_URI
                                            hasExplicitSound = true
                                        }
                                    },
                                    label = { Text("Silent", style = MaterialTheme.typography.labelMedium) },
                                    shape = RoundedCornerShape(12.dp),
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        // Tile 1: Vibrate + Pattern picker
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = segmentedRowShape(1, tileCount),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Vibration,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Text(
                                        text = "Vibrate",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Switch(
                                        checked = effectiveVibrate,
                                        onCheckedChange = { checked ->
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            val groupDefault = selectedGroup?.defaultVibrate ?: true
                                            vibrateOverride = if (checked == groupDefault) null else checked
                                        },
                                        modifier = Modifier.testTag(TestTags.ALARM_EDITOR_VIBRATE_SWITCH),
                                    )
                                }

                                if (effectiveVibrate) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = "Vibration pattern",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        val patternOptions = buildList<Pair<VibrationPattern?, String>> {
                                            add(null to if (isTargetingStandalone) "Default" else "Group default")
                                            VibrationPattern.entries.forEach { add(it to it.displayName) }
                                        }
                                        SingleRowChoiceChipRow(
                                            options = patternOptions,
                                            selected = vibrationPatternOverride,
                                            onSelect = { pattern ->
                                                vibrationPatternOverride = pattern
                                                val previewTarget = pattern
                                                    ?: selectedGroup?.vibrationPattern
                                                    ?: settings.defaultVibrationPattern
                                                vibrationPreviewer?.preview(previewTarget)
                                            },
                                            chipTestTag = { pattern ->
                                                TestTags.vibrationPatternChip(pattern?.name ?: "DEFAULT")
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        // Tile 2: Read time aloud
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = segmentedRowShape(2, tileCount),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RecordVoiceOver,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Text(
                                    text = "Read time aloud",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    checked = effectiveSpokenTime,
                                    onCheckedChange = { checked ->
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val groupDefault = selectedGroup?.spokenTimeEnabled ?: false
                                        spokenTimeOverride = if (checked == groupDefault) null else checked
                                    },
                                )
                            }
                        }

                        // Tile 3 (one-shot only): Delete after ring
                        if (effectiveSchedule.isOneShot) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = segmentedRowShape(3, tileCount),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoDelete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Text(
                                        text = "Delete after ring",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Switch(
                                        checked = deleteAfterRing,
                                        onCheckedChange = { deleteAfterRing = it },
                                    )
                                }
                            }
                        }
                    }

                    // Snooze Duration
                    val groupSnooze = selectedGroup?.defaultSnoozeMinutes ?: 9
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionLabel(text = "Snooze")
                        ExpressiveChoiceChipRow(
                            options = listOf(
                                null to "Group (${groupSnooze}m)",
                                5 to "5 min",
                                9 to "9 min",
                                10 to "10 min",
                                15 to "15 min",
                            ),
                            selected = snoozeMinutesOverride,
                            onSelect = { snoozeMinutesOverride = it },
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                }

                // Sticky Pixel Clock Bottom Bar: compact pill Delete left + compact pill Save right
                val isDark = LocalCadenceDarkTheme.current
                val deletePillTextColor = if (isDark) Color(0xFFF47870) else MaterialTheme.colorScheme.error
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (existingAlarm != null && onDelete != null) {
                        FilledTonalButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onDelete(existingAlarm)
                                onDismiss()
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = deletePillTextColor,
                            ),
                            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
                            modifier = Modifier.testTag(TestTags.ALARM_SHEET_DELETE_BUTTON),
                        ) {
                            Text(
                                text = "Delete",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    } else {
                        TextButton(onClick = onDismiss) {
                            Text("Cancel")
                        }
                    }

                    Button(
                        onClick = {
                            soundPreviewer?.stopPreview()
                            val timeChanged = existingAlarm != null &&
                                (existingAlarm.hour != hour || existingAlarm.minute != minute)
                            val resolvedGroupId = if (selectedGroupId == STANDALONE_TARGET_ID) 0L else selectedGroupId
                            val updated = AlarmItem(
                                id = existingAlarm?.id ?: 0L,
                                groupId = resolvedGroupId,
                                hour = hour,
                                minute = minute,
                                label = label.trim(),
                                isEnabled = existingAlarm?.isEnabled ?: true,
                                scheduleOverride = scheduleOverride,
                                soundUriOverride = if (hasExplicitSound) soundUriOverride else null,
                                vibrateOverride = vibrateOverride,
                                vibrationPatternOverride = vibrationPatternOverride,
                                snoozeMinutesOverride = snoozeMinutesOverride,
                                maxSnoozeCountOverride = existingAlarm?.maxSnoozeCountOverride,
                                decreasingSnoozeOverride = existingAlarm?.decreasingSnoozeOverride,
                                crescendoSecondsOverride = crescendoSecondsOverride,
                                progressiveVolumeEnabledOverride = progressiveEnabledOverride,
                                progressiveStartPercentOverride = progressiveStartOverride,
                                progressiveMaxPercentOverride = progressiveMaxOverride,
                                spokenTimeOverride = spokenTimeOverride,
                                deleteAfterRing = deleteAfterRing,
                                skippedUntilEpochMillis = if (timeChanged) null else existingAlarm?.skippedUntilEpochMillis,
                                snoozedUntilEpochMillis = if (timeChanged) null else existingAlarm?.snoozedUntilEpochMillis,
                                currentSnoozeCount = if (timeChanged) 0 else (existingAlarm?.currentSnoozeCount ?: 0),
                                createdAtEpochMillis = existingAlarm?.createdAtEpochMillis ?: 0L,
                            )
                            if (selectedGroupId == STANDALONE_TARGET_ID && onSaveStandalone != null) {
                                onSaveStandalone(updated)
                            } else {
                                onSave(updated)
                            }
                            onDismiss()
                        },
                        enabled = selectedGroupId > 0L || (selectedGroupId == STANDALONE_TARGET_ID && onSaveStandalone != null),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
                        modifier = Modifier.testTag(TestTags.ALARM_SHEET_SAVE_BUTTON),
                    ) {
                        Text(
                            text = if (existingAlarm != null) "Save" else "Add",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}
