package com.sevenstudio.klok.ui.editor

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sevenstudio.klok.engine.PublicHolidayCalendar
import com.sevenstudio.klok.model.GroupPreset
import com.sevenstudio.klok.model.VibrationPattern
import com.sevenstudio.klok.ui.common.GroupColorPicker
import com.sevenstudio.klok.ui.common.GroupIconPicker
import com.sevenstudio.klok.ui.common.ProgressiveVolumeSection
import com.sevenstudio.klok.ui.common.RepeatSchedulePicker
import com.sevenstudio.klok.ui.common.RingtoneUtils
import com.sevenstudio.klok.ui.common.SunriseMinutesPicker
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.VibrationPatternPicker
import com.sevenstudio.klok.ui.common.rememberSoundDisplayName
import com.sevenstudio.klok.ui.home.DeleteGroupDialog
import com.sevenstudio.klok.ui.home.TimeBoard
import com.sevenstudio.klok.ui.kit.ButtonKind
import com.sevenstudio.klok.ui.kit.Choice
import com.sevenstudio.klok.ui.kit.ChoiceRow
import com.sevenstudio.klok.ui.kit.KlokButton
import com.sevenstudio.klok.ui.kit.KlokField
import com.sevenstudio.klok.ui.kit.KlokIcons
import com.sevenstudio.klok.ui.kit.Page
import com.sevenstudio.klok.ui.kit.PlateShape
import com.sevenstudio.klok.ui.kit.Section
import com.sevenstudio.klok.ui.kit.SettingRow
import com.sevenstudio.klok.ui.kit.SwitchRow
import com.sevenstudio.klok.ui.kit.ValueRow
import com.sevenstudio.klok.ui.theme.Klok
import com.sevenstudio.klok.ui.theme.toAccentPalette
import kotlin.math.roundToInt

