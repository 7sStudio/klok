package com.sevenstudio.klok.ui.home

import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint as LayerPaint
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.sevenstudio.klok.ui.common.FormattedTimeParts
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.TimeFormatting
import com.sevenstudio.klok.ui.ringing.weather.LETTERS_GLOW_MS
import com.sevenstudio.klok.ui.scene.BehindRidge
import com.sevenstudio.klok.ui.scene.LocalSceneStage
import com.sevenstudio.klok.ui.scene.SilhouetteInk
import com.sevenstudio.klok.ui.scene.SnowInk
import com.sevenstudio.klok.ui.scene.TitleArt
import com.sevenstudio.klok.ui.scene.veil
import com.sevenstudio.klok.ui.theme.Klok
import kotlin.math.abs
import kotlinx.coroutines.delay

/** Height of the header below the status bar. */
private val HeaderHeight = 72.dp
private val Fringe = 34.dp

/** Middle of the small figures, from the status bar. */
private val FiguresAt = 43.dp

/** What enlarged lettering adds to the line above the figures. */
@Composable
private fun extraRoom(): Dp = 20.dp * (LocalDensity.current.fontScale - 1f).coerceAtLeast(0f)

/** Where the time of the next alarm is: 0 standing in the landscape, 1 in the header. */
@Stable
internal class HeaderFlight(startsInHeader: Boolean) {
    var inHeader by mutableStateOf(startsInHeader)
    val way = Animatable(if (startsInHeader) 1f else 0f)

    /** Whether the time is drawn here at all, or by the landscape. */
    var isOut by mutableStateOf(startsInHeader)
    var alpha by mutableFloatStateOf(1f)

    /** The next change of place is no flight. */
    var jumps = false

    /** The light around it from landing until the landscape gives it. */
    var glow by mutableFloatStateOf(0f)
}

/**
 * The time of the next alarm never leaves the screen. It stays in its valley while the page starts to
 * scroll, then lets go and springs into the header, small; back at the top it drops into the valley
 * again. The landscape behind stays what it is.
 */
@Composable
internal fun rememberHeaderFlight(list: LazyListState, isCurrent: Boolean): HeaderFlight {
    val stage = LocalSceneStage.current
    val density = LocalDensity.current
    // The heading has just faded out by then.
    val leaveAt = with(density) { 72.dp.toPx() }
    val returnAt = with(density) { 40.dp.toPx() }
    fun scrolled() = if (list.firstVisibleItemIndex > 0) Float.MAX_VALUE else list.firstVisibleItemScrollOffset.toFloat()

    val flight = remember(list) { HeaderFlight(stage.canLift && scrolled() > leaveAt) }
    LaunchedEffect(flight) {
        var had = stage.time != null
        snapshotFlow { (stage.time != null) to (stage.canLift && scrolled() > if (flight.inHeader) returnAt else leaveAt) }
            .collect { (has, isUp) ->
                // A first or last alarm switched on or off down in the list: nothing stood in the valley that could fly.
                val goesUp = has && isUp
                if (has != had && goesUp != flight.inHeader) flight.jumps = true
                had = has
                flight.inHeader = goesUp
            }
    }
    LaunchedEffect(flight, flight.inHeader, isCurrent) {
        // Behind the editor the letters are the editor's.
        if (!isCurrent) return@LaunchedEffect
        val jumps = flight.jumps
        flight.jumps = false
        if (jumps && flight.inHeader) {
            stage.lifted = true
            flight.way.snapTo(1f)
            flight.alpha = 0f
            flight.isOut = true
            animate(0f, 1f, animationSpec = tween(260)) { value, _ -> flight.alpha = value }
        } else if (jumps) {
            flight.way.snapTo(0f)
            flight.isOut = false
            stage.lifted = false
        } else if (flight.inHeader) {
            stage.lifted = true
            flight.alpha = 1f
            if (!flight.isOut) {
                flight.isOut = true
                // The landscape needs a moment to draw itself without them.
                delay(48)
            }
            flight.way.animateTo(1f, spring(dampingRatio = 0.70f, stiffness = 260f))
        } else if (flight.isOut) {
            flight.way.animateTo(0f, spring(dampingRatio = 0.74f, stiffness = 240f, visibilityThreshold = 0.002f)) {
                // Already in its place to the eye: the mountains may close in front of it.
                if (abs(value) < 0.008f && abs(velocity) < 0.25f) stage.lifted = false
            }
            stage.lifted = false
            delay(LETTERS_RETURN_MS)
            animate(1f, 0f, animationSpec = tween(70)) { value, _ -> flight.alpha = value }
            flight.isOut = false
        } else {
            stage.lifted = false
        }
    }
    // It lights up on touching down, bounce or not, exactly as fast as a wheel that stops.
    val hasLanded by remember(flight) { derivedStateOf { flight.isOut && !flight.inHeader && flight.way.value < TOUCHDOWN } }
    LaunchedEffect(flight, hasLanded, stage.lifted) {
        if (hasLanded && stage.lifted) {
            animate(flight.glow, 1f, animationSpec = tween(LETTERS_GLOW_MS)) { value, _ -> flight.glow = value }
        } else {
            // Its own light fades while that of the landscape comes, or as it takes off.
            animate(flight.glow, 0f, animationSpec = tween(LETTERS_GLOW_MS, delayMillis = if (hasLanded) 20 else 0)) { value, _ -> flight.glow = value }
        }
    }
    return flight
}

