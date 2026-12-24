package com.sevenstudio.klok.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sevenstudio.klok.ui.kit.ButtonKind
import com.sevenstudio.klok.ui.kit.KlokButton
import com.sevenstudio.klok.ui.kit.KlokIcons
import com.sevenstudio.klok.ui.kit.KlokSheet
import com.sevenstudio.klok.ui.kit.PlateShape
import com.sevenstudio.klok.ui.theme.Klok
import com.sevenstudio.klok.ui.theme.fainter
import java.time.LocalTime

/** The quick way to a time: type 7 3 0. Starts with [minutes] shown faintly; the first digit replaces it. */
@Composable
fun TimeKeypad(
    minutes: Int,
    use24Hour: Boolean,
    onSet: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    var entry by remember { mutableStateOf(TimeEntry(use24Hour = use24Hour)) }
    var pm by remember { mutableStateOf(minutes >= 720) }
    val result = if (entry.isEmpty) {
        if (use24Hour) minutes else minutes % 720 + if (pm) 720 else 0
    } else {
        entry.minutesOfDay(pm)
    }

    fun press(change: TimeEntry) {
        haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
        entry = change
    }

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (entry.isEmpty) {
                    TimeFormatting.formatTimeParts(LocalTime.of(minutes / 60, minutes % 60), use24Hour).clockText
                } else {
                    entry.clockText
                },
                style = Klok.type.clock.copy(fontSize = 72.sp, lineHeight = 80.sp),
                color = if (entry.isEmpty) Klok.colors.dim.fainter(0.55f) else Klok.colors.ink,
                maxLines = 1,
                modifier = Modifier.testTag(TestTags.KEYPAD_TIME).semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (!use24Hour) {
                Spacer(Modifier.width(18.dp))
                Column(Modifier.clip(PlateShape).background(Klok.colors.raised)) {
                    for (half in listOf(false, true)) {
                        val chosen = pm == half
                        Box(
                            Modifier
                                .size(64.dp, 44.dp)
                                .clip(PlateShape)
                                .then(if (chosen) Modifier.background(Klok.colors.sun) else Modifier)
                                .selectable(chosen, role = Role.RadioButton) { pm = half }
                                .testTag(if (half) TestTags.KEYPAD_PM else TestTags.KEYPAD_AM),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (half) "pm" else "am",
                                style = Klok.type.label,
                                color = if (chosen) Klok.colors.onSun else Klok.colors.ink,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        for (row in listOf("123", "456", "789", " 0<")) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (key in row) {
                    val part = Modifier.weight(1f)
                    when (key) {
                        ' ' -> Spacer(part)
                        '<' -> Key(null, !entry.isEmpty, { press(entry.erased()) }, part, quiet = true)
                        else -> Key("$key", entry.accepts("$key"), { press(entry.plus("$key")) }, part)
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        KlokButton(
            text = "Set",
            onClick = { result?.let(onSet) },
            kind = ButtonKind.SUN,
            enabled = result != null,
            height = 58.dp,
            modifier = Modifier.fillMaxWidth().testTag(TestTags.KEYPAD_SET),
        )
    }
}

/** [TimeKeypad] in a drawer of its own. */
@Composable
fun TimeKeypadSheet(minutes: Int, use24Hour: Boolean, onDismiss: () -> Unit, onSet: (Int) -> Unit) {
    KlokSheet(title = "Set time", onDismiss = onDismiss) { close ->
        TimeKeypad(minutes, use24Hour, onSet = { chosen -> close { onSet(chosen) } })
    }
}

/** Without [text] it erases. */
@Composable
private fun Key(text: String?, enabled: Boolean, onClick: () -> Unit, modifier: Modifier, quiet: Boolean = false) {
    Box(
        modifier
            .height(58.dp)
            .alpha(if (enabled) 1f else 0.32f)
            .clip(PlateShape)
            .then(if (quiet) Modifier else Modifier.background(Klok.colors.raised))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag(TestTags.keypadKey(text ?: "erase"))
            .then(if (text == null) Modifier.semantics { contentDescription = "Erase" } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (text != null) {
            Text(text, style = Klok.type.minute.copy(fontSize = 27.sp, lineHeight = 32.sp), color = Klok.colors.ink)
        } else {
            Icon(KlokIcons.Backspace, null, tint = Klok.colors.ink, modifier = Modifier.size(26.dp))
        }
    }
}
