package com.sevenstudio.klok.ui.kit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sevenstudio.klok.ui.theme.Klok

/**
 * A switch that looks like a switch: grey and left is off, yellow and right is on.
 * @param muted shows the position without the colour, for a group that is on but paused.
 */
@Composable
fun KlokSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    muted: Boolean = false,
) {
    val haptics = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val slide by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium),
        label = "slide",
    )
    val stretch by animateFloatAsState(if (pressed) 1f else 0f, label = "stretch")
    val colors = Klok.colors
    val off = if (colors.isLandscape) Color.White.copy(alpha = 0.28f) else lerp(colors.ground, colors.ink, 0.30f)
    val track by animateColorAsState(
        when {
            !checked -> off
            muted -> lerp(off, colors.sun, 0.35f)
            else -> colors.sun
        },
        label = "track",
    )
    Box(
        modifier = modifier
            .size(width = 56.dp, height = 48.dp)
            .toggleable(
                value = checked,
                interactionSource = source,
                indication = null,
                role = Role.Switch,
                onValueChange = {
                    haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    onCheckedChange(it)
                },
            )
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(width = 54.dp, height = 32.dp)) {
            drawRoundRect(track, cornerRadius = CornerRadius(size.height / 2))
            // The knob widens under the finger, the way a soft button gives.
            val gap = 3.dp.toPx()
            val tall = size.height - gap * 2
            val wide = tall + 5.dp.toPx() * stretch
            val x = gap + (size.width - gap * 2 - wide) * slide
            drawRoundRect(Color.Black.copy(alpha = 0.18f), Offset(x, gap + 1.dp.toPx()), Size(wide, tall), CornerRadius(tall / 2))
            drawRoundRect(Color.White, Offset(x, gap), Size(wide, tall), CornerRadius(tall / 2))
        }
    }
}
