package com.sevenstudio.klok.ui.home

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.ringing.weather.LETTERS_GLOW_MS
import com.sevenstudio.klok.ui.scene.BehindRidge
import com.sevenstudio.klok.ui.scene.TitleArt
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One endless drum of numbers. */
@Stable
private class Wheel(private val count: Int, start: Int, private val scope: CoroutineScope) {
    /** How far it has been turned, in numbers. */
    var turn by mutableFloatStateOf(start.toFloat())
        private set
    var isTurning by mutableStateOf(false)
        private set
    var onValue: () -> Unit = {}

    private var job: Job? = null

    val value: Int get() = turn.roundToInt().mod(count)

    /** Put there from outside, without a ride. */
    fun jumpTo(number: Int) {
        if (isTurning || value == number) return
        turn = number.toFloat()
    }

    fun grab() {
        job?.cancel()
    }

    fun hold() {
        isTurning = true
    }

    fun turnBy(numbers: Float) = moveTo(turn + numbers)

    /** Races off with the speed of the finger, runs out, and comes to rest exactly on a number. */
    fun release(velocity: Float) {
        job = scope.launch {
            val run = WheelRun.of(turn, velocity, count)
            var speed = run.speed
            if (abs(run.goal - turn) > WheelRun.CATCH) {
                AnimationState(turn, run.speed).animateDecay(exponentialDecay(run.rate / WheelRun.COMPOSE_BRAKE)) {
                    speed = this.velocity
                    moveTo(value)
                    if (abs(run.goal - value) <= WheelRun.CATCH) cancelAnimation()
                }
            }
            animate(turn, run.goal, speed, spring(Spring.DampingRatioNoBouncy, WheelRun.CATCH_STIFFNESS, 0.02f)) { at, _ ->
                moveTo(at)
                // At rest to the eye; the landscape may take the figures back.
                if (abs(run.goal - at) < 0.05f) isTurning = false
            }
            isTurning = false
        }
    }

    private fun moveTo(next: Float) {
        val before = value
        turn = next
        if (value != before) onValue()
    }
}

/**
 * How a wheel runs out after a flick, its speed falling off as v(t) = v * e^(-rate * t).
 *
 * A gentle flick follows the iPhone's curve for scrolling, which keeps 99.8 % of the speed every
 * millisecond and so travels v / 2 numbers. For a page that is right at any speed, but on a drum the
 * far end is only half a turn away; beyond that a harder flick just passes the same numbers again.
 * So the travel levels off towards half a turn, travel = half * tanh(v / (2 * half)), by braking
 * harder the harder it was flicked. It still leaves as fast as the finger.
 */
internal class WheelRun private constructor(val goal: Float, val speed: Float, val rate: Float) {
    companion object {
        /** -1000 * ln(0.998): what UIScrollView.DecelerationRate.normal takes off per second. */
        const val GENTLE_RATE = 2.002f

        /** Compose's exponentialDecay brakes at this many times its multiplier. */
        const val COMPOSE_BRAKE = 4.2f

        /** This close to its goal, in numbers, the wheel falls into place instead of creeping there. */
        const val CATCH = 0.6f
        const val CATCH_STIFFNESS = 160f

        /** Faster than this, for every number of half a turn, nothing could be seen but a blur. */
        private const val TOP_SPEED = 2.5f

        /** @param velocity in numbers per second. @param count how many numbers there are on the drum. */
        fun of(from: Float, velocity: Float, count: Int): WheelRun {
            val half = count / 2f
            val speed = velocity.coerceIn(-TOP_SPEED * half, TOP_SPEED * half)
            val travel = half * tanh(speed / (GENTLE_RATE * half))
            val goal = (from + travel).roundToInt().toFloat()
            val distance = goal - from
            val rate = if (abs(travel) > 0.01f) speed / travel else GENTLE_RATE
            // Made to stop on a number rather than near one.
            return WheelRun(goal, distance * rate, rate)
        }
    }
}

/**
 * Hours and minutes as two wheels standing in the landscape. At rest the chosen time belongs to the
 * picture and only its neighbours are drawn here; while a wheel turns, all of it is. Touching the
 * time without turning it is [onType].
 *
 * Coordinates are those of [art], so this must cover the picture exactly.
 */
