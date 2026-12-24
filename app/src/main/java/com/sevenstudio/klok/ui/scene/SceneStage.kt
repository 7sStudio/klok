package com.sevenstudio.klok.ui.scene

import android.app.Activity
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import kotlin.math.roundToInt
import kotlinx.coroutines.withContext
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
import com.sevenstudio.klok.ui.ringing.weather.LettersIn
import com.sevenstudio.klok.ui.ringing.weather.SKY_DISSOLVE_MS
import com.sevenstudio.klok.ui.ringing.weather.StageView
import com.sevenstudio.klok.ui.ringing.weather.smooth
import com.sevenstudio.klok.ui.theme.LocalCadenceDarkTheme
import com.sevenstudio.klok.ui.theme.NightColors

data class SkyMoment(val epochMillis: Long, val place: Place, val forecast: WeatherSnapshot?) {
    fun morning(at: Long = epochMillis) = Morning.at(at, place, forecast)
}

/** Letters over a pale sky, as dark as the mountains. */
val SilhouetteInk = Color(0xFF13233A)
val SnowInk = Color(0xFFFFF9EC)

/** What stands in the valley while no alarm is going to ring. */
const val NO_ALARM_WORD = "Off"

/**
 * The window at the top of the app. It outlives the screens so that the landscape never has to be
 * built twice; whichever screen is in front says which morning it shows.
 *
 * Everything here changes the moment it is asked for. The page never waits for the landscape: both set
 * out at the same time and take equally long.
 */
@Stable
class SceneStageState {
    /** The moment to show; the sky before dissolves into it. */
    var moment by mutableStateOf<SkyMoment?>(null)

    /** The time standing in the landscape. Without one it says [NO_ALARM_WORD]. */
    var time by mutableStateOf<FormattedTimeParts?>(null)

    /** The morning the page is dressed for. */
    internal var lit by mutableStateOf<Morning?>(null)

    /** Pixels the page has scrolled over the window. */
    var scroll by mutableFloatStateOf(0f)
    var inFront by mutableStateOf(false)

    /** Someone has taken the letters out of the landscape to change them. */
    var lifted by mutableStateOf(false)

    /** Whoever puts them back shines like them, and will let go of that light while theirs comes up. */
    internal var landsGently = false

    /** Where the landscape on screen has its letters. It follows [lifted] a few frames later. */
    internal var letters by mutableStateOf(LettersIn.NOWHERE)
    val standing: Boolean get() = letters == LettersIn.PLACE

    /** The land's outline, for whatever moves in front of the picture but belongs behind the mountains. */
    internal var ridge by mutableStateOf<Bitmap?>(null)

    /** False while a remembered picture stands in, which cannot let go of its letters. */
    var canLift by mutableStateOf(false)
        internal set

    /** For the glass on the page. */
    val backdrop = Backdrop()
    internal var onWake: () -> Unit = {}
    internal var onScroll: (hiddenPixels: Float) -> Unit = {}
    internal var art by mutableStateOf<TitleArt?>(null)

    /** Someone touches the page. */
    fun wake() = onWake()

    /** 0 by day, 1 in the dark. */
    private val darkness: Float get() = lit?.scene?.let { 1f - smooth(-12f, -2f, it.sunElevationDeg) } ?: 0f

    /** How strongly light letters shine into the air around them, 1 on a clear night: as bloom does in the landscape. */
    val lettersGlow: Float
        get() = lit?.takeUnless { it.darkLetters }?.let { (0.10f + 0.10f * it.scene.fog + 0.06f * darkness) / 0.16f } ?: 0f

    /** 0 while the page still wears the light of the last sky, 1 once it wears that of [lit]. */
    internal var dressed by mutableFloatStateOf(1f)
    private var floorBefore by mutableStateOf(NightColors.ground)
    private var inkBefore by mutableStateOf(SnowInk)
    private var lettersBefore by mutableStateOf(PaperLetters)

    internal fun dressFor(morning: Morning) {
        if (morning == lit) return
        floorBefore = floor
        inkBefore = ink
        lettersBefore = lettersInk
        dressed = 0f
        lit = morning
    }

