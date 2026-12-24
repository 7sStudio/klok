package com.sevenstudio.klok.ui.home

import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint as LayerPaint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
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
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.TimeFormatting
import com.sevenstudio.klok.ui.ringing.weather.LETTERS_LAND_MS
import com.sevenstudio.klok.ui.ringing.weather.LettersIn
import com.sevenstudio.klok.ui.scene.BehindRidge
import com.sevenstudio.klok.ui.scene.InkText
import com.sevenstudio.klok.ui.scene.LocalSceneStage
import com.sevenstudio.klok.ui.scene.SnowInk
import com.sevenstudio.klok.ui.scene.TitleArt
import com.sevenstudio.klok.ui.scene.TitleArt.Companion.drawPieces
import com.sevenstudio.klok.ui.scene.veil
import com.sevenstudio.klok.ui.theme.Klok
import kotlin.math.abs
import kotlin.math.pow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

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

    /** Whether the time is drawn here at all, or only by the landscape. */
    var isOut by mutableStateOf(startsInHeader)

    /**
     * False for the first few frames, in which all that a flight needs is drawn once, too faint to be seen: the
     * GPU has to translate its programs, and that would hold up the first one.
     */
    var isRehearsed by mutableStateOf(startsInHeader)

    /** Strength of the letters that are drawn here, and of the light around them. */
    val own = Animatable(1f)
    val shine = Animatable(1f)
}

/**
 * The time of the next alarm never leaves the screen. It stays in its valley while the page starts to
 * scroll, then lets go and springs into the header, small; back at the top it drops into the valley
 * again. The landscape behind stays what it is.
 *
 * The letters here and those of the landscape are the same to the eye, so for a moment both can be
 * there. That is why nothing has to wait: the flight starts at once, on top of letters that are only
 * just being taken away, and ends on top of letters that already stand there.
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
        snapshotFlow { stage.canLift && scrolled() > if (flight.inHeader) returnAt else leaveAt }.collect { flight.inHeader = it }
    }
    LaunchedEffect(flight, flight.inHeader, isCurrent) {
        // Behind the editor the letters are the editor's.
        if (!isCurrent) return@LaunchedEffect
        if (flight.inHeader) {
            // Its light comes on as that of the landscape goes out.
            if (!flight.isOut) flight.shine.snapTo(0f)
            launch { flight.shine.animateTo(1f, tween(60, delayMillis = 16, easing = LinearEasing)) }
            flight.own.snapTo(1f)
            flight.isOut = true
            stage.lifted = true
            flight.way.animateTo(1f, spring(dampingRatio = 0.70f, stiffness = 260f))
        } else if (flight.isOut) {
            flight.own.snapTo(1f)
            stage.landsGently = true
            launch { flight.shine.animateTo(1f, tween(60)) }
            coroutineScope {
                val landing = launch {
                    flight.way.animateTo(0f, spring(dampingRatio = 0.74f, stiffness = 240f, visibilityThreshold = 0.0008f)) {
                        // In its place to the pixel: the landscape may light its own underneath. No hurry, both look the same.
                        if (abs(value) < 0.0012f && abs(velocity) < 0.03f) stage.lifted = false
                    }
                    stage.lifted = false
                }
                // Only once the landscape's own light can be seen does this one go down, just as fast as that comes
                // up. How long it took to answer makes no difference: nobody is ever without light.
                snapshotFlow { stage.lifted }.first { !it }
                snapshotFlow { stage.letters }.first { it != LettersIn.NOWHERE }
                flight.shine.animateTo(0f, tween(LETTERS_LAND_MS, easing = Easing { it.pow(LIGHT_ADDS_UP) }))
                landing.join()
            }
            snapshotFlow { stage.standing }.first { it }
            flight.own.animateTo(0f, tween(50))
            flight.isOut = false
        } else {
            stage.lifted = false
        }
    }
    return flight
}

/**
 * One text giving way to another. Made together with the first frame that knows the new text, so there is
 * none in which that shows before its time.
 */
