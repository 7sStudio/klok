package com.sevenstudio.klok.ui.kit

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sevenstudio.klok.ui.theme.Klok
import kotlin.math.PI
import kotlin.math.sin

/**
 * On and off, as day and night: the sun comes up from behind the ridge and crosses to the right.
 * @param muted shows the position without the light, for an alarm whose group is off.
 */
@Composable
fun SunSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    muted: Boolean = false,
) {
    val haptics = LocalHapticFeedback.current
    val rise by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "sunrise",
    )
    val colors = Klok.colors
    Box(
        modifier = modifier
            .size(width = 60.dp, height = 48.dp)
            .toggleable(
                value = checked,
                interactionSource = remember { MutableInteractionSource() },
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
        Canvas(Modifier.size(width = 58.dp, height = 34.dp)) {
            drawDaybreak(
                progress = rise,
                nightTop = if (colors.isDark) Color(0xFF0C1427) else Color(0xFF9DB0C1),
                nightLow = if (colors.isDark) Color(0xFF2A3B63) else Color(0xFFB4C4D1),
                land = if (colors.isDark) Color(0xFF0A1122) else Color(0xFF6F8397),
                restingSun = if (colors.isDark) Color(0xFF7E8FB3) else Color(0xFFE9EFF4),
                light = if (muted) 0.18f else 1f,
                corner = 11.dp.toPx(),
                sunRadius = 8.dp.toPx(),
            )
        }
    }
}

/**
 * A little landscape in a window. [progress] 0 is night with the sun half hidden on the left,
 * 1 is full morning with the sun high on the right.
 */
internal fun DrawScope.drawDaybreak(
    progress: Float,
    nightTop: Color,
    nightLow: Color,
    land: Color,
    restingSun: Color,
    light: Float,
    corner: Float,
    sunRadius: Float,
) {
    val p = progress.coerceIn(-0.1f, 1.1f)
    val glow = p.coerceIn(0f, 1f) * light
    val window = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(corner))) }
    clipPath(window) {
        drawRect(
            Brush.verticalGradient(
                listOf(lerp(nightTop, Color(0xFF6FB4EA), glow), lerp(nightLow, Color(0xFFFFE2A8), glow)),
            ),
        )
        val inset = sunRadius * 1.75f
        val x = inset + (size.width - inset * 2f) * p
        // Climbs quickly, then drifts across.
        val climb = sin(p.coerceIn(0f, 1f) * PI.toFloat() / 2f)
        val y = size.height * 0.66f - (size.height * 0.66f - inset * 0.92f) * climb
        val sun = lerp(restingSun, Color(0xFFFFB51F), glow)
        if (glow > 0f) drawCircle(Color.White.copy(alpha = 0.35f * glow), sunRadius * 1.5f, Offset(x, y))
        drawCircle(sun, sunRadius, Offset(x, y))
        drawPath(ridge(size), lerp(land, Color(0xFF2F6B58), glow))
    }
}

/** Two shoulders with a saddle between them, as in the ringing scene. */
private fun ridge(size: Size) = Path().apply {
    val w = size.width
    val h = size.height
    moveTo(0f, h)
    lineTo(0f, h * 0.66f)
    lineTo(w * 0.10f, h * 0.60f)
    lineTo(w * 0.30f, h * 0.80f)
    lineTo(w * 0.46f, h * 0.88f)
    lineTo(w * 0.66f, h * 0.76f)
    lineTo(w * 0.86f, h * 0.62f)
    lineTo(w, h * 0.70f)
    lineTo(w, h)
    close()
}
