package com.sevenstudio.klok.ui.sequence

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.ui.common.GroupColorPicker
import com.sevenstudio.klok.ui.common.RepeatSchedulePicker
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.TimeFormatting
import com.sevenstudio.klok.ui.home.TimeBoard
import com.sevenstudio.klok.ui.kit.ButtonKind
import com.sevenstudio.klok.ui.kit.Choice
import com.sevenstudio.klok.ui.kit.ChoiceRow
import com.sevenstudio.klok.ui.kit.KlokButton
import com.sevenstudio.klok.ui.kit.KlokField
import com.sevenstudio.klok.ui.kit.Page
import com.sevenstudio.klok.ui.kit.Section
import com.sevenstudio.klok.ui.kit.SettingRow
import com.sevenstudio.klok.ui.kit.Stepper
import com.sevenstudio.klok.ui.theme.Klok
import com.sevenstudio.klok.ui.theme.toAccentPalette

/** Several alarms in one go. The board on top is exactly what will be added. */
@Composable
fun SequenceGeneratorScreen(
    viewModel: SequenceGeneratorViewModel,
    settings: AppSettings,
    onNavigateBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val use24Hour = settings.use24HourFormat ?: DateFormat.is24HourFormat(LocalContext.current)
    LaunchedEffect(state.savedSuccessfully) { if (state.savedSuccessfully) onNavigateBack() }

    val target = state.availableGroups.find { it.group.id == state.selectedGroupId }?.group
    val color = if (state.createNewGroup) state.newGroupColor else target?.color ?: state.newGroupColor
    val count = state.previewTimes.size

    fun shiftStart(by: Int) {
        val start = (state.startHour * 60 + state.startMinute + by).mod(1440)
        viewModel.setStartTime(start / 60, start % 60)
    }

    Page(
        title = "Add times",
        onBack = onNavigateBack,
        modifier = Modifier.testTag(TestTags.SEQUENCE_SCREEN),
        bottom = {
            KlokButton(
                text = "Add $count",
                onClick = viewModel::confirmAndAdd,
                kind = ButtonKind.SUN,
                enabled = state.canSubmit,
                height = 58.dp,
                modifier = Modifier.testTag(TestTags.SEQUENCE_CONFIRM_BUTTON).fillMaxWidth(),
            )
        },
    ) {
        Column(Modifier.testTag(TestTags.SEQUENCE_PREVIEW_CARD)) {
            if (state.previewTimes.isEmpty()) {
                Text("No times yet", style = Klok.type.body, color = Klok.colors.dim)
            }
            TimeBoard(
                times = state.previewTimes,
                hourColor = color.toAccentPalette(Klok.colors.isDark).accent,
                use24Hour = use24Hour,
                minuteTag = { TestTags.sequencePreviewChip(it) },
                onRemove = if (state.mode == SequenceMode.CUSTOM_CLUSTER) viewModel::removeCustomTime else null,
            )
            if (state.mode == SequenceMode.CUSTOM_CLUSTER && state.previewTimes.isNotEmpty()) {
                Text("Tap to remove", style = Klok.type.note, color = Klok.colors.dim, modifier = Modifier.padding(top = 6.dp))
            }
        }

        Column {
            Choice(
                options = listOf(SequenceMode.INTERVAL_BURST to "Regular", SequenceMode.CUSTOM_CLUSTER to "Custom"),
                selected = state.mode,
                onSelect = viewModel::setMode,
                itemTestTag = {
                    if (it == SequenceMode.INTERVAL_BURST) TestTags.SEQUENCE_MODE_INTERVAL else TestTags.SEQUENCE_MODE_CUSTOM
                },
            )
            if (state.mode == SequenceMode.INTERVAL_BURST) {
                SettingRow("Start", modifier = Modifier.padding(top = 10.dp).testTag(TestTags.SEQUENCE_START_TIME_BUTTON)) {
                    Stepper(
                        TimeFormatting.formatTime(state.startHour, state.startMinute, use24Hour), "start time",
                        onLess = { shiftStart(-1) }, onMore = { shiftStart(1) },
                    )
                }
                SettingRow("How many") {
                    Stepper(
                        "$count", "alarms",
                        onLess = { viewModel.setCount(state.count - 1) }, onMore = { viewModel.setCount(state.count + 1) },
                        lessTag = TestTags.SEQUENCE_COUNT_DECREASE, moreTag = TestTags.SEQUENCE_COUNT_INCREASE,
                    )
                }
                ChoiceRow(
                    title = "Every (min)",
                    options = listOf(1, 2, 3, 5, 10, 15, 30).map { it to "$it" },
                    selected = state.intervalMinutes,
                    onSelect = viewModel::setIntervalMinutes,
                    itemTestTag = { TestTags.sequenceIntervalChip(it) },
                )
            } else {
                KlokField(
                    value = state.rawQuickText,
                    onValueChange = viewModel::updateRawQuickText,
                    placeholder = "7:23, 7:25, 8:50",
                    error = state.parseError,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { viewModel.parseAndAddQuickText() }),
                    trailing = {
                        KlokButton(
                            "Add", viewModel::parseAndAddQuickText, height = 40.dp, kind = ButtonKind.QUIET,
                            modifier = Modifier.testTag(TestTags.SEQUENCE_CUSTOM_PARSE_BUTTON),
                        )
                    },
                    modifier = Modifier.padding(top = 14.dp).testTag(TestTags.SEQUENCE_CUSTOM_INPUT),
                )
                Text("After the last (min)", style = Klok.type.body, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (step in listOf(2, 5, 10, 15, 30)) {
                        KlokButton(
                            "+$step", { viewModel.appendOffsetMinutes(step) }, height = 46.dp, compact = true,
                            modifier = Modifier.weight(1f).testTag(TestTags.sequenceOffsetChip(step)),
                        )
                    }
                }
            }
        }

        Section("Group") {
            Choice(
                options = state.availableGroups.map { (it.group.id as Long?) to it.group.name } + (null to "New"),
                selected = if (state.createNewGroup) null else state.selectedGroupId,
                onSelect = { if (it == null) viewModel.selectCreateNewGroup() else viewModel.selectExistingGroup(it) },
                itemTestTag = { if (it == null) TestTags.SEQUENCE_NEW_GROUP_CHIP else "sequence_group_$it" },
            )
            if (state.createNewGroup) {
                Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    KlokField(
                        value = state.newGroupName,
                        onValueChange = viewModel::updateNewGroupName,
                        placeholder = "Group name",
                        modifier = Modifier.testTag(TestTags.SEQUENCE_NEW_GROUP_NAME),
                    )
                    GroupColorPicker(state.newGroupColor, viewModel::updateNewGroupColor)
                    RepeatSchedulePicker(state.repeatSchedule, viewModel::updateRepeatSchedule)
                }
            }
        }
        state.errorMessage?.let { Text(it, style = Klok.type.body, color = Klok.colors.alert) }
    }
}
