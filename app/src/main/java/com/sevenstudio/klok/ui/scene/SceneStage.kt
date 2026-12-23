package com.sevenstudio.klok.ui.scene

import android.app.Activity
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import com.sevenstudio.klok.ui.ringing.weather.StageMemory
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.Image
import com.sevenstudio.klok.ui.kit.Backdrop
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import com.sevenstudio.klok.model.WeatherSnapshot
import com.sevenstudio.klok.ui.common.FormattedTimeParts
import com.sevenstudio.klok.ui.ringing.weather.SKY_DISSOLVE_MS
import com.sevenstudio.klok.ui.ringing.weather.SceneStageView
import com.sevenstudio.klok.ui.theme.LocalCadenceDarkTheme
import com.sevenstudio.klok.ui.theme.NightColors

data class SkyMoment(val epochMillis: Long, val place: Place, val forecast: WeatherSnapshot?) {
    fun morning(at: Long = epochMillis) = Morning.at(at, place, forecast)
}

/** Letters over a pale sky, as dark as the mountains. */
val SilhouetteInk = Color(0xFF13233A)
val SnowInk = Color(0xFFFFF9EC)

/**
 * The window at the top of the app. It outlives the screens so that the landscape never has to be
 * built twice; whichever screen is in front says which morning it shows.
 */
@Stable
class SceneStageState {
    /** The moment to show; the sky before dissolves into it. */
    var moment by mutableStateOf<SkyMoment?>(null)
    internal var morning by mutableStateOf<Morning?>(null)
    var time by mutableStateOf<FormattedTimeParts?>(null)

    /** Pixels the page has scrolled over the window. */
    var scroll by mutableFloatStateOf(0f)
    var inFront by mutableStateOf(false)

    /** Someone has taken the letters out of the landscape to change them. */
    var lifted by mutableStateOf(false)

    /** The land's outline, for whatever moves in front of the picture but belongs behind the mountains. */
    internal var ridge by mutableStateOf<Bitmap?>(null)

    /** False while a remembered picture stands in, which cannot let go of its letters. */
    var canLift by mutableStateOf(false)
        internal set
    /** For the glass on the page. */
    val backdrop = Backdrop()
    internal var hold: () -> Unit = {}
    internal var art by mutableStateOf<TitleArt?>(null)

    /** How strongly light letters shine into the air around them: most at night and in fog. */
    val lettersGlow: Float
        get() = lit?.takeUnless { it.darkLetters }?.scene?.let { scene ->
            val night = 1f - ((scene.sunElevationDeg + 12f) / 10f).coerceIn(0f, 1f)
            0.24f + 0.24f * scene.fog + 0.14f * night
        } ?: 0f

    /** The morning whose light the page is in: while one sky gives way to another, the old one first. */
    internal var lit by mutableStateOf<Morning?>(null)

    /** Counts the times a new sky began to show. */
    internal var dissolves by mutableIntStateOf(0)

    /** The page's colour, gliding from one morning to the next together with the sky. */
    var floor by mutableStateOf(NightColors.ground)
        internal set
    val ink: Color get() = if (lit?.darkLetters == true) SilhouetteInk else SnowInk

    /** The letters in the landscape as the light there colours them. */
    val lettersInk: Color get() = if (lit?.darkLetters == true) Color(0xFF191B20) else Color(0xFFF8F7F4)
}

val LocalSceneStage = staticCompositionLocalOf<SceneStageState> { error("No scene stage") }

fun stageHeight(screenHeight: Dp): Dp = (screenHeight * 0.66f).coerceIn(320.dp, 640.dp)

/** The page does not wait longer than this for a new sky to be ready, should the stage be asleep. */
private const val SKY_BUILDS_AT_MOST_MS = 900L

