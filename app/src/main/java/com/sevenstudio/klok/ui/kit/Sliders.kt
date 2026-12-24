package com.sevenstudio.klok.ui.kit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.theme.Klok
import com.sevenstudio.klok.ui.theme.fainter
import kotlin.math.roundToInt

private fun Modifier.level(name: String, value: Int, range: IntRange, onChange: (Int) -> Unit) = semantics {
    contentDescription = name
    stateDescription = "$value percent"
    progressBarRangeInfo = ProgressBarRangeInfo(
        value.toFloat(), range.first.toFloat()..range.last.toFloat(), (range.last - range.first) / 5 - 1,
    )
    setProgress { target ->
        onChange((target / 5f).roundToInt() * 5)
        true
    }
}

/** The sun moved along the horizon, in steps of five. */
@Composable
fun KlokSlider(
    value: Int,
    onValueChange: (Int) -> Unit,
    range: IntRange,
    name: String,
    modifier: Modifier = Modifier,
) {
    val colors = Klok.colors
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    fun moveTo(x: Float, width: Float, inset: Float) {
        val fraction = ((x - inset) / (width - 2 * inset)).coerceIn(0f, 1f)
        val next = ((range.first + fraction * (range.last - range.first)) / 5f).roundToInt() * 5
        if (next != current) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            change(next.coerceIn(range))
        }
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .level(name, value, range) { change(it.coerceIn(range)) }
            .pointerInput(range) { detectTapGestures { moveTo(it.x, size.width.toFloat(), 14.dp.toPx()) } }
            .pointerInput(range) {
                detectHorizontalDragGestures { pointer, _ ->
                    pointer.consume()
                    moveTo(pointer.position.x, size.width.toFloat(), 14.dp.toPx())
                }
            },
    ) {
        val inset = 14.dp.toPx()
        val y = size.height / 2
        val fraction = ((value - range.first).toFloat() / (range.last - range.first)).coerceIn(0f, 1f)
        val x = inset + (size.width - inset * 2) * fraction
        drawLine(colors.line, Offset(2.dp.toPx(), y), Offset(size.width - 2.dp.toPx(), y), 4.dp.toPx(), StrokeCap.Round)
        drawLine(colors.ink, Offset(2.dp.toPx(), y), Offset(x, y), 4.dp.toPx(), StrokeCap.Round)
        drawCircle(colors.ground, 16.dp.toPx(), Offset(x, y))
        drawCircle(colors.sun, 12.dp.toPx(), Offset(x, y))
    }
}

/**
 * Draws how the sound will grow: a slope from the first note on the left to full volume on the
 * right. Drag the left half to change where it starts, the right half to change where it ends.
 */
@Composable
fun VolumeSlope(
    startPercent: Int,
    peakPercent: Int,
    onStartChange: (Int) -> Unit,
    onPeakChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Klok.colors
    val haptics = LocalHapticFeedback.current
    val start by rememberUpdatedState(startPercent)
    val peak by rememberUpdatedState(peakPercent)
    val changeStart by rememberUpdatedState(onStartChange)
    val changePeak by rememberUpdatedState(onPeakChange)
    fun setStart(raw: Int) {
        val next = raw.coerceIn(5, minOf(95, peak))
        if (next != start) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            changeStart(next)
        }
    }
    fun setPeak(raw: Int) {
        val next = raw.coerceIn(maxOf(10, start), 100)
        if (next != peak) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            changePeak(next)
        }
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(132.dp)
            .clip(PlateShape)
            .background(colors.raised)
            .testTag(TestTags.PROGRESSIVE_START_SLIDER)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val left = down.position.x < size.width / 2
                    val origin = if (left) start else peak
                    val top = down.position.y
                    val travel = size.height * 0.8f
                    // Vertical movement here always means volume, never scrolling.
                    down.consume()
                    drag(down.id) { change ->
                        change.consume()
                        val moved = origin + (top - change.position.y) / travel * 100f
                        val stepped = (moved / 5f).roundToInt() * 5
                        if (left) setStart(stepped) else setPeak(stepped)
                    }
                }
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val pad = 20.dp.toPx()
            val low = size.height - 14.dp.toPx()
            val high = 18.dp.toPx()
            fun y(percent: Int) = low - (low - high) * percent / 100f
            val a = Offset(pad, y(startPercent))
            val b = Offset(size.width - pad, y(peakPercent))
            val hill = Path().apply {
                moveTo(0f, size.height)
                lineTo(0f, a.y)
                lineTo(a.x, a.y)
                cubicTo(a.x + (b.x - a.x) * 0.45f, a.y, a.x + (b.x - a.x) * 0.62f, b.y, b.x, b.y)
                lineTo(size.width, b.y)
                lineTo(size.width, size.height)
                close()
            }
            drawPath(hill, Brush.horizontalGradient(listOf(colors.line, colors.dim.fainter(0.75f))))
            for ((point, core) in listOf(a to colors.ink, b to colors.sun)) {
                drawCircle(colors.raised, 13.dp.toPx(), point)
                drawCircle(core, 9.dp.toPx(), point)
            }
        }
        Row(Modifier.matchParentSize()) {
            Box(Modifier.weight(1f).fillMaxHeight().level("Starting volume", startPercent, 5..95, ::setStart))
            Box(Modifier.weight(1f).fillMaxHeight().level("Full volume", peakPercent, 10..100, ::setPeak))
        }
    }
}
