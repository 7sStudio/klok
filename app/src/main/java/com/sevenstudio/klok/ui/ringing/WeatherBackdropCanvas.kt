package com.sevenstudio.klok.ui.ringing

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherSnapshot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

fun WeatherCondition.shortLabel(isDay: Boolean): String = when (this) {
    WeatherCondition.CLEAR -> if (isDay) "Clear" else "Clear night"
    WeatherCondition.CLOUDY -> "Cloudy"
    WeatherCondition.FOG -> "Fog"
    WeatherCondition.RAIN -> "Rain"
    WeatherCondition.SNOW -> "Snow"
    WeatherCondition.STORM -> "Storm"
}

fun WeatherSnapshot.formatCompactLabel(): String {
    val temp = temperatureCelsius.roundToInt()
    return "$temp\u00B0 \u00B7 ${condition.shortLabel(isDay)}"
}

private data class WeatherParticle(
    val xFraction: Float,
    val yFraction: Float,
    val speed: Float,
    val sizeFactor: Float,
    val phase: Float,
)

/**
 * Lightweight pure-OLED (#000000) weather Canvas backdrop for the ringing screen.
 * All particle arrays are pre-allocated and low-alpha (0.08..0.18) so clock legibility stays maximal.
 * Respects system reduced-motion (`ANIMATOR_DURATION_SCALE == 0f`) with a calm static frame.
 */