@Composable
internal fun TimeWheels(
    art: TitleArt,
    ridge: Bitmap?,
    minutes: Int,
    use24Hour: Boolean,
    darkLetters: Boolean,
    ink: Color,
    onChange: (Int) -> Unit,
    onTurning: (Boolean) -> Unit,
    onType: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val hours = remember { Wheel(24, minutes / 60, scope) }
    val mins = remember { Wheel(60, minutes % 60, scope) }
    val change by rememberUpdatedState(onChange)
    val turning = hours.isTurning || mins.isTurning
    val report by rememberUpdatedState(onTurning)

    DisposableEffect(hours, mins) {
        var felt = 0L
        val tell = {
            // At full speed single ticks would melt into a buzz.
            val now = System.nanoTime()
            if (now - felt > 28_000_000L) {
                felt = now
                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            }
            change(hours.value * 60 + mins.value)
        }
        hours.onValue = tell
        mins.onValue = tell
        onDispose { }
    }
    LaunchedEffect(minutes) {
        hours.jumpTo(minutes / 60)
        mins.jumpTo(minutes % 60)
    }

    // The place of the figures depends on how many there are in the hour: glide there.
    var aside by remember { mutableFloatStateOf(0f) }
    val before = remember { floatArrayOf(art.hour.right) }
    if (before[0] != art.hour.right) {
        aside += before[0] - art.hour.right
        before[0] = art.hour.right
    }
    LaunchedEffect(art.hour.right) {
        if (aside != 0f) animate(aside, 0f, animationSpec = tween(LETTERS_GLIDE_MS)) { value, _ -> aside = value }
    }

    // 1 while the letters are out of the landscape. They go back once it has had time to draw them.
    var lift by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(turning) {
        report(turning)
        if (turning) {
            lift = 1f
        } else if (lift > 0f) {
            delay(LETTERS_RETURN_MS)
            if (aside != 0f) delay(LETTERS_GLIDE_MS + 20L)
            animate(lift, 0f, animationSpec = tween(70)) { value, _ -> lift = value }
        }
    }

    val pen = remember(art.textSize) { TitleArt.figures(context, art.textSize) }
    val capHeight = remember(pen) { android.graphics.Rect().also { pen.getTextBounds("0", 0, 1, it) }.height().toFloat() }
    val baseline = art.hour.bottom
    val small = remember(pen) { TitleArt.suffix(context, art.textSize) }

    val mountains = remember { BehindRidge() }
    val room = remember { RectF() }

    fun DrawScope.drum(wheel: Wheel, right: Float, text: (Int) -> String) {
        val radius = capHeight * RADIUS
        val middle = baseline - capHeight / 2f
        val turn = wheel.turn
        val first = floor(turn).toInt() - 1
        for (row in first..first + 3) {
            val away = row - turn
            val angle = away * STEP
            if (abs(angle) > 1.45f) continue
            val squeeze = cos(angle)
            val near = abs(away).coerceAtMost(1f)
            var alpha = 1f + (NEIGHBOUR - 1f) * near
            // Fades to nothing towards the edge of the drum.
            alpha *= (1f - (abs(away) - 1f).coerceIn(0f, 1f))
            if (near < 0.02f) alpha *= lift
            if (alpha <= 0.01f) continue
            // Over the dark land only light figures can be read.
            val colour = if (away > 0f && darkLetters) lerp(ink, Color.White, near) else ink
            val label = text(row)
            val width = pen.measureText(label)
            pen.color = colour.copy(alpha = alpha).toArgb()
            drawIntoCanvas { canvas ->
                val at = middle + radius * sin(angle)
                room.set(right + aside - width * 1.1f, at - capHeight * 0.7f, right + aside + width * 0.1f, at + capHeight * 0.7f)
                // The one that is chosen, or about to be, settles behind the mountains.
                val behind = 1f - (near / 0.5f).coerceAtMost(1f)
                mountains.draw(canvas.nativeCanvas, ridge, behind, room, art.mask.width.toFloat(), art.mask.height.toFloat(), 0f) {
                    save()
                    translate(right + aside - width / 2f, at)
                    scale(0.55f + 0.45f * squeeze, squeeze)
                    drawText(label, -width / 2f, capHeight / 2f, pen)
                    restore()
                }
            }
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().drawBehind {
                drum(hours, art.hour.right) { row ->
                    val hour = row.mod(24)
                    if (use24Hour) "%02d".format(hour) else "${(hour + 11) % 12 + 1}"
                }
                drum(mins, art.minute.right) { "%02d".format(it.mod(60)) }
                if (lift > 0.01f) {
                    pen.color = ink.copy(alpha = lift).toArgb()
                    small.color = pen.color
                    room.set(0f, art.hour.top - capHeight * 0.3f, size.width, baseline + capHeight * 0.3f)
                    drawIntoCanvas {
                        mountains.draw(it.nativeCanvas, ridge, 1f, room, art.mask.width.toFloat(), art.mask.height.toFloat(), 0f) {
                            drawText(":", art.hour.right + aside, baseline - pen.textSize * TitleArt.COLON_LIFT, pen)
                            art.meridiem?.let { at ->
                                drawText(if (minutes < 720) "am" else "pm", at.left + aside, at.top + small.textSize * 1.02f, small)
                            }
                        }
                    }
                }
            },
        )
        with(LocalDensity.current) {
            // The neighbours can be taken hold of as well.
            val reach = (capHeight * 1.0f).toDp()
            val top = art.hour.top.toDp() - reach
            val tall = art.hour.height().toDp() + reach * 2
            val middle = ((art.hour.right + art.minute.left) / 2f).toDp()
            val end = art.meridiem?.left?.toDp() ?: maxWidth
            WheelTouch("Hour", hours, minutes / 60, 0..23, 54.dp, { change(it * 60 + minutes % 60) }, onType, Modifier.absoluteOffset(0.dp, top).size(middle, tall).testTag(TestTags.WHEEL_HOUR))
            WheelTouch("Minutes", mins, minutes % 60, 0..59, 42.dp, { change(minutes / 60 * 60 + it) }, onType, Modifier.absoluteOffset(middle, top).size(end - middle, tall).testTag(TestTags.WHEEL_MINUTE))
        }
    }
}

