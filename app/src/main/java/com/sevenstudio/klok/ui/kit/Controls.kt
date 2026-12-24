package com.sevenstudio.klok.ui.kit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.sevenstudio.klok.ui.theme.Klok
import com.sevenstudio.klok.ui.theme.raisedFrom

val PlateShape = RoundedCornerShape(14.dp)

enum class ButtonKind { SUN, PLAIN, QUIET, ALERT, GLASS }

/** Smoked glass for controls that sit on the landscape. */
val GlassTint = Color(0xFF0B1424).copy(alpha = 0.46f)
val GlassRim = Color.White.copy(alpha = 0.20f)

@Composable
fun KlokButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.PLAIN,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 54.dp,
    style: TextStyle = Klok.type.label,
    compact: Boolean = false,
) {
    val colors = Klok.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.97f else 1f, label = "press")
    val fill = when (kind) {
        ButtonKind.SUN -> colors.sun
        ButtonKind.PLAIN -> colors.raised
        ButtonKind.QUIET -> Color.Transparent
        ButtonKind.ALERT -> colors.alert
        ButtonKind.GLASS -> GlassTint
    }
    val content = when (kind) {
        ButtonKind.SUN -> colors.onSun
        ButtonKind.ALERT -> colors.onAlert
        ButtonKind.GLASS -> Color.White
        else -> colors.ink
    }
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = press
                scaleY = press
                alpha = if (enabled) 1f else 0.4f
            }
            .heightIn(min = height)
            .clip(PlateShape)
            .then(if (kind == ButtonKind.PLAIN) Modifier.pageTint(fill, ::raisedFrom) else Modifier.background(fill))
            .then(if (kind == ButtonKind.GLASS) Modifier.border(1.dp, GlassRim, PlateShape) else Modifier)
            .clickable(
                interactionSource = source,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(
                horizontal = when {
                    compact -> 4.dp
                    kind == ButtonKind.QUIET -> 12.dp
                    else -> 20.dp
                },
                vertical = 10.dp,
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            val wide = icon.defaultWidth / icon.defaultHeight
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(24.dp * wide, 24.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = style, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        // A line drawing weighs less than a word: measured centring would look pushed to the right.
        if (icon != null) Spacer(Modifier.width(6.dp))
    }
}

@Composable
fun IconPlate(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    glass: Boolean = false,
    tint: Color = if (glass) Color.White else Klok.colors.ink,
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(PlateShape)
            .then(if (glass) Modifier.background(GlassTint).border(1.dp, GlassRim, PlateShape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
    }
}

/** One of several words; the chosen one is printed on a solid plate. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choice(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    itemTestTag: ((T) -> String)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val colors = Klok.colors
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for ((value, label) in options) {
            val isSelected = value == selected
            val fill by animateColorAsState(if (isSelected) colors.ink else colors.raised, label = "plate")
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 45.dp, minHeight = 46.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(fill)
                    .selectable(selected = isSelected, role = Role.RadioButton) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(value)
                    }
                    .then(if (itemTestTag != null) Modifier.testTag(itemTestTag(value)) else Modifier)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = Klok.type.label,
                    color = if (isSelected) colors.ground else colors.ink,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun KlokField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    error: String? = null,
    leading: ImageVector? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = Klok.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) Text(label, style = Klok.type.label, color = colors.ink)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = Klok.type.body.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.ink),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
            decorationBox = { field ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(PlateShape)
                        .background(colors.raised)
                        .then(if (error != null) Modifier.border(2.dp, colors.alert, PlateShape) else Modifier)
                        .padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (leading != null) Icon(leading, null, tint = colors.dim, modifier = Modifier.size(20.dp))
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty()) Text(placeholder, style = Klok.type.body, color = colors.dim, maxLines = 1)
                        field()
                    }
                    if (trailing != null) trailing() else Spacer(Modifier.width(8.dp))
                }
            },
        )
        if (error != null) Text(error, style = Klok.type.note, color = colors.alert)
    }
}

/** A pane of smoked glass lying on the scene, holding things that belong together. */
@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .frosted()
            .pageTint(smoked(Klok.colors.ground), ::smoked)
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.085f), Color.White.copy(alpha = 0.035f))))
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.05f))), shape)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        content = content,
    )
}

private fun smoked(floor: Color) = lerp(floor, Color.Black, 0.25f).copy(alpha = 0.46f)

/** A titled part of a page. */
@Composable
fun Section(
    title: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        Text(title, style = Klok.type.heading, color = Klok.colors.ink)
        if (note != null) Text(note, style = Klok.type.note, color = Klok.colors.dim)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

/** Steps once when touched and keeps stepping, faster and faster, while held. */
@Composable
fun Modifier.repeatWhileHeld(description: String, onStep: () -> Unit): Modifier {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val step by rememberUpdatedState(onStep)
    return this
        .semantics(mergeDescendants = true) {
            role = Role.Button
            contentDescription = description
            onClick { step(); true }
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown().consume()
                val job = scope.launch {
                    var pause = 420L
                    while (true) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                        step()
                        delay(pause)
                        pause = if (pause > 200L) 130L else (pause * 0.93f).toLong().coerceAtLeast(28L)
                    }
                }
                waitForUpOrCancellation()
                job.cancel()
            }
        }
}