/** For the heading: it returns only when the time has flown past it. */
internal fun Modifier.makesWayFor(flight: HeaderFlight) = graphicsLayer {
    alpha = if (flight.isOut) (1f - flight.way.value / 0.45f).coerceIn(0f, 1f) else 1f
}

@Composable
private fun headerBottom(): Dp = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() } + HeaderHeight + extraRoom()

/** What scrolls up fades away before it reaches the header, so that nothing has to cover it there. */
@Composable
internal fun Modifier.fadesUnderHeader(flight: HeaderFlight): Modifier {
    if (!flight.isOut) return this
    val bottom = headerBottom()
    return drawWithContent {
        val hidden = flight.way.value.coerceIn(0f, 1f)
        val end = (bottom + Fringe).toPx()
        clipRect(top = end) { this@drawWithContent.drawContent() }
        // Only the strip that fades needs a layer of its own; for the whole page that would cost every frame.
        val strip = Rect(0f, if (hidden >= 1f) bottom.toPx() else 0f, size.width, end)
        drawIntoCanvas { it.saveLayer(strip, LayerPaint()) }
        clipRect(strip.left, strip.top, strip.right, strip.bottom) { this@drawWithContent.drawContent() }
        drawRect(
            Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 1f - hidden), bottom.toPx() / end to Color.Black.copy(alpha = 1f - hidden), 1f to Color.Black, endY = end,
            ),
            strip.topLeft, strip.size,
            blendMode = BlendMode.DstIn,
        )
        drawIntoCanvas { it.restore() }
    }
}