@Composable
fun WeatherBackdropCanvas(
    snapshot: WeatherSnapshot,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }

    val particles = remember(snapshot.condition) {
        val count = when (snapshot.condition) {
            WeatherCondition.RAIN, WeatherCondition.STORM -> 42
            WeatherCondition.SNOW -> 36
            WeatherCondition.CLEAR -> 28
            WeatherCondition.CLOUDY -> 5
            WeatherCondition.FOG -> 4
        }
        List(count) { i ->
            val seed = (i * 37 + 13) % 97
            val seed2 = (i * 53 + 29) % 89
            val seed3 = (i * 71 + 7) % 83
            WeatherParticle(
                xFraction = seed / 97f,
                yFraction = seed2 / 89f,
                speed = 0.28f + (seed3 / 83f) * 0.65f,
                sizeFactor = 0.6f + ((i * 19) % 10) / 10f,
                phase = (seed3 / 83f) * (2f * PI.toFloat()),
            )
        }
    }

    val elapsedSecondsState = if (reducedMotion) {
        null
    } else {
        val infiniteTransition = rememberInfiniteTransition(label = "weatherBackdrop")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 60f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 60_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "weatherSeconds",
        )
    }

    Canvas(
        modifier = modifier.background(Color.Black),
    ) {
        val w = size.width
        val h = size.height
        val t = elapsedSecondsState?.value ?: 0f

        when (snapshot.condition) {
            WeatherCondition.CLEAR -> {
                if (snapshot.isDay) {
                    val breathe = 0.5f + 0.5f * sin(t * 0.7f)
                    val center = Offset(w * 0.5f, h * 0.16f)
                    val radius = min(w, h) * (0.58f + 0.08f * breathe)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFF6D5A8).copy(alpha = 0.14f + 0.04f * breathe),
                                Color(0xFFD0BCFF).copy(alpha = 0.06f),
                                Color.Transparent,
                            ),
                            center = center,
                            radius = radius,
                        ),
                        radius = radius,
                        center = center,
                    )
                } else {
                    val moonCenter = Offset(w * 0.74f, h * 0.14f)
                    val moonRadius = min(w, h) * 0.40f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFD0BCFF).copy(alpha = 0.13f),
                                Color(0xFF4F378B).copy(alpha = 0.05f),
                                Color.Transparent,
                            ),
                            center = moonCenter,
                            radius = moonRadius,
                        ),
                        radius = moonRadius,
                        center = moonCenter,
                    )
                    particles.forEach { star ->
                        val twinkle = 0.45f + 0.55f * sin(t * (1.1f + star.speed) + star.phase)
                        drawCircle(
                            color = Color(0xFFEADDFF).copy(alpha = 0.08f + 0.10f * twinkle),
                            radius = 1.5f + star.sizeFactor * 1.4f,
                            center = Offset(star.xFraction * w, star.yFraction * h * 0.52f),
                        )
                    }
                }
            }

            WeatherCondition.CLOUDY -> {
                particles.forEach { cloud ->
                    val cx = ((cloud.xFraction + t * 0.015f * cloud.speed) % 1.3f - 0.15f) * w
                    val cy = (0.10f + cloud.yFraction * 0.36f) * h
                    val rx = w * (0.34f + 0.14f * cloud.sizeFactor)
                    val ry = h * 0.10f
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFCCC2DC).copy(alpha = 0.11f),
                                Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                            radius = rx,
                        ),
                        topLeft = Offset(cx - rx, cy - ry),
                        size = Size(rx * 2f, ry * 2f),
                    )
                }
            }

            WeatherCondition.FOG -> {
                particles.forEach { band ->
                    val drift = sin(t * 0.35f * band.speed + band.phase) * w * 0.08f
                    val y = (0.12f + band.yFraction * 0.42f) * h
                    val bandHeight = h * 0.12f
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFFD8D0E4).copy(alpha = 0.10f),
                                Color.Transparent,
                            ),
                            startY = y - bandHeight / 2f,
                            endY = y + bandHeight / 2f,
                        ),
                        topLeft = Offset(drift - w * 0.1f, y - bandHeight / 2f),
                        size = Size(w * 1.2f, bandHeight),
                    )
                }
            }

            WeatherCondition.RAIN, WeatherCondition.STORM -> {
                val isStorm = snapshot.condition == WeatherCondition.STORM
                if (isStorm) {
                    val cycle = t % 6.8f
                    val flashAlpha = when {
                        cycle in 0.0f..0.12f -> 0.15f * (1f - cycle / 0.12f)
                        cycle in 0.18f..0.34f -> 0.10f * (1f - (cycle - 0.18f) / 0.16f)
                        else -> 0f
                    }
                    if (flashAlpha > 0.005f) {
                        drawRect(color = Color(0xFFEADDFF).copy(alpha = flashAlpha))
                    }
                }
                val topTint = if (isStorm) Color(0xFF633B48) else Color(0xFF4F378B)
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            topTint.copy(alpha = 0.14f),
                            Color.Transparent,
                        ),
                        startY = 0f,
                        endY = h * 0.48f,
                    ),
                )
                particles.forEach { drop ->
                    val progress = (drop.yFraction + t * (0.45f + drop.speed * 0.55f)) % 1.15f - 0.08f
                    val startX = drop.xFraction * w + progress * w * 0.10f
                    val startY = progress * h * 0.68f
                    val len = 18f + drop.sizeFactor * 20f
                    drawLine(
                        color = Color(0xFFD0BCFF).copy(alpha = 0.10f + 0.06f * drop.sizeFactor),
                        start = Offset(startX, startY),
                        end = Offset(startX + len * 0.16f, startY + len),
                        strokeWidth = 2f,
                        cap = StrokeCap.Round,
                    )
                }
            }

            WeatherCondition.SNOW -> {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFE8DEF8).copy(alpha = 0.10f),
                            Color.Transparent,
                        ),
                        startY = 0f,
                        endY = h * 0.45f,
                    ),
                )
                particles.forEach { flake ->
                    val progress = (flake.yFraction + t * (0.06f + flake.speed * 0.08f)) % 1.08f - 0.04f
                    val sway = cos(t * (0.8f + flake.speed) + flake.phase) * 18f
                    val x = flake.xFraction * w + sway
                    val y = progress * h * 0.65f
                    drawCircle(
                        color = Color(0xFFFEF7FF).copy(alpha = 0.10f + 0.07f * flake.sizeFactor),
                        radius = 2.2f + flake.sizeFactor * 2.4f,
                        center = Offset(x, y),
                    )
                }
            }
        }
    }
}
