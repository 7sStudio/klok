package com.sevenstudio.klok.ui.kit

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val DeleteRed = Color(0xFFFA746F)
private val OnDeleteRed = Color(0xFF4A0509)

/**
 * Pushed to the left, a card makes room for a red one with a bin, as in Pixel's own clock. Let go far
 * enough and the card leaves; [onDelete] is expected to take it off the page, and to offer a way back.
 */
@Composable
fun SwipeToDelete(
    description: String,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    corner: Dp = 26.dp,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val delete by rememberUpdatedState(onDelete)
    // How far the card has been pushed.
    var shift by remember { mutableFloatStateOf(0f) }
    var returning by remember { mutableStateOf<Job?>(null) }
    var width by remember { mutableIntStateOf(1) }
    var farEnough by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val bin = rememberVectorPainter(KlokIcons.Bin)
    // Always out to where a row ends.
    val outwards = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f

    fun leave() {
        if (leaving) return
        leaving = true
        returning?.cancel()
        scope.launch {
            animate(shift, width.toFloat(), animationSpec = tween(180)) { value, _ -> shift = value }
            delete()
        }
    }

    Box(
        modifier
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .semantics { customActions = listOf(CustomAccessibilityAction(description) { leave(); true }) }
            .drawBehind {
                val room = shift - 3.dp.toPx()
                if (room <= 0f) return@drawBehind
                val left = if (outwards < 0f) size.width - room else 0f
                val radius = min(corner.toPx(), room / 2f)
                drawRoundRect(DeleteRed, Offset(left, 0f), Size(room, size.height), CornerRadius(radius))
                val icon = 26.dp.toPx()
                // In the middle of a narrow gap; once there is room it stays where it is.
                val fromEdge = min(room / 2f, 38.dp.toPx())
                val x = if (outwards < 0f) size.width - fromEdge else fromEdge
                clipRect(left, 0f, left + room, size.height) {
                    translate(x - icon / 2f, (size.height - icon) / 2f) {
                        with(bin) { draw(Size(icon, icon), colorFilter = ColorFilter.tint(OnDeleteRed)) }
                    }
                }
            }
            .draggable(
                state = rememberDraggableState { delta ->
                    if (leaving) return@rememberDraggableState
                    shift = (shift + delta * outwards).coerceIn(0f, width.toFloat())
                    val far = shift > width * FAR_ENOUGH
                    if (far != farEnough) {
                        farEnough = far
                        haptics.performHapticFeedback(
                            if (far) HapticFeedbackType.GestureThresholdActivate else HapticFeedbackType.SegmentTick,
                        )
                    }
                },
                orientation = Orientation.Horizontal,
                onDragStarted = { returning?.cancel() },
                onDragStopped = { velocity ->
                    val speed = velocity * outwards
                    val fast = with(density) { 900.dp.toPx() }
                    val started = shift > with(density) { 56.dp.toPx() }
                    farEnough = false
                    if ((shift > width * FAR_ENOUGH && speed > -fast) || (started && speed > fast)) {
                        leave()
                    } else if (!leaving) {
                        returning = scope.launch {
                            animate(shift, 0f, animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)) { value, _ ->
                                shift = value.coerceAtLeast(0f)
                            }
                        }
                    }
                },
            ),
    ) {
        Box(Modifier.offset { IntOffset((shift * outwards).roundToInt(), 0) }) { content() }
    }
}

private const val FAR_ENOUGH = 0.4f