private class Turn(before: Turn?, var to: TitleArt) {
    val from = before?.to

    /** Less than 1 if the old text had not come up in full itself. */
    val fromStrength = before?.share?.value ?: 0f

    /** Share of the new text. */
    val share = Animatable(if (before == null) 1f else 0f)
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
    if (!flight.isOut && flight.isRehearsed) return this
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
    val trigger = uiState.nextAlarm?.nextTriggerEpochMillis
    // While it makes way for the editor, the letters of the stage are the editor's already.
    val held = remember { arrayOfNulls<TitleArt>(1) }
    if (isCurrent) held[0] = stage.art
    val art = held[0] ?: return
    if (!flight.isOut && flight.isRehearsed) return
    LaunchedEffect(flight) {
        repeat(4) { withFrameNanos { } }
        flight.isRehearsed = true
    }

    val context = LocalContext.current
    val density = LocalDensity.current
    val statusBar = WindowInsets.statusBars.getTop(density)
    // As the heading was: dark on a pale sky, light as soon as the land is behind it.
    val foot = statusBar + with(density) { HeaderHeight.toPx() }
    val overlap = with(density) { 48.dp.toPx() }
    fun ink(): Color {
        val land = art.height * LAND_FROM - stage.backdrop.shift()
        return lerp(stage.ink, SnowInk, maxOf((foot - land) / overlap, (stage.veil(density) - 0.30f) / 0.20f).coerceIn(0f, 1f))
    }

    val extra = extraRoom()
    val pen = remember(art.textSize) { TitleArt.figures(context, art.textSize) }
    val small = remember(art.textSize) { TitleArt.suffix(context, art.textSize) }
    val ridge = remember { BehindRidge() }
    val room = remember { RectF() }
    val shinePen = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    val shineAt = remember { RectF() }

    // Another time while it is up here: the old one fades as the new one appears.
    val turns = remember { arrayOfNulls<Turn>(1) }
    val turn = remember(art.text) { Turn(turns[0], art).also { turns[0] = it } }
    SideEffect { turn.to = art }
    LaunchedEffect(turn) { turn.share.animateTo(1f, tween(220)) }

    fun DrawScope.letters(of: TitleArt, strength: Float) {
        if (strength <= 0.004f) return
        val way = if (flight.isOut) flight.way.value else REHEARSED_AT
        val shrunk = 44.dp.toPx() / of.textSize
        val scale = lerp(1f, shrunk, way)
        val left = lerp(of.hour.left, 24.dp.toPx(), way)
        val middle = statusBar + (FiguresAt + extra).toPx()
        val lift = -stage.backdrop.shift()
        val baseline = lerp(of.hour.bottom + lift, middle + of.textSize * CAP / 2f * shrunk, way)
        val near = way.coerceIn(0f, 1f)
        // Down in the valley the mountains stand before it, up here nothing does.
        val behind = 1f - ((way - 0.12f) / 0.33f).coerceIn(0f, 1f)
        val width = of.width.toFloat()
        val height = of.height.toFloat()
        // The closer to its place, the brighter: by the time it lands it shines as it will there.
        val approach = 1f - ((abs(way) - GLOWS_FROM) / 0.60f).coerceIn(0f, 1f)
        val glow = TitleArt.GLOW_STRENGTH * stage.lettersGlow * approach * approach * (3f - 2f * approach) * flight.shine.value * strength
        if (glow > 0.004f) drawIntoCanvas { canvas ->
            val shine = of.glow
            val x = left - TitleArt.glowMargin(of.textSize) * scale
            val y = baseline - of.textSize * TitleArt.GLOW_RISE * scale
            shineAt.set(x, y, x + shine.width * TitleArt.GLOW_SCALE * scale, y + shine.height * TitleArt.GLOW_SCALE * scale)
            shinePen.color = Color.White.copy(alpha = glow.coerceAtMost(1f)).toArgb()
            // Light spills over the ridge, letters do not.
            ridge.draw(canvas.nativeCanvas, stage.ridge, behind * 0.25f, shineAt, width, height, lift) { drawBitmap(shine, null, shineAt, shinePen) }
        }
        pen.color = lerp(stage.lettersInk, ink(), near).copy(alpha = strength * flight.own.value).toArgb()
        small.color = pen.color
        room.set(0f, baseline - of.textSize * scale, size.width, baseline + of.textSize * scale * 0.3f)
        drawIntoCanvas { canvas ->
            ridge.draw(canvas.nativeCanvas, stage.ridge, behind, room, width, height, lift) {
                save()
                translate(left, baseline)
                scale(scale, scale)
                drawPieces(of.pieces, pen)
                restore()
                val meridiem = of.meridiem
                if (meridiem != null) {
                    // Raised and tiny beside the large figures; on their line and readable beside the small ones.
                    val x = left + lerp(meridiem.left - of.hour.left, of.right - of.hour.left + 5.dp.toPx() / shrunk, near) * scale
                    val raised = (of.hour.bottom - (meridiem.top + small.textSize * 1.02f)) * scale
                    save()
                    translate(x, baseline - lerp(raised, 0f, near))
                    lerp(1f, 18.sp.toPx() / small.textSize, near).let { scale(it, it) }
                    drawText(of.text.substringAfter(' ').lowercase(), 0f, 0f, small)
                    restore()
                }
            }
        }
    }