@Composable
fun SceneStage(state: SceneStageState, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val still = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    var available by remember { mutableStateOf(true) }
    var ready by remember { mutableStateOf(false) }
    val reveal by animateFloatAsState(if (ready) 1f else 0f, tween(700), label = "reveal")

    BoxWithConstraints(modifier.fillMaxSize().drawBehind { drawRect(state.floor) }) {
        val height = stageHeight(maxHeight)
        val widthPx = constraints.maxWidth
        val heightPx = with(LocalDensity.current) { height.roundToPx() }
        val time = state.time
        val art = remember(time, widthPx, heightPx) { time?.let { TitleArt.draw(context, it, widthPx, heightPx) } }
        SideEffect { state.art = art }
        val moment = state.moment
        val memory = remember(context) { StageMemory(context) }
        var lastSeen by remember { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(moment, ready, available) {
            if (moment == null) return@LaunchedEffect
            // Never by way of the hours in between: each has weather of its own, and all of them within
            // half a second are nothing but flicker.
            val next = moment.morning()
            val from = state.lit
            val shown = state.dissolves
            state.morning = next
            if (still || !available || !ready || from == null) {
                state.lit = next
                state.floor = next.floor
                return@LaunchedEffect
            }
            val before = state.floor
            if (before == next.floor) {
                state.lit = next
                return@LaunchedEffect
            }
            withTimeoutOrNull(SKY_BUILDS_AT_MOST_MS) { snapshotFlow { state.dissolves }.first { it != shown } }
            animate(0f, 1f, animationSpec = tween(SKY_DISSOLVE_MS, easing = FastOutSlowInEasing)) { t, _ ->
                state.floor = lerp(before, next.floor, t)
                if (t >= 0.5f) state.lit = next
            }
        }
        val morning = state.morning ?: return@BoxWithConstraints
        val subject = with(morning.scene) {
            "${time?.fullText} ${widthPx}x$heightPx ${(sunElevationDeg * 2).roundToInt()} ${(coverage * 10).roundToInt()} " +
                "${(rain * 5).roundToInt()} ${(snow * 5).roundToInt()} ${(fog * 5).roundToInt()} ${(thunder * 5).roundToInt()}"
        }
        // Without its letters the picture is of no use to the next start.
        SideEffect { memory.subject = if (state.lifted) "" else subject }
        LaunchedEffect(subject, ready) {
            if (!ready && available) lastSeen = withContext(Dispatchers.IO) { memory.apply { this.subject = subject }.recall() }?.asImageBitmap()
        }
        val density = LocalDensity.current
        // The picture leaves with the page until the shore is near the top; from there on it stays, and
        // the page moves over the water.
        val travel = maxHeight * 0.40f
        val travelPx = with(LocalDensity.current) { travel.toPx() }
        val stageSize = IntSize(widthPx, with(LocalDensity.current) { (maxHeight + travel).roundToPx() })
        SideEffect {
            state.backdrop.size = stageSize
            state.backdrop.shift = { state.scroll.coerceAtMost(travelPx) }
            state.backdrop.shade = { state.shade(density) }
        }
        LaunchedEffect(state) { snapshotFlow { state.scroll }.collect { state.hold() } }

        SideEffect { state.canLift = !available || reveal >= 1f }
        Box(
            Modifier
                .fillMaxWidth()
                .wrapContentHeight(Alignment.Top, unbounded = true)
                .height(maxHeight + travel)
                .graphicsLayer { translationY = -state.scroll.coerceAtMost(travelPx) },
        ) {
            val remembered = lastSeen
            if (reveal < 1f && remembered != null) {
                Image(remembered, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            } else if (reveal < 1f) {
                Canvas(Modifier.fillMaxWidth().height(height)) {
                    drawRect(Brush.verticalGradient(skyColors(morning.scene.sunElevationDeg, morning.scene.coverage)))
                    if (art != null && !state.lifted) drawImage(art.mask.asImageBitmap(), colorFilter = ColorFilter.tint(state.ink))
                    // Only sky while the real landscape is on its way; painted hills if it never comes.
                    if (!available) drawSimpleRidge(morning)
                    drawRect(Brush.verticalGradient((if (available) 0.45f else 0.7f) to Color.Transparent, 1f to morning.floor))
                }
            }
            if (available) {
                AndroidView(
                    factory = { SceneStageView(it, still, pictureHeight = heightPx, onReady = { ready = true }, onBackdrop = { picture -> state.backdrop.picture = picture.asImageBitmap() }, onUnavailable = { available = false; ready = false }, memory = memory, onRidge = { state.ridge = it }, onDissolve = { state.dissolves++ }) },
                    update = {
                        state.hold = it::hold
                        it.setPaused(!state.inFront)
                        val ground = morning.floor.let { floor -> floatArrayOf(floor.red, floor.green, floor.blue) }
                        it.show(morning.scene, ground, art?.mask, morning.darkLetters, away = state.lifted)
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = reveal },
                )
            }
        }
        Box(Modifier.fillMaxSize().drawBehind { drawRect(state.shade(density)) })
    }
}

/** As long as a finger is down, the page has the GPU to itself. */
fun Modifier.holdsStageWhileTouched(state: SceneStageState) = pointerInput(state) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial)
            state.hold()
        }
    }
}

/** For what stands at the very top: gone before it can slide under the clock and the battery. */
fun Modifier.leavesWithScroll(state: SceneStageState) = graphicsLayer {
    alpha = (1f - state.scroll / 56.dp.toPx()).coerceIn(0f, 1f)
}

/** 0 while the landscape is what one looks at, 1 once the page has moved over it. */
internal fun SceneStageState.veil(density: Density): Float {
    val t = with(density) { ((scroll - 140.dp.toPx()) / 230.dp.toPx()).coerceIn(0f, 1f) }
    return t * t * (3f - 2f * t)
}