/** Less, how much, more. */
@Composable
fun Stepper(
    value: String,
    name: String,
    onLess: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    lessTag: String? = null,
    moreTag: String? = null,
) {
    Row(modifier.clip(PlateShape).background(Klok.colors.raised), verticalAlignment = Alignment.CenterVertically) {
        for ((icon, label, action, tag) in listOf(
            StepperEnd(KlokIcons.Minus, "Less, $name", onLess, lessTag), null, StepperEnd(KlokIcons.Add, "More, $name", onMore, moreTag),
        ).map { it ?: StepperEnd(null, "", {}, null) }) {
            if (icon == null) {
                Text(
                    value, style = Klok.type.label.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.defaultMinSize(minWidth = 72.dp), textAlign = TextAlign.Center,
                )
            } else {
                Box(
                    Modifier.size(48.dp).repeatWhileHeld(label, action).then(if (tag != null) Modifier.testTag(tag) else Modifier),
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, null, tint = Klok.colors.ink, modifier = Modifier.size(20.dp)) }
            }
        }
    }
}

private data class StepperEnd(val icon: ImageVector?, val label: String, val action: () -> Unit, val tag: String?)

/** A symbol, a word, and how it is set now. Opens something, or unfolds in place. */
@Composable
fun ValueRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null,
    unfolded: Boolean? = null,
    /** Whether there is more behind it; false for something that simply happens. */
    leads: Boolean = true,
    tint: Color = Klok.colors.ink,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(PlateShape)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 58.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
        Text(title, style = Klok.type.body, color = tint, maxLines = 1)
        Text(
            value.orEmpty(), style = Klok.type.body, color = Klok.colors.dim, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f),
        )
        if (leads) Icon(
            when (unfolded) {
                null -> KlokIcons.Next
                true -> KlokIcons.Up
                false -> KlokIcons.Down
            },
            null, tint = Klok.colors.dim, modifier = Modifier.size(18.dp),
        )
    }
}

/** A thing to do right now, big enough to hit without looking. */
@Composable
fun ActionTile(icon: ImageVector, text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(PlateShape)
            .background(Klok.colors.raised)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 84.dp)
            .padding(vertical = 14.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, null, tint = Klok.colors.ink, modifier = Modifier.size(26.dp))
        Text(text, style = Klok.type.label, color = Klok.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A line of a page: what it is, how it is set, and the thing that changes it. */
@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    detailColor: Color = Klok.colors.dim,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clip(PlateShape).clickable(onClick = onClick) else Modifier)
            .heightIn(min = 60.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = Klok.colors.ink, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Klok.type.body, color = Klok.colors.ink)
            if (!detail.isNullOrBlank()) Text(detail, style = Klok.type.note, color = detailColor)
        }
        when {
            trailing != null -> trailing()
            onClick != null -> Icon(KlokIcons.Next, null, tint = Klok.colors.dim, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    switchModifier: Modifier = Modifier,
    detail: String? = null,
    icon: ImageVector? = null,
) {
    SettingRow(title, modifier, detail, icon = icon) {
        KlokSwitch(checked, onCheckedChange, switchModifier, description = title)
    }
}

/** A setting whose choices are always in view. */
@Composable
fun <T> ChoiceRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    itemTestTag: ((T) -> String)? = null,
) {
    Column(modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Text(title, style = Klok.type.body, color = Klok.colors.ink)
        if (detail != null) Text(detail, style = Klok.type.note, color = Klok.colors.dim)
        Spacer(Modifier.height(8.dp))
        Choice(options, selected, onSelect, itemTestTag = itemTestTag)
    }
}

/** Something the user must know or act on. */
@Composable
fun Notice(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    urgent: Boolean = false,
    actions: @Composable () -> Unit,
) {
    val colors = Klok.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (urgent) Modifier.background(colors.alert) else Modifier.pageTint(colors.raised, ::raisedFrom))
            .padding(start = 18.dp, end = 10.dp, top = 16.dp, bottom = 8.dp),
    ) {
        val content = if (urgent) colors.onAlert else colors.ink
        Text(title, style = Klok.type.label.copy(fontSize = Klok.type.body.fontSize), color = content)
        Spacer(Modifier.height(3.dp))
        Text(body, style = Klok.type.note, color = content.copy(alpha = 0.86f), modifier = Modifier.padding(end = 8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { actions() }
    }
}

/** A word that acts, for use inside [Notice] and dialogs. */
@Composable
fun WordButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Klok.colors.ink,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(PlateShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Klok.type.label, color = color.copy(alpha = if (enabled) 1f else 0.4f))
    }
}