    Box(
        Modifier.fillMaxSize().drawBehind {
            val share = turn.share.value
            if (flight.isOut && share < 1f) turn.from?.let { letters(it, turn.fromStrength * (1f - share)) }
            letters(art, if (flight.isOut) share else REHEARSED_WITH)
        },
    )

    val day = trigger?.let { TimeFormatting.dayName(it, uiState.nowEpochMillis, uiState.zoneId) }.orEmpty()
    val countdown = trigger?.let { TimeFormatting.spellCountdown(it, uiState.nowEpochMillis) } ?: "Nothing will ring"
    Box(
        Modifier
            .fillMaxWidth()
            .height(headerBottom())
            .then(
                if (flight.inHeader) {
                    Modifier
                        .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Back to the top", onClick = onBackToTop)
                        .semantics(mergeDescendants = true) { contentDescription = if (trigger != null) "Next alarm ${art.text}" else "No alarm is on" }
                        .testTag(TestTags.HOME_NEXT_ALARM_HEADER)
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.BottomEnd,
    ) {
        val arrives = Modifier.graphicsLayer {
            alpha = ((flight.way.value - 0.55f) / 0.45f).coerceIn(0f, 1f)
            translationY = (1f - flight.way.value) * 30.dp.toPx()
        }
        InkText(
            if (trigger != null) "Next alarm" else "Alarms",
            style = Klok.type.note,
            color = { ink().copy(alpha = 0.78f) },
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
            InkText(day, style = Klok.type.note, color = { ink().copy(alpha = 0.78f) }, maxLines = 1)
            InkText(countdown, style = Klok.type.label, color = { ink() }, maxLines = 1)
        }
    }
}

/** Where the woods begin to be dark behind the letters, as a share of the picture's height from above. */
private const val LAND_FROM = 0.66f

/** Share of the way that is left when the time shines in full: well before it is there. */
private const val GLOWS_FROM = 0.18f

/** Faint light on a dark sky already looks bright: the eye has half of it well before half the time. */
private const val LIGHT_ADDS_UP = 0.70f

/** Half behind the mountains, and just more than nothing. */
private const val REHEARSED_AT = 0.25f
private const val REHEARSED_WITH = 0.006f

/** Height of the figures as a share of the lettering's size. */
private const val CAP = 0.72f