@Composable
private fun WheelTouch(
    name: String,
    wheel: Wheel,
    value: Int,
    range: IntRange,
    /** How far a finger moves for one number. */
    travel: Dp,
    onPick: (Int) -> Unit,
    onType: () -> Unit,
    modifier: Modifier,
) {
    val pick by rememberUpdatedState(onPick)
    val type by rememberUpdatedState(onType)
    Box(
        modifier
            .pointerInput(wheel, travel) {
                val unit = travel.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val wasTurning = wheel.isTurning
                    wheel.grab()
                    val tracker = VelocityTracker()
                    tracker.addPointerInputChange(down)
                    var over = 0f
                    val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, slop ->
                        change.consume()
                        over = slop
                    }
                    if (start == null) {
                        val lifted = currentEvent.changes.all { !it.pressed && !it.isConsumed }
                        if (wasTurning) wheel.release(0f) else if (lifted) type()
                        return@awaitEachGesture
                    }
                    wheel.hold()
                    wheel.turnBy(-over / unit)
                    tracker.addPointerInputChange(start)
                    verticalDrag(start.id) { change ->
                        tracker.addPointerInputChange(change)
                        wheel.turnBy(-(change.position.y - change.previousPosition.y) / unit)
                        change.consume()
                    }
                    wheel.release(-tracker.calculateVelocity().y / unit)
                }
            }
            .semantics {
                contentDescription = name
                stateDescription = "$value"
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat(), range.last - 1)
                setProgress { goal -> pick(goal.roundToInt().coerceIn(range)); true }
                onClick("Type the time") { type(); true }
            },
    )
}

/** How long the landscape takes to have its letters back, a frame or two of delay included. */
internal const val LETTERS_RETURN_MS = LETTERS_GLOW_MS + 35L

/** How long the figures take to make room for one more. */
internal const val LETTERS_GLIDE_MS = 180

/** Angle between two numbers on the drum, in radians, and the drum's radius in figure heights. */
private const val STEP = 0.72f
private const val RADIUS = 1.75f
private const val NEIGHBOUR = 0.34f