/**
 * The landscape steps back behind the page: all of it, evenly, into the colour the page has anyway.
 * A veil over a part of it would have an edge, and that shows as a pale stripe on a foggy morning.
 */
internal fun SceneStageState.shade(density: Density): Color = floor.copy(alpha = 0.80f * veil(density))

/** Keeps the phone's own icons readable, over the sky and over the page once it has scrolled up. */
@Composable
fun StatusBarVeil(state: SceneStageState, strength: () -> Float = { 1f }) {
    val density = LocalDensity.current
    fun veil() = state.veil(density)
    // Scrolling must not recompose anything: the veil is read while drawing, and this only when it flips.
    val darkIcons by remember(state, density) { derivedStateOf { veil() <= 0.5f && state.ink == SilhouetteInk } }
    val view = LocalView.current
    val lightTheme = !LocalCadenceDarkTheme.current
    fun bars(status: Boolean, navigation: Boolean) {
        val window = (view.context as? Activity)?.window ?: return
        WindowCompat.getInsetsController(window, view).run {
            isAppearanceLightStatusBars = status
            isAppearanceLightNavigationBars = navigation
        }
    }
    LaunchedEffect(darkIcons, lightTheme, state.inFront) {
        // After the theme has had its say, and again on return from another screen.
        withFrameNanos { }
        bars(status = darkIcons, navigation = false)
    }
    DisposableEffect(lightTheme) { onDispose { bars(lightTheme, lightTheme) } }
    val ground = state.floor
    Box(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = veil() * strength() }
            .background(Brush.verticalGradient(0f to ground.copy(alpha = 0.92f), 0.45f to ground.copy(alpha = 0.72f), 1f to ground.copy(alpha = 0f)))
            .statusBarsPadding()
            .height(46.dp),
    )
}

/** The same place without OpenGL. */
@Composable
internal fun PaintedSky(morning: Morning, modifier: Modifier = Modifier, showSun: Boolean = false) {
    Canvas(modifier) {
        drawRect(Brush.verticalGradient(skyColors(morning.scene.sunElevationDeg, morning.scene.coverage), endY = size.height * 0.72f))
        val elevation = morning.scene.sunElevationDeg
        if (showSun && elevation > -9f) {
            val at = Offset(size.width * 0.46f, size.height * (0.70f - 0.022f * elevation))
            val light = ((elevation + 9f) / 9f).coerceIn(0f, 1f)
            drawCircle(
                Brush.radialGradient(listOf(Color(0xFFFFD48A).copy(alpha = 0.75f * light), Color.Transparent), at, size.width * 0.8f),
                size.width * 0.8f, at,
            )
            drawCircle(Color(0xFFFFE9BC), 30.dp.toPx(), at)
        }
        drawSimpleRidge(morning)
    }
}

/** The landscape at full size, following [morning] without ever going dark. */
@Composable
internal fun LiveSky(morning: Morning, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val still = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    var available by remember { mutableStateOf(true) }
    var ready by remember { mutableStateOf(false) }
    val reveal by animateFloatAsState(if (ready) 1f else 0f, tween(900), label = "reveal")
    Box(modifier) {
        PaintedSky(morning, Modifier.fillMaxSize(), showSun = true)
        if (available) {
            AndroidView(
                factory = { SceneStageView(it, still, pictureHeight = null, onReady = { ready = true }, onBackdrop = {}, onUnavailable = { available = false; ready = false }) },
                update = { it.setScene(morning.scene) },
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = reveal },
            )
        }
    }
}

/** Stand-in for the real mountains while they are being built, or where they cannot be. */
private fun DrawScope.drawSimpleRidge(morning: Morning) {
    val low = skyColors(morning.scene.sunElevationDeg, morning.scene.coverage)[1]
    fun shade(k: Float) = Color(low.red * k, low.green * k, low.blue * k * 1.05f)
    fun hills(k: Float, vararg points: Pair<Float, Float>) {
        val path = Path().apply {
            moveTo(0f, size.height)
            for ((x, y) in points) lineTo(size.width * x, size.height * y)
            lineTo(size.width, size.height)
            close()
        }
        drawPath(path, shade(k))
    }
    hills(0.62f, 0f to 0.60f, 0.09f to 0.585f, 0.16f to 0.64f, 0.28f to 0.63f, 0.45f to 0.685f, 0.6f to 0.70f, 0.72f to 0.68f, 0.84f to 0.655f, 1f to 0.61f)
    drawRect(shade(0.38f), Offset(0f, size.height * 0.705f), Size(size.width, size.height * 0.3f))
}
