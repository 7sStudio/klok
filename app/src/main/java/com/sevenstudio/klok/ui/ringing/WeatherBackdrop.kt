package com.sevenstudio.klok.ui.ringing

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.sevenstudio.klok.model.WeatherSnapshot
import com.sevenstudio.klok.ui.ringing.weather.StageView
import com.sevenstudio.klok.ui.ringing.weather.WeatherScene
import kotlin.math.roundToInt

fun WeatherSnapshot.formatCompactLabel(): String =
    "${condition.label(isDay)}, ${temperatureCelsius.roundToInt()}\u00B0"

/** Live weather at the alarm's location, lit by the sun or moon as they stand right now. */
@Composable
fun WeatherBackdrop(
    snapshot: WeatherSnapshot,
    modifier: Modifier = Modifier,
) {
    val scene = remember(snapshot) { WeatherScene.from(snapshot, System.currentTimeMillis()) }
    WeatherBackdrop(scene = scene, modifier = modifier)
}

/**
 * Full-bleed weather scene. Falls back to a plain sky gradient if OpenGL ES 3 is unavailable, and
 * renders one still image when the user has turned animations off.
 */
@Composable
fun WeatherBackdrop(
    scene: WeatherScene,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    var glAvailable by remember { mutableStateOf(true) }

    Box(modifier = modifier.background(if (glAvailable) SolidBlack else scene.fallbackSky())) {
        if (glAvailable) {
            AndroidView(
                factory = { StageView(it, reducedMotion, pictureHeight = null, callbacks = null) { glAvailable = false } },
                update = { it.setScene(scene) },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private val SolidBlack = Brush.verticalGradient(listOf(Color.Black, Color.Black))

private fun WeatherScene.fallbackSky(): Brush = Brush.verticalGradient(
    when {
        sunElevationDeg < -6f -> listOf(Color(0xFF03060F), Color(0xFF0B1730), Color(0xFF1A2947))
        coverage > 0.75f -> listOf(Color(0xFF39434F), Color(0xFF5C6875), Color(0xFF7D8893))
        else -> listOf(Color(0xFF16407F), Color(0xFF3F78B8), Color(0xFF86AFD4))
    },
)
