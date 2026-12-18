package com.sevenstudio.klok.ui.sequence

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sevenstudio.klok.engine.AlarmTimeCalculator
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.ui.common.GroupColorPicker
import com.sevenstudio.klok.ui.common.GroupIconPicker
import com.sevenstudio.klok.ui.common.RepeatSchedulePicker
import com.sevenstudio.klok.ui.common.SectionLabel
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.TimeFormatting
import com.sevenstudio.klok.ui.common.toVectorIcon
import com.sevenstudio.klok.ui.theme.CadenceClockStyles
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SequenceGeneratorScreen(
    viewModel: SequenceGeneratorViewModel,
    settings: AppSettings,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val use24Hour = settings.use24HourFormat ?: DateFormat.is24HourFormat(context)

    var showStartTimePicker by remember { mutableStateOf(false) }
    var showCustomAddTimePicker by remember { mutableStateOf(false) }
    var liveNowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            liveNowMillis = System.currentTimeMillis()
        }
    }

    val zoneId = remember { ZoneId.systemDefault() }
    val firstAlarmLabel = remember(
        uiState.previewTimes,
        uiState.repeatSchedule,
        uiState.selectedGroupId,
        uiState.createNewGroup,
        uiState.availableGroups,
        settings.holidayCountryCode,
        liveNowMillis,
    ) {
        if (uiState.previewTimes.isEmpty()) return@remember null
        val targetGroup = if (!uiState.createNewGroup) {
            uiState.availableGroups.firstOrNull { it.group.id == uiState.selectedGroupId }?.group
        } else {
            null
        }
        val previewGroup = (targetGroup ?: AlarmGroup(name = "Preview", defaultSchedule = uiState.repeatSchedule))
            .copy(isEnabled = true, skippedUntilEpochMillis = null)
        val earliestMillis = uiState.previewTimes.mapNotNull { time ->
            AlarmTimeCalculator.computeNextTriggerEpochMillis(
                alarm = AlarmItem(
                    groupId = previewGroup.id,
                    hour = time.hour,
                    minute = time.minute,
                    isEnabled = true,
                ),
                group = previewGroup,
                nowEpochMillis = liveNowMillis,
                zoneId = zoneId,
                holidayCountryCode = settings.holidayCountryCode,
            )
        }.minOrNull()
        earliestMillis?.let {
            TimeFormatting.formatRingsInLabel(
                triggerEpochMillis = it,
                nowEpochMillis = liveNowMillis,
                zoneId = zoneId,
                prefix = "First alarm in",
            )
        }
    }

    LaunchedEffect(uiState.savedSuccessfully) {
        if (uiState.savedSuccessfully) {
            onNavigateBack()
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag(TestTags.SEQUENCE_SCREEN),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Sequence",
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 3.dp,
                shadowElevation = 4.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    val count = uiState.previewTimes.size
                    val buttonText = when {
                        uiState.isSaving -> "Adding\u2026"
                        count == 0 -> "Add at least 1 time"
                        count == 1 -> "Add 1 alarm"
                        else -> "Add $count alarms"
                    }
                    Button(
                        onClick = viewModel::confirmAndAdd,
                        enabled = uiState.canSubmit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag(TestTags.SEQUENCE_CONFIRM_BUTTON),
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(
                            text = buttonText,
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
            // Mode Switcher: Interval Burst vs Custom Cluster
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier.fillMaxWidth(),
            ) {
                SequenceMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = uiState.mode == mode,
                        onClick = { viewModel.setMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = SequenceMode.entries.size,
                        ),
                        modifier = Modifier.testTag(
                            if (mode == SequenceMode.INTERVAL_BURST) {
                                TestTags.SEQUENCE_MODE_INTERVAL
                            } else {
                                TestTags.SEQUENCE_MODE_CUSTOM
                            }
                        ),
                    ) {
                        Text(mode.label, fontWeight = FontWeight.Medium)
                    }
                }
            }

            // Live Interactive Preview Card
            if (firstAlarmLabel != null) {
                Text(
                    text = firstAlarmLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(TestTags.SEQUENCE_FIRST_ALARM_TEXT),
                )
            }
            SequencePreviewCard(
                times = uiState.previewTimes,
                isRemovable = uiState.mode == SequenceMode.CUSTOM_CLUSTER,
                use24Hour = use24Hour,
                onRemoveTime = viewModel::removeCustomTime,
                onClearAll = if (uiState.mode == SequenceMode.CUSTOM_CLUSTER && uiState.previewTimes.isNotEmpty()) {
                    viewModel::clearCustomTimes
                } else {
                    null
                },
            )

            // Mode-Specific Controls
            if (uiState.mode == SequenceMode.INTERVAL_BURST) {
                IntervalBurstSection(
                    startHour = uiState.startHour,
                    startMinute = uiState.startMinute,
                    intervalMinutes = uiState.intervalMinutes,
                    count = uiState.count,
                    use24Hour = use24Hour,
                    onOpenStartTimePicker = { showStartTimePicker = true },
                    onIntervalChange = viewModel::setIntervalMinutes,
                    onCountChange = viewModel::setCount,
                )
            } else {
                CustomClusterSection(
                    rawQuickText = uiState.rawQuickText,
                    parseError = uiState.parseError,
                    onRawTextChange = viewModel::updateRawQuickText,
                    onParseAndAdd = viewModel::parseAndAddQuickText,
                    onAppendOffset = viewModel::appendOffsetMinutes,
                    onOpenAddTimePicker = { showCustomAddTimePicker = true },
                    onApplyHeavySleeperSample = viewModel::applyHeavySleeperSampleCluster,
                )
            }

            // Target Group Selector
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel(text = "Target group")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    uiState.availableGroups.forEach { gwa ->
                        val selected = !uiState.createNewGroup && uiState.selectedGroupId == gwa.group.id
                        val vector = gwa.group.icon.toVectorIcon()
                        val emoji = gwa.group.customEmoji?.trim().orEmpty()
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.selectExistingGroup(gwa.group.id) },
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
                    FilterChip(
                        selected = uiState.createNewGroup,
                        onClick = viewModel::selectCreateNewGroup,
                        leadingIcon = {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("New Group") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag(TestTags.SEQUENCE_NEW_GROUP_CHIP),
                    )
                }

                if (uiState.createNewGroup) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedTextField(
                                value = uiState.newGroupName,
                                onValueChange = viewModel::updateNewGroupName,
                                label = { Text("Group name") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(TestTags.SEQUENCE_NEW_GROUP_NAME),
                                shape = RoundedCornerShape(16.dp),
                            )
                            GroupColorPicker(
                                selectedColor = uiState.newGroupColor,
                                onColorSelected = viewModel::updateNewGroupColor,
                            )
                            GroupIconPicker(
                                selectedIcon = uiState.newGroupIcon,
                                accentColor = uiState.newGroupColor,
                                onIconSelected = viewModel::updateNewGroupIcon,
                            )
                        }
                    }
                }
            }

            // Repeat Schedule (editable only when creating a new group; existing groups keep their own schedule)
            if (uiState.createNewGroup) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionLabel(
                        text = "Repeat",
                        subtitle = "Group default",
                    )
                    RepeatSchedulePicker(
                        schedule = uiState.repeatSchedule,
                        onScheduleChange = viewModel::updateRepeatSchedule,
                    )
                }
            } else {
                val targetGroup = uiState.availableGroups.firstOrNull { it.group.id == uiState.selectedGroupId }?.group
                if (targetGroup != null) {
                    Text(
                        text = "Uses ${targetGroup.name} (${targetGroup.defaultSchedule.shortLabel()})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Optional Label Prefix
            OutlinedTextField(
                value = uiState.labelPrefix,
                onValueChange = viewModel::updateLabelPrefix,
                label = { Text("Label prefix (optional)") },
                placeholder = { Text("e.g. Wake up") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            )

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

    if (showStartTimePicker) {
        SequenceTimePickerDialog(
            title = "Start time",
            initialHour = uiState.startHour,
            initialMinute = uiState.startMinute,
            is24Hour = use24Hour,
            onDismiss = { showStartTimePicker = false },
            onConfirm = { h, m ->
                viewModel.setStartTime(h, m)
                showStartTimePicker = false
            },
        )
    }

    if (showCustomAddTimePicker) {
        val seed = uiState.customTimes.lastOrNull()?.plusMinutes(5) ?: LocalTime.of(7, 30)
        SequenceTimePickerDialog(
            title = "Add alarm time",
            initialHour = seed.hour,
            initialMinute = seed.minute,
            is24Hour = use24Hour,
            onDismiss = { showCustomAddTimePicker = false },
            onConfirm = { h, m ->
                viewModel.addCustomTime(LocalTime.of(h, m))
                showCustomAddTimePicker = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SequencePreviewCard(
    times: List<LocalTime>,
    isRemovable: Boolean,
    use24Hour: Boolean,
    onRemoveTime: (LocalTime) -> Unit,
    onClearAll: (() -> Unit)?,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(TestTags.SEQUENCE_PREVIEW_CARD),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    val countText = if (times.size == 1) "1 alarm ready" else "${times.size} alarms ready"
                    Text(
                        text = countText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (times.size >= 2) {
                        val first = TimeFormatting.formatTime(times.first(), use24Hour)
                        val last = TimeFormatting.formatTime(times.last(), use24Hour)
                        Text(
                            text = "$first\u2013$last",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (onClearAll != null) {
                    TextButton(onClick = onClearAll) {
                        Text("Clear")
                    }
                }
            }

            if (times.isEmpty()) {
                Text(
                    text = "Tap an offset or add times below.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    times.forEachIndexed { index, time ->
                        val label = TimeFormatting.formatTime(time, use24Hour)
                        if (isRemovable) {
                            InputChip(
                                selected = true,
                                onClick = { onRemoveTime(time) },
                                label = {
                                    Text(
                                        text = label,
                                        style = CadenceClockStyles.chipTime,
                                    )
                                },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Remove $label",
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag(TestTags.sequencePreviewChip(index)),
                            )
                        } else {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.testTag(TestTags.sequencePreviewChip(index)),
                            ) {
                                Text(
                                    text = label,
                                    style = CadenceClockStyles.chipTime,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntervalBurstSection(
    startHour: Int,
    startMinute: Int,
    intervalMinutes: Int,
    count: Int,
    use24Hour: Boolean,
    onOpenStartTimePicker: () -> Unit,
    onIntervalChange: (Int) -> Unit,
    onCountChange: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Start time hero row
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .clickable(onClick = onOpenStartTimePicker)
                .testTag(TestTags.SEQUENCE_START_TIME_BUTTON),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "Start Time",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = TimeFormatting.formatTime(startHour, startMinute, use24Hour),
                        style = CadenceClockStyles.heroTime,
                    )
                }
                FilledTonalButton(
                    onClick = onOpenStartTimePicker,
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Change")
                }
            }
        }

        // Step interval chips + custom stepper
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel(text = "Interval", modifier = Modifier.weight(1f))
                Text(
                    text = "Every $intervalMinutes min",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(2, 3, 5, 10, 15, 30).forEach { step ->
                    FilterChip(
                        selected = intervalMinutes == step,
                        onClick = { onIntervalChange(step) },
                        label = { Text("${step}m") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag(TestTags.sequenceIntervalChip(step)),
                    )
                }
            }
            Slider(
                value = intervalMinutes.toFloat(),
                onValueChange = { onIntervalChange(it.roundToInt()) },
                valueRange = 1f..60f,
            )
        }

        // Alarm count stepper + slider
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Alarm count",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FilledTonalIconButton(
                            onClick = { onCountChange(count - 1) },
                            enabled = count > 2,
                            modifier = Modifier.testTag(TestTags.SEQUENCE_COUNT_DECREASE),
                        ) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Decrease count")
                        }
                        Text(
                            text = "$count",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        FilledTonalIconButton(
                            onClick = { onCountChange(count + 1) },
                            enabled = count < 12,
                            modifier = Modifier.testTag(TestTags.SEQUENCE_COUNT_INCREASE),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Increase count")
                        }
                    }
                }
                Slider(
                    value = count.toFloat(),
                    onValueChange = { onCountChange(it.roundToInt()) },
                    valueRange = 2f..12f,
                    steps = 9,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomClusterSection(
    rawQuickText: String,
    parseError: String?,
    onRawTextChange: (String) -> Unit,
    onParseAndAdd: () -> Unit,
    onAppendOffset: (Int) -> Unit,
    onOpenAddTimePicker: () -> Unit,
    onApplyHeavySleeperSample: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Quick offset chips
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel(
                text = "Add from last time",
                subtitle = "Tap offsets to build a cluster",
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    2 to "+2m",
                    3 to "+3m",
                    5 to "+5m",
                    10 to "+10m",
                    30 to "+30m",
                    60 to "+1h",
                ).forEach { (minutes, label) ->
                    FilledTonalButton(
                        onClick = { onAppendOffset(minutes) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag(TestTags.sequenceOffsetChip(minutes)),
                    ) {
                        Text(label, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        // Manual time picker + Heavy Sleeper one-tap fill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onOpenAddTimePicker,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Pick time")
            }
            AssistChip(
                onClick = onApplyHeavySleeperSample,
                leadingIcon = {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                label = { Text("7:23\u20138:50 preset") },
                shape = RoundedCornerShape(14.dp),
            )
        }

        // Rapid multi-time text entry
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel(
                text = "Paste times",
                subtitle = "Comma or space separated",
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                OutlinedTextField(
                    value = rawQuickText,
                    onValueChange = onRawTextChange,
                    placeholder = { Text("7:23, 7:25, 7:27, 7:30, 8:00, 8:50") },
                    isError = parseError != null,
                    supportingText = parseError?.let { { Text(it) } },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(TestTags.SEQUENCE_CUSTOM_INPUT),
                    shape = RoundedCornerShape(16.dp),
                )
                FilledTonalButton(
                    onClick = onParseAndAdd,
                    enabled = rawQuickText.isNotBlank(),
                    modifier = Modifier
                        .height(56.dp)
                        .testTag(TestTags.SEQUENCE_CUSTOM_PARSE_BUTTON),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text("Add")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SequenceTimePickerDialog(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    is24Hour: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit,
) {
    val pickerState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = is24Hour,
    )
    var useKeyboardInput by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, fontWeight = FontWeight.SemiBold)
                IconButton(onClick = { useKeyboardInput = !useKeyboardInput }) {
                    Icon(
                        imageVector = if (useKeyboardInput) Icons.Rounded.Schedule else Icons.Rounded.Keyboard,
                        contentDescription = if (useKeyboardInput) "Switch to clock dial" else "Switch to keyboard input",
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (useKeyboardInput) {
                    TimeInput(state = pickerState)
                } else {
                    TimePicker(state = pickerState)
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(pickerState.hour, pickerState.minute) }) {
                Text("Set")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