@Composable
internal fun NextAlarmHeader(uiState: HomeUiState, flight: HeaderFlight, isCurrent: Boolean, onBackToTop: () -> Unit) {
    val stage = LocalSceneStage.current
    val trigger = uiState.nextAlarm?.nextTriggerEpochMillis ?: return
    // While it makes way for the editor, the letters of the stage are the editor's already.
    val held = remember { arrayOfNulls<Any>(2) }
    if (isCurrent) {
        held[0] = stage.art
        held[1] = stage.time
    }
    val art = held[0] as TitleArt? ?: return
    val time = held[1] as FormattedTimeParts? ?: return
    if (!flight.isOut) return

    val context = LocalContext.current
    val density = LocalDensity.current
    val statusBar = WindowInsets.statusBars.getTop(density)
    // As the heading was: dark on a pale sky, light as soon as the land is behind it.
    val overLand by remember(stage) { derivedStateOf { stage.ink != SilhouetteInk || stage.veil(density) > 0.4f } }
    val ink by animateColorAsState(if (overLand) SnowInk else SilhouetteInk, tween(200), label = "ink")

    val extra = extraRoom()
    val pen = remember(art.textSize) { TitleArt.figures(context, art.textSize) }
    val small = remember(art.textSize) { TitleArt.suffix(context, art.textSize) }
    val ridge = remember { BehindRidge() }
    val room = remember { RectF() }
    val shine = remember(time.clockText, art.textSize) { TitleArt.glow(context, time.clockText, art.textSize) }
    val shinePen = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    val shineAt = remember { RectF() }
    val (hourText, minuteText) = time.clockText.split(':').let { it[0] to it[1] }

    Box(
        Modifier.fillMaxSize().drawBehind {
            val way = flight.way.value
            val shrunk = 44.dp.toPx() / art.textSize
            val scale = lerp(1f, shrunk, way)
            val left = lerp(art.hour.left, 24.dp.toPx(), way)
            val middle = statusBar + (FiguresAt + extra).toPx()
            val baseline = lerp(art.hour.bottom - stage.backdrop.shift(), middle + art.textSize * CAP / 2f * shrunk, way)
            val near = way.coerceIn(0f, 1f)
            val colour = androidx.compose.ui.graphics.lerp(stage.lettersInk, ink, near).copy(alpha = flight.alpha)
            pen.color = colour.toArgb()
            small.color = pen.color
            // Down in the valley the mountains stand before it, up here nothing does.
            val behind = 1f - ((way - 0.12f) / 0.33f).coerceIn(0f, 1f)
            room.set(0f, baseline - art.textSize * scale, size.width, baseline + art.textSize * scale * 0.3f)
            val glow = stage.lettersGlow * flight.glow
            if (glow > 0.004f) drawIntoCanvas { canvas ->
                val x = left - TitleArt.glowMargin(art.textSize) * scale
                val y = baseline - art.textSize * TitleArt.GLOW_RISE * scale
                shineAt.set(x, y, x + shine.width * TitleArt.GLOW_SCALE * scale, y + shine.height * TitleArt.GLOW_SCALE * scale)
                shinePen.color = GlowColor.copy(alpha = glow.coerceAtMost(1f)).toArgb()
                // Light spills over the ridge a little, letters do not.
                ridge.draw(canvas.nativeCanvas, stage.ridge, behind * 0.6f, shineAt, art.mask.width.toFloat(), art.mask.height.toFloat(), -stage.backdrop.shift()) {
                    drawBitmap(shine, null, shineAt, shinePen)
                }
            }
            drawIntoCanvas { canvas ->
                ridge.draw(canvas.nativeCanvas, stage.ridge, behind, room, art.mask.width.toFloat(), art.mask.height.toFloat(), -stage.backdrop.shift()) {
                    save()
                    translate(left, baseline)
                    scale(scale, scale)
                    drawText(hourText, 0f, 0f, pen)
                    drawText(":", art.hour.width(), -art.textSize * TitleArt.COLON_LIFT, pen)
                    drawText(minuteText, art.minute.left - art.hour.left, 0f, pen)
                    restore()
                    val meridiem = art.meridiem
                    if (meridiem != null) {
                        // Raised and tiny beside the large figures; on their line and readable beside the small ones.
                        val x = left + lerp(meridiem.left - art.hour.left, art.minute.right - art.hour.left + 5.dp.toPx() / shrunk, near) * scale
                        val raised = (art.hour.bottom - (meridiem.top + small.textSize * 1.02f)) * scale
                        save()
                        translate(x, baseline - lerp(raised, 0f, near))
                        lerp(1f, 18.sp.toPx() / small.textSize, near).let { scale(it, it) }
                        drawText(time.meridiem.orEmpty().lowercase(), 0f, 0f, small)
                        restore()
                    }
                }
            }
        },
    )

    val day = TimeFormatting.dayName(trigger, uiState.nowEpochMillis, uiState.zoneId)
    Box(
        Modifier
            .fillMaxWidth()
            .height(headerBottom())
            .then(
                if (flight.inHeader) {
                    Modifier
                        .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Back to the top", onClick = onBackToTop)
                        .semantics(mergeDescendants = true) { contentDescription = "Next alarm ${time.fullText}" }
                        .testTag(TestTags.HOME_NEXT_ALARM_HEADER)
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.BottomEnd,
    ) {
        val arrives = Modifier.graphicsLayer {
            alpha = ((flight.way.value - 0.55f) / 0.45f).coerceIn(0f, 1f) * flight.alpha
            translationY = (1f - flight.way.value) * 30.dp.toPx()
        }
        Text(
            "Next alarm",
            style = Klok.type.note,
            color = ink.copy(alpha = 0.78f),
            maxLines = 1,
            modifier = Modifier.align(Alignment.BottomStart).height(HeaderHeight + extra).padding(start = 24.dp).then(arrives),
        )
        Column(
            Modifier
                .height(HeaderHeight + extra)
                .padding(end = 24.dp)
                .then(arrives),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Text(day, style = Klok.type.note, color = ink.copy(alpha = 0.78f), maxLines = 1)
            Text(TimeFormatting.spellCountdown(trigger, uiState.nowEpochMillis), style = Klok.type.label, color = ink, maxLines = 1)
        }
    }
}

/** Share of the way that is left when the time has reached its place to the eye, though it still swings. */
private const val TOUCHDOWN = 0.02f

/** Lamp light on the air. */
private val GlowColor = Color(0xFFFFEFD8)

/** Height of the figures as a share of the lettering's size. */
private const val CAP = 0.72f