@Composable
fun GroupEditorScreen(
    viewModel: GroupEditorViewModel,
    onNavigateBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val previewing by viewModel.isPreviewing.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    var unfolded by remember { mutableStateOf<String?>(null) }

    DisposableEffect(viewModel) { onDispose { viewModel.stopSoundPreview() } }
    LaunchedEffect(state.isDone) { if (state.isDone) onNavigateBack() }

    val soundPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.updateSoundUri(RingtoneUtils.parseRingtonePickerResult(result.data))
        }
    }

    Page(
        title = if (state.isEditMode) "Edit group" else "New group",
        onBack = onNavigateBack,
        modifier = Modifier.testTag(TestTags.GROUP_EDITOR_SCREEN),
        bottom = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KlokButton(
                    text = "Save",
                    onClick = viewModel::save,
                    kind = ButtonKind.SUN,
                    enabled = state.canSave,
                    height = 58.dp,
                    modifier = Modifier.weight(1f).testTag(TestTags.GROUP_EDITOR_SAVE_BUTTON),
                )
                if (state.isEditMode) {
                    KlokButton(
                        text = "Delete",
                        icon = KlokIcons.Trash,
                        onClick = { confirmDelete = true },
                        height = 58.dp,
                        modifier = Modifier.testTag(TestTags.GROUP_EDITOR_DELETE_BUTTON),
                    )
                }
            }
        },
    ) {
        if (!state.isEditMode) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (preset in GroupPreset.entries) PresetCard(preset) { viewModel.createFromPreset(preset) }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            KlokField(
                value = state.name,
                onValueChange = viewModel::updateName,
                placeholder = "Name",
                error = state.errorMessage,
                modifier = Modifier.testTag(TestTags.GROUP_EDITOR_NAME_FIELD),
            )
            GroupColorPicker(state.color, viewModel::updateColor)
        }

        RepeatSchedulePicker(state.defaultSchedule, viewModel::updateSchedule)

        Column {
            val silent = RingtoneUtils.isSilent(state.defaultSoundUri)
            Unfolding(
                "sound", unfolded, { unfolded = it }, if (silent) KlokIcons.Mute else KlokIcons.Volume, "Sound",
                if (silent) "Silent" else rememberSoundDisplayName(state.defaultSoundUri),
            ) {
                SettingRow("Choose sound", onClick = {
                    runCatching {
                        soundPicker.launch(RingtoneUtils.buildAlarmRingtonePickerIntent(state.defaultSoundUri, "Group alarm sound"))
                    }
                })
                SwitchRow("Silent", silent, { viewModel.updateSoundUri(if (it) RingtoneUtils.SILENT_URI else null) })
                if (!silent) {
                    ProgressiveVolumeSection(
                        enabled = state.progressiveVolumeEnabled,
                        startPercent = state.progressiveStartPercent,
                        maxPercent = state.progressiveMaxPercent,
                        rampSeconds = state.defaultCrescendoSeconds,
                        onEnabledChange = viewModel::updateProgressiveVolumeEnabled,
                        onStartPercentChange = viewModel::updateProgressiveStartPercent,
                        onMaxPercentChange = viewModel::updateProgressiveMaxPercent,
                        onRampSecondsChange = viewModel::updateCrescendoSeconds,
                        isPreviewing = previewing,
                        onTogglePreview = viewModel::toggleSoundPreview,
                    )
                    SwitchRow("Say the time", state.spokenTimeEnabled, viewModel::updateSpokenTimeEnabled)
                }
            }
            Unfolding(
                "vibration", unfolded, { unfolded = it }, KlokIcons.Vibrate, "Vibration",
                if (state.defaultVibrate) state.vibrationPattern.displayName else "Off",
            ) {
                Choice(
                    options = listOf<Pair<VibrationPattern?, String>>(null to "Off") + VibrationPattern.entries.map { it to it.displayName },
                    selected = state.vibrationPattern.takeIf { state.defaultVibrate },
                    onSelect = {
                        viewModel.updateVibrate(it != null)
                        if (it != null) viewModel.updateVibrationPattern(it)
                    },
                )
            }
            Unfolding(
                "snooze", unfolded, { unfolded = it }, KlokIcons.Snooze, "Snooze", "${state.defaultSnoozeMinutes} min",
            ) {
                Choice(listOf(5, 9, 10, 15).map { it to "$it min" }, state.defaultSnoozeMinutes, viewModel::updateSnoozeMinutes)
                ChoiceRow(
                    title = "Limit",
                    options = listOf(1 to "1\u00D7", 3 to "3\u00D7", 5 to "5\u00D7", 0 to "None"),
                    selected = state.defaultMaxSnoozeCount,
                    onSelect = viewModel::updateMaxSnoozeCount,
                )
                val base = state.defaultSnoozeMinutes
                SwitchRow(
                    title = "Shorter each time",
                    detail = (0..2).joinToString(" \u2192 ") { "${(base * (1.0 - 0.30 * it)).roundToInt().coerceAtLeast(1)}" } + " min",
                    checked = state.decreasingSnoozeEnabled,
                    onCheckedChange = viewModel::updateDecreasingSnoozeEnabled,
                    switchModifier = Modifier.testTag(TestTags.GROUP_EDITOR_DECREASING_SNOOZE_SWITCH),
                )
            }
            Unfolding(
                "sunrise", unfolded, { unfolded = it }, KlokIcons.Sun, "Screen sunrise",
                if (state.sunriseMinutes == 0) "Off" else "${state.sunriseMinutes} min",
            ) { SunriseMinutesPicker(state.sunriseMinutes, viewModel::updateSunriseMinutes) }
            Unfolding(
                "icon", unfolded, { unfolded = it }, KlokIcons.forGroup(state.icon) ?: KlokIcons.Contrast, "Icon",
                state.customEmoji.ifBlank { state.icon.displayName },
            ) {
                GroupIconPicker(state.icon, state.color, viewModel::updateIcon)
                KlokField(
                    value = state.customEmoji,
                    onValueChange = viewModel::updateCustomEmoji,
                    placeholder = "Emoji",
                    modifier = Modifier.padding(top = 10.dp).testTag(TestTags.GROUP_EDITOR_CUSTOM_EMOJI_FIELD),
                )
            }
            val country = PublicHolidayCalendar.displayNameForCode(state.holidayCountryCode).ifBlank { state.holidayCountryCode }
            SwitchRow(
                title = "Skip holidays",
                detail = country.ifBlank { "Set your country in Settings" },
                checked = state.skipPublicHolidays,
                onCheckedChange = viewModel::updateSkipPublicHolidays,
                switchModifier = Modifier.testTag(TestTags.GROUP_EDITOR_HOLIDAY_SWITCH),
                icon = KlokIcons.Calendar,
            )
        }
    }

    if (confirmDelete) {
        DeleteGroupDialog(state.name, alarmCount = null, onDismiss = { confirmDelete = false }) {
            confirmDelete = false
            viewModel.deleteGroup()
        }
    }
}

/** A [ValueRow] and what is behind it. Only one is open at a time. */
@Composable
private fun Unfolding(
    key: String,
    open: String?,
    onOpen: (String?) -> Unit,
    icon: ImageVector,
    title: String,
    value: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    ValueRow(icon, title, { onOpen(if (open == key) null else key) }, value = value, unfolded = open == key)
    AnimatedVisibility(open == key) {
        Column(Modifier.padding(start = 38.dp, bottom = 16.dp), content = content)
    }
}

@Composable
internal fun PresetCard(preset: GroupPreset, onClick: () -> Unit) {
    Column(
        Modifier
            .width(228.dp)
            .clip(PlateShape)
            .background(Klok.colors.raised)
            .clickable(onClickLabel = "Create this group", onClick = onClick)
            .testTag(TestTags.presetCard(preset.name))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(preset.displayName, style = Klok.type.label)
        Text(preset.schedule.shortLabel(), style = Klok.type.note, color = Klok.colors.dim)
        TimeBoard(preset.times, preset.color.toAccentPalette(Klok.colors.isDark).accent, use24Hour = true, compact = true)
    }
}