    /** The page's colour. Like [ink] and [lettersInk] it glides from sky to sky, so read it while drawing. */
    val floor: Color get() = lerp(floorBefore, lit?.floor ?: NightColors.ground, dressed)

    /** Light letters on a dark sky and dark ones on a pale sky. They change over quickly, not to be grey for long. */
    val ink: Color get() = lerp(inkBefore, if (hasDarkInk) SilhouetteInk else SnowInk, ((dressed - 0.20f) / 0.40f).coerceIn(0f, 1f))
    val hasDarkInk: Boolean get() = lit?.darkLetters == true

    /** The letters in the landscape as the light there colours them. */
    val lettersInk: Color get() = lerp(lettersBefore, if (hasDarkInk) InkLetters else lerp(PaperLetters, NightLetters, darkness), dressed)
}

private val PaperLetters = Color(0xFFF4F3F1)
private val NightLetters = Color(0xFFEBEAE8)
private val InkLetters = Color(0xFF191B20)

val LocalSceneStage = staticCompositionLocalOf<SceneStageState> { error("No scene stage") }

fun stageHeight(screenHeight: Dp): Dp = (screenHeight * 0.66f).coerceIn(320.dp, 640.dp)

@Composable
fun SceneStage(state: SceneStageState, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val still = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    var available by remember { mutableStateOf(true) }
    var ready by remember { mutableStateOf(false) }
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(ready) { if (ready) reveal.animateTo(1f, tween(320)) else reveal.snapTo(0f) }

    BoxWithConstraints(modifier.fillMaxSize().drawBehind { drawRect(state.floor) }) {
        val density = LocalDensity.current
        val height = stageHeight(maxHeight)
        val widthPx = constraints.maxWidth
        val heightPx = with(density) { height.roundToPx() }
        val moment = state.moment
        val time = state.time
        val art = remember(moment == null, time, widthPx, heightPx) {
            when {
                moment == null -> null
                time != null -> TitleArt.of(context, time, widthPx, heightPx)
                else -> TitleArt.of(context, NO_ALARM_WORD, widthPx, heightPx)
            }
        }
        SideEffect { state.art = art }
        val memory = remember(context) { StageMemory(context) }
        LaunchedEffect(moment) {
            val next = moment?.morning() ?: return@LaunchedEffect
            val isFirst = state.lit == null
            state.dressFor(next)
            if (isFirst || still || !ready) state.dressed = 1f
            if (state.dressed < 1f) animate(state.dressed, 1f, animationSpec = tween(SKY_DISSOLVE_MS, easing = SkyEasing)) { t, _ -> state.dressed = t }
        }
        val morning = state.lit ?: return@BoxWithConstraints
        val subject = with(morning.scene) {
            "${art?.text} ${widthPx}x$heightPx ${(sunElevationDeg * 2).roundToInt()} ${(coverage * 10).roundToInt()} " +
                "${(rain * 5).roundToInt()} ${(snow * 5).roundToInt()} ${(fog * 5).roundToInt()} ${(thunder * 5).roundToInt()}"
        }
        // Without its letters the picture is of no use to the next start.
        SideEffect { memory.subject = if (state.lifted) "" else subject }
        var lastSeen by remember { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(subject, ready) {
            if (!ready && available) lastSeen = withContext(Dispatchers.IO) { memory.apply { this.subject = subject }.recall() }?.asImageBitmap()
        }
        // The picture leaves with the page until the shore is near the top; from there on it stays, and
        // the page moves over the water.
        val travel = maxHeight * 0.40f
        val travelPx = with(density) { travel.toPx() }
        SideEffect {
            state.backdrop.size = IntSize(widthPx, with(density) { (maxHeight + travel).roundToPx() })
            state.backdrop.shift = { state.scroll.coerceAtMost(travelPx) }
            state.backdrop.shade = { state.shade(density) }
            state.backdrop.floor = { state.floor }
        }
        SideEffect {
            state.canLift = !available || ready
            if (!available) state.letters = if (state.lifted) LettersIn.NOWHERE else LettersIn.PLACE
        }
        val isCovered by remember { derivedStateOf { reveal.value < 1f } }
        Box(
            Modifier
                .fillMaxWidth()
                .wrapContentHeight(Alignment.Top, unbounded = true)
                .height(maxHeight + travel)
                .graphicsLayer { translationY = -state.scroll.coerceAtMost(travelPx) },
        ) {
            if (available) {
                AndroidView(
                    factory = {
                        StageView(it, still, pictureHeight = heightPx, memory = memory, callbacks = object : StageView.Callbacks {
                            override fun onReady() { ready = true }
                            override fun onBackdrop(picture: Bitmap) { state.backdrop.picture = picture.asImageBitmap() }
                            override fun onRidge(mask: Bitmap) { state.ridge = mask }
                            override fun onLetters(now: LettersIn) { state.letters = now }
                        }) { available = false; ready = false }
                    },
                    update = {
                        state.onWake = it::wake
                        state.onScroll = it::setHidden
                        it.setPaused(!state.inFront)
                        val ground = morning.floor.let { floor -> floatArrayOf(floor.red, floor.green, floor.blue) }
                        it.setTitle(art?.text, morning.darkLetters, art?.let { letters -> { letters.mask } })
                        it.setLettersAway(state.lifted, state.landsGently)
                        it.setScene(morning.scene, ground)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                // What is out of sight need not be drawn. A flick of the page gets a frame or two ahead of the landscape;
                // that much lies behind the buttons at the bottom, and in the lake's own colour.
                LaunchedEffect(state, travelPx) {
                    snapshotFlow { state.scroll.coerceAtMost(travelPx) }.collect { state.onScroll(travelPx - it) }
                }
            }
            if (isCovered) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - reveal.value }) {
                    val remembered = lastSeen
                    if (remembered != null) {
                        Image(remembered, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    } else {
                        Canvas(Modifier.fillMaxSize()) {
                            drawRect(state.floor)
                            val picture = Size(size.width, height.toPx())
                            drawRect(Brush.verticalGradient(skyColors(morning.scene.sunElevationDeg, morning.scene.coverage), endY = picture.height), size = picture)
                            if (art != null && !state.lifted) drawImage(art.mask.asImageBitmap(), colorFilter = ColorFilter.tint(state.ink))
                            // Only sky while the real landscape is on its way; painted hills if it never comes.
                            if (!available) drawSimpleRidge(morning, picture)
                            drawRect(Brush.verticalGradient((if (available) 0.45f else 0.7f) to Color.Transparent, 1f to state.floor, endY = picture.height), size = picture)
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxSize().drawBehind { drawRect(state.shade(density)) })
    }
}

/** The curve along which one sky gives way to another, the same as in the renderer. */
private val SkyEasing = Easing { it * it * (3f - 2f * it) }

/** The landscape comes to rest after a while without anyone near; a touch gets it going again. */
fun Modifier.wakesStage(state: SceneStageState) = pointerInput(state) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial)
            state.wake()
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
    val darkIcons by remember(state, density) { derivedStateOf { veil() <= 0.5f && state.hasDarkInk } }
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
    Box(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = veil() * strength() }
            .drawBehind {
                val ground = state.floor
                drawRect(Brush.verticalGradient(0f to ground.copy(alpha = 0.92f), 0.45f to ground.copy(alpha = 0.72f), 1f to ground.copy(alpha = 0f)))
            }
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
    val cover by animateFloatAsState(if (ready) 0f else 1f, tween(900), label = "cover")
    Box(modifier) {
        if (available) {
            AndroidView(
                factory = {
                    StageView(it, still, pictureHeight = null, callbacks = object : StageView.Callbacks {
                        override fun onReady() { ready = true }
                    }) { available = false; ready = false }
                },
                update = { it.setScene(morning.scene) },
                modifier = Modifier.fillMaxSize(),
            )
        }
        val isCovered by remember { derivedStateOf { cover > 0f } }
        if (isCovered) PaintedSky(morning, Modifier.fillMaxSize().graphicsLayer { alpha = cover }, showSun = true)
    }
}

/** Stand-in for the real mountains while they are being built, or where they cannot be. */
private fun DrawScope.drawSimpleRidge(morning: Morning, size: Size = this.size) {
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
