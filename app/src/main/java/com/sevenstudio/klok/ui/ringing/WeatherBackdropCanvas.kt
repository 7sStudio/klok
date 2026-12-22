package com.sevenstudio.klok.ui.ringing

import android.graphics.RuntimeShader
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherSnapshot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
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

private enum class WeatherSceneKey(
    val shaderSource: String,
    val hasDayUniform: Boolean,
) {
    CLEAR_DAY(CLEAR_DAY_AGSL, hasDayUniform = false),
    CLEAR_NIGHT(CLEAR_NIGHT_AGSL, hasDayUniform = false),
    CLOUDY(CLOUDY_AGSL, hasDayUniform = true),
    RAIN(RAIN_AGSL, hasDayUniform = true),
    STORM(STORM_AGSL, hasDayUniform = true),
    SNOW(SNOW_AGSL, hasDayUniform = true),
    FOG(FOG_AGSL, hasDayUniform = true),
}

private data class ForegroundParticle(
    val xFraction: Float,
    val yFraction: Float,
    val speed: Float,
    val sizeFactor: Float,
    val phase: Float,
    val depth: Float,
)

private data class CompiledWeatherShader(
    val shader: RuntimeShader,
    val brush: ShaderBrush,
)

private const val REDUCED_MOTION_HERO_TIME = 7.25f
private const val SHADER_CYCLE_SECONDS = 600f
private const val SHADER_CYCLE_MILLIS = 600_000

/**
 * Flagship hyper-realistic GPU AGSL RuntimeShader + layered Canvas weather backdrop for the
 * ringing screen.
 *
 * Renders 7 full-bleed atmospheric scenes (Clear Day with Rayleigh/Mie scattering & organic
 * crepuscular shafts, Clear Night with 3D waxing-gibbous moon & pinpoint starfield, Cloudy with
 * 3-step Beer-Lambert volumetric cumulus & silver linings, Rain with refractive convex glass
 * droplets & wet trails, Storm with supercell cumulonimbus & multi-branch forked lightning,
 * Snow with 6-layer curl-wind bokeh, and luminous layered rolling Fog):
 * - Zero-recomposition draw-phase animation driven strictly via [rememberInfiniteTransition].
 * - Automatic vivid Compose Canvas fallback for non-GPU / Robolectric test environments.
 * - Reduced-motion support (`ANIMATOR_DURATION_SCALE == 0f` renders a rich static hero frame).
 * - Precision-calibrated readability scrim preserving vibrant sky luminance while keeping white
 *   clock numerals and Snooze/Dismiss controls crisp and legible over every condition.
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

    val sceneKey = remember(snapshot.condition, snapshot.isDay) {
        when (snapshot.condition) {
            WeatherCondition.CLEAR -> if (snapshot.isDay) WeatherSceneKey.CLEAR_DAY else WeatherSceneKey.CLEAR_NIGHT
            WeatherCondition.CLOUDY -> WeatherSceneKey.CLOUDY
            WeatherCondition.RAIN -> WeatherSceneKey.RAIN
            WeatherCondition.STORM -> WeatherSceneKey.STORM
            WeatherCondition.SNOW -> WeatherSceneKey.SNOW
            WeatherCondition.FOG -> WeatherSceneKey.FOG
        }
    }

    val compiledShader = remember(sceneKey) {
        runCatching {
            val runtimeShader = RuntimeShader(sceneKey.shaderSource)
            CompiledWeatherShader(
                shader = runtimeShader,
                brush = ShaderBrush(runtimeShader),
            )
        }.getOrNull()
    }

    val foregroundParticles = remember(snapshot.condition, snapshot.isDay) {
        val count = when (snapshot.condition) {
            WeatherCondition.RAIN -> 54
            WeatherCondition.STORM -> 72
            WeatherCondition.SNOW -> 38
            WeatherCondition.CLEAR -> if (snapshot.isDay) 16 else 24
            WeatherCondition.CLOUDY -> 10
            WeatherCondition.FOG -> 8
        }
        List(count) { i ->
            val s1 = ((i * 37 + 17) % 101) / 101f
            val s2 = ((i * 53 + 29) % 97) / 97f
            val s3 = ((i * 71 + 11) % 89) / 89f
            val s4 = ((i * 83 + 5) % 79) / 79f
            ForegroundParticle(
                xFraction = s1,
                yFraction = s2,
                speed = 0.35f + s3 * 0.85f,
                sizeFactor = 0.55f + s4 * 1.15f,
                phase = s3 * (2f * PI.toFloat()),
                depth = 0.25f + ((i * 29 + 7) % 100) / 133f,
            )
        }
    }

    val elapsedSecondsState = if (reducedMotion) {
        null
    } else {
        val infiniteTransition = rememberInfiniteTransition(label = "weatherBackdropShader")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = SHADER_CYCLE_SECONDS,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = SHADER_CYCLE_MILLIS, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "weatherShaderSeconds",
        )
    }

    Canvas(
        modifier = modifier.background(Color(0xFF060A14)),
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Read animation state exclusively inside draw phase so recompositions stay at zero.
        val t = elapsedSecondsState?.value ?: REDUCED_MOTION_HERO_TIME
        val isDayFloat = if (snapshot.isDay) 1f else 0f

        val drewShader = if (compiledShader != null) {
            runCatching {
                compiledShader.shader.setFloatUniform("resolution", max(w, 1f), max(h, 1f))
                compiledShader.shader.setFloatUniform("time", t)
                if (sceneKey.hasDayUniform) {
                    compiledShader.shader.setFloatUniform("isDay", isDayFloat)
                }
                drawRect(brush = compiledShader.brush)
            }.isSuccess
        } else {
            false
        }

        if (!drewShader) {
            drawVividCanvasFallback(
                condition = snapshot.condition,
                isDay = snapshot.isDay,
                time = t,
                particles = foregroundParticles,
            )
        }

        // Crisp foreground parallax accents layered over the GPU shader
        drawForegroundAtmosphereAccents(
            condition = snapshot.condition,
            isDay = snapshot.isDay,
            time = t,
            particles = foregroundParticles,
        )

        // Precision readability scrim keeping white clock digits and bottom controls crisp
        drawReadabilityScrim(
            condition = snapshot.condition,
            isDay = snapshot.isDay,
        )
    }
}

private fun DrawScope.drawForegroundAtmosphereAccents(
    condition: WeatherCondition,
    isDay: Boolean,
    time: Float,
    particles: List<ForegroundParticle>,
) {
    val w = size.width
    val h = size.height

    when (condition) {
        WeatherCondition.CLEAR -> {
            if (isDay) {
                // Delicate sunlit dust shimmer motes drifting lazily in warm upper air
                particles.forEach { mote ->
                    val driftX = (mote.xFraction + sin(time * 0.22f + mote.phase) * 0.025f) * w
                    val driftY = ((mote.yFraction + time * 0.005f * mote.speed) % 0.68f) * h
                    val shimmer = 0.35f + 0.65f * sin(time * (0.95f + mote.speed) + mote.phase)
                    drawCircle(
                        color = Color(0xFFFFF5DC).copy(alpha = 0.045f + 0.065f * shimmer),
                        radius = 1.4f + mote.sizeFactor * 1.6f,
                        center = Offset(driftX, driftY),
                    )
                }
            } else {
                // Razor-sharp pinpoint foreground hero stars with soft atmospheric scintillation
                particles.take(14).forEach { star ->
                    val twinkle = 0.42f + 0.58f * sin(time * (1.5f + star.speed * 1.3f) + star.phase)
                    val cx = star.xFraction * w
                    val cy = star.yFraction * h * 0.54f
                    val radius = 0.95f + star.sizeFactor * 0.85f
                    drawCircle(
                        color = Color(0xFFF2F7FF).copy(alpha = 0.14f + 0.24f * twinkle),
                        radius = radius,
                        center = Offset(cx, cy),
                    )
                }
            }
        }

        WeatherCondition.RAIN, WeatherCondition.STORM -> {
            val isStorm = condition == WeatherCondition.STORM
            val lightningBoost = if (isStorm) computeStormFlashIntensity(time) else 0f
            val slantRatio = if (isStorm) 0.22f else 0.11f
            val tipColor = if (isDay && !isStorm) Color(0xFFE6F2FF) else Color(0xFFD2E6FF)

            // Tapered gradient rain streaks: transparent trailing tail -> luminous leading drop tip
            particles.forEach { drop ->
                val speed = (if (isStorm) 1.38f else 0.90f) * (0.62f + drop.depth * 0.92f) * drop.speed
                val progress = (drop.yFraction + time * speed) % 1.24f - 0.12f
                val startX = ((drop.xFraction + progress * slantRatio) % 1.18f - 0.09f) * w
                val startY = progress * h
                val streakLen = (26f + drop.sizeFactor * 40f) * (0.52f + drop.depth * 0.78f)
                val endX = startX + streakLen * slantRatio
                val endY = startY + streakLen
                val tipAlpha = ((0.09f + drop.depth * 0.17f) + lightningBoost * 0.24f).coerceIn(0f, 0.54f)
                val stroke = 0.9f + drop.depth * 1.25f

                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            tipColor.copy(alpha = tipAlpha * 0.45f),
                            tipColor.copy(alpha = tipAlpha),
                        ),
                        start = Offset(startX, startY),
                        end = Offset(endX, endY),
                    ),
                    start = Offset(startX, startY),
                    end = Offset(endX, endY),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }

        WeatherCondition.SNOW -> {
            // Soft close-range photographic snow bokeh drifting on curl-like dual-sine gusts
            particles.forEach { flake ->
                val fallSpeed = (0.042f + flake.speed * 0.058f) * (0.48f + flake.depth * 0.78f)
                val progress = (flake.yFraction + time * fallSpeed) % 1.14f - 0.07f
                val gustPrimary = sin(time * (0.55f + flake.speed * 0.55f) + flake.phase) * (18f + flake.depth * 28f)
                val gustSecondary = cos(time * 0.38f + progress * 4.2f + flake.phase) * (8f + flake.depth * 12f)
                val x = ((flake.xFraction * w + gustPrimary + gustSecondary + w * 2f) % w)
                val y = progress * h
                val radius = (2.2f + flake.sizeFactor * 5.0f) * (0.45f + flake.depth * 0.85f)
                val coreAlpha = (0.12f + flake.depth * 0.22f).coerceIn(0f, 0.38f)

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = coreAlpha),
                            Color(0xFFEAF4FF).copy(alpha = coreAlpha * 0.42f),
                            Color.Transparent,
                        ),
                        center = Offset(x, y),
                        radius = radius * 1.75f,
                    ),
                    radius = radius * 1.75f,
                    center = Offset(x, y),
                )
            }
        }

        WeatherCondition.CLOUDY, WeatherCondition.FOG -> {
            // GPU volumetric cumulus and rolling mist shaders carry the full atmospheric scene cleanly.
        }
    }
}

private fun DrawScope.drawReadabilityScrim(
    condition: WeatherCondition,
    isDay: Boolean,
) {
    val w = size.width
    val h = size.height
    val isBrightSky = isDay && (
        condition == WeatherCondition.CLEAR ||
            condition == WeatherCondition.CLOUDY ||
            condition == WeatherCondition.SNOW ||
            condition == WeatherCondition.FOG
        )

    // Deep slate-navy atmospheric tint (avoids turning bright azure skies & white clouds muddy grey)
    val scrimTint = if (isBrightSky) Color(0xFF071324) else Color(0xFF040812)

    val topAlpha = if (isBrightSky) 0.14f else 0.08f
    val upperMidAlpha = if (isBrightSky) 0.16f else 0.10f
    val waistAlpha = if (isBrightSky) 0.14f else 0.16f
    val bottomAlpha = if (isBrightSky) 0.44f else 0.38f

    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0.00f to scrimTint.copy(alpha = topAlpha),
                0.22f to scrimTint.copy(alpha = upperMidAlpha),
                0.48f to scrimTint.copy(alpha = waistAlpha),
                0.76f to scrimTint.copy(alpha = (waistAlpha + bottomAlpha) * 0.56f),
                1.00f to scrimTint.copy(alpha = bottomAlpha),
            ),
            startY = 0f,
            endY = h,
        ),
        size = Size(w, h),
    )

    // Targeted soft contrast cushion directly behind the giant clock & compact weather label
    // so white numerals stay ultra-legible even over bright sunlit cumulus peaks or clear-day sky.
    if (isBrightSky) {
        val clockCenter = Offset(w * 0.50f, h * 0.27f)
        val clockRadius = max(w * 0.62f, h * 0.26f)
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to scrimTint.copy(alpha = 0.22f),
                    0.55f to scrimTint.copy(alpha = 0.11f),
                    1.00f to Color.Transparent,
                ),
                center = clockCenter,
                radius = clockRadius,
            ),
            radius = clockRadius,
            center = clockCenter,
        )
    }
}

private fun computeStormFlashIntensity(time: Float): Float {
    val cycle = time % 7.2f
    return when {
        cycle in 0.0f..0.14f -> (1f - cycle / 0.14f) * 0.95f
        cycle in 0.20f..0.36f -> (1f - (cycle - 0.20f) / 0.16f) * 0.68f
        cycle in 3.80f..4.02f -> (1f - (cycle - 3.80f) / 0.22f) * 0.28f
        else -> 0f
    }
}

/**
 * Rich non-GPU Canvas fallback used automatically in Robolectric or environments without Skia AGSL.
 */
private fun DrawScope.drawVividCanvasFallback(
    condition: WeatherCondition,
    isDay: Boolean,
    time: Float,
    particles: List<ForegroundParticle>,
) {
    val w = size.width
    val h = size.height
    val minDim = min(w, h)

    when (condition) {
        WeatherCondition.CLEAR -> {
            if (isDay) {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF0E3FA0),
                            Color(0xFF2376D4),
                            Color(0xFF66AFE9),
                            Color(0xFFA7D4F4),
                        ),
                    ),
                )
                val sunCenter = Offset(w * 0.82f, h * 0.09f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFFDF0),
                            Color(0xFFFFE5A6).copy(alpha = 0.85f),
                            Color(0xFFFFCC70).copy(alpha = 0.34f),
                            Color.Transparent,
                        ),
                        center = sunCenter,
                        radius = minDim * 0.72f,
                    ),
                    radius = minDim * 0.72f,
                    center = sunCenter,
                )
                // Soft organic atmospheric diagonal glow beams
                for (i in 0 until 6) {
                    val angle = (2.05f + i * 0.18f) + sin(time * 0.18f + i) * 0.04f
                    val len = minDim * (0.85f + 0.14f * sin(time * 0.5f + i))
                    drawLine(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFFFFF4D1).copy(alpha = 0.18f),
                                Color.Transparent,
                            ),
                            start = sunCenter,
                            end = Offset(
                                sunCenter.x + cos(angle) * len,
                                sunCenter.y + sin(angle) * len,
                            ),
                        ),
                        start = sunCenter,
                        end = Offset(
                            sunCenter.x + cos(angle) * len,
                            sunCenter.y + sin(angle) * len,
                        ),
                        strokeWidth = minDim * 0.085f,
                        cap = StrokeCap.Round,
                    )
                }
            } else {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF030715),
                            Color(0xFF091330),
                            Color(0xFF132248),
                            Color(0xFF1B2E54),
                        ),
                    ),
                )
                val moonCenter = Offset(w * 0.80f, h * 0.11f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFE6F0FF).copy(alpha = 0.44f),
                            Color(0xFF7CA4E8).copy(alpha = 0.16f),
                            Color.Transparent,
                        ),
                        center = moonCenter,
                        radius = minDim * 0.48f,
                    ),
                    radius = minDim * 0.48f,
                    center = moonCenter,
                )
                drawCircle(
                    color = Color(0xFFF4F8FF),
                    radius = minDim * 0.056f,
                    center = moonCenter,
                )
                particles.forEach { star ->
                    val twinkle = 0.35f + 0.65f * sin(time * (1.4f + star.speed * 1.5f) + star.phase)
                    drawCircle(
                        color = Color(0xFFEBF3FF).copy(alpha = 0.22f + 0.62f * twinkle),
                        radius = 1.2f + star.sizeFactor * 1.3f,
                        center = Offset(star.xFraction * w, star.yFraction * h * 0.64f),
                    )
                }
            }
        }

        WeatherCondition.CLOUDY -> {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = if (isDay) {
                        listOf(Color(0xFF164A96), Color(0xFF3E7BC0), Color(0xFF8EB4D8))
                    } else {
                        listOf(Color(0xFF070F22), Color(0xFF13203A), Color(0xFF21314E))
                    },
                ),
            )
            val cloudHighlight = if (isDay) Color(0xFFFCFDFF) else Color(0xFF8CA2C4)
            val cloudShadow = if (isDay) Color(0xFF6682A6) else Color(0xFF162238)
            particles.forEach { cloud ->
                val cx = ((cloud.xFraction + time * 0.016f * cloud.speed) % 1.4f - 0.2f) * w
                val cy = (0.12f + cloud.yFraction * 0.56f) * h
                val rx = w * (0.34f + 0.16f * cloud.sizeFactor)
                val ry = h * (0.09f + 0.05f * cloud.sizeFactor)
                drawOval(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            cloudHighlight.copy(alpha = if (isDay) 0.72f else 0.30f),
                            cloudShadow.copy(alpha = if (isDay) 0.50f else 0.36f),
                            Color.Transparent,
                        ),
                        startY = cy - ry,
                        endY = cy + ry,
                    ),
                    topLeft = Offset(cx - rx, cy - ry),
                    size = Size(rx * 2f, ry * 2f),
                )
            }
        }

        WeatherCondition.RAIN -> {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = if (isDay) {
                        listOf(Color(0xFF1B3452), Color(0xFF375572), Color(0xFF5A7791))
                    } else {
                        listOf(Color(0xFF060E1B), Color(0xFF122138), Color(0xFF1F334C))
                    },
                ),
            )
            // Simulated wet glass water beads with bright lower caustic & upper specular highlight
            particles.take(24).forEach { bead ->
                val bx = bead.xFraction * w
                val by = ((bead.yFraction + time * 0.045f * bead.speed) % 1.08f - 0.04f) * h
                val r = 4.5f + bead.sizeFactor * 6.5f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.28f),
                            Color(0xFF9AC0EE).copy(alpha = 0.18f),
                            Color.Black.copy(alpha = 0.18f),
                        ),
                        center = Offset(bx - r * 0.22f, by - r * 0.25f),
                        radius = r,
                    ),
                    radius = r,
                    center = Offset(bx, by),
                )
            }
        }

        WeatherCondition.STORM -> {
            val flash = computeStormFlashIntensity(time)
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF070C18),
                        Color(0xFF131D32),
                        Color(0xFF212E44),
                    ),
                ),
            )
            if (flash > 0.02f) {
                drawRect(color = Color(0xFFBBD6FF).copy(alpha = flash * 0.34f))
                val boltX = w * 0.62f
                val boltPath = Path().apply {
                    moveTo(boltX, h * 0.04f)
                    lineTo(boltX - w * 0.05f, h * 0.20f)
                    lineTo(boltX + w * 0.03f, h * 0.34f)
                    lineTo(boltX - w * 0.04f, h * 0.52f)
                    lineTo(boltX + w * 0.02f, h * 0.66f)
                }
                drawPath(
                    path = boltPath,
                    color = Color(0xFF92BEFF).copy(alpha = flash * 0.58f),
                    style = Stroke(width = 14f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawPath(
                    path = boltPath,
                    color = Color.White.copy(alpha = flash * 0.94f),
                    style = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }

        WeatherCondition.SNOW -> {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = if (isDay) {
                        listOf(Color(0xFF24528A), Color(0xFF5E8AB6), Color(0xFFB0C9DF))
                    } else {
                        listOf(Color(0xFF081226), Color(0xFF162947), Color(0xFF284062))
                    },
                ),
            )
        }

        WeatherCondition.FOG -> {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = if (isDay) {
                        listOf(Color(0xFF335270), Color(0xFF7890A6), Color(0xFFBFCBD4))
                    } else {
                        listOf(Color(0xFF0A1220), Color(0xFF1A283B), Color(0xFF2E4055))
                    },
                ),
            )
            particles.forEach { bank ->
                val drift = sin(time * 0.25f * bank.speed + bank.phase) * w * 0.12f
                val y = (0.14f + bank.yFraction * 0.66f) * h
                val bh = h * 0.22f
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFFEEF4FA).copy(alpha = if (isDay) 0.30f else 0.16f),
                            Color.Transparent,
                        ),
                        startY = y - bh * 0.5f,
                        endY = y + bh * 0.5f,
                    ),
                    topLeft = Offset(drift - w * 0.15f, y - bh * 0.5f),
                    size = Size(w * 1.3f, bh),
                )
            }
        }
    }
}

// =================================================================================================
// Flagship Hyper-Realistic AGSL Fragment Shaders
// Strict Skia AGSL syntax ONLY: float2/float3/float4/half4, float2x2, no #define, no vec*/mat*,
// top-left origin fragCoord, strictly edge0 < edge1 on all smoothstep calls, safe pow/sqrt bases.
// =================================================================================================

private const val AGSL_NOISE_LIB = """
float hash21(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float valueNoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    // Quintic C2-continuous interpolation removes lattice crease artifacts
    float2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm5(float2 p) {
    float v = 0.0;
    float amp = 0.50;
    float2x2 rot = float2x2(0.80, 0.60, -0.60, 0.80);
    for (int i = 0; i < 5; i++) {
        v += amp * valueNoise(p);
        p = rot * p * 2.04 + float2(17.1, 31.7);
        amp *= 0.50;
    }
    return v;
}

float fbm4(float2 p) {
    float v = 0.0;
    float amp = 0.52;
    float2x2 rot = float2x2(0.80, 0.60, -0.60, 0.80);
    for (int i = 0; i < 4; i++) {
        v += amp * valueNoise(p);
        p = rot * p * 2.03 + float2(11.3, 23.9);
        amp *= 0.50;
    }
    return v;
}

// Sculpted puffy cumulus FBM combining smooth density mounds with rounded cauliflower billow octaves
float cumulusFbm(float2 p) {
    float v = 0.0;
    float amp = 0.52;
    float2x2 rot = float2x2(0.80, 0.60, -0.60, 0.80);
    for (int i = 0; i < 5; i++) {
        float n = valueNoise(p);
        float billow = 1.0 - abs(2.0 * n - 1.0);
        // Low octaves stay rounded and coherent; higher octaves sculpt crisp cauliflower billows
        float sampleVal = (i < 2) ? mix(n, billow * billow, 0.28) : mix(n, billow, 0.52);
        v += amp * sampleVal;
        p = rot * p * 2.05 + float2(13.7, 29.3);
        amp *= 0.50;
    }
    return v;
}

// Filmic highlight rolloff so bright sun cores, silver linings & lightning bloom naturally on OLED
float3 filmicToneMap(float3 x) {
    float3 num = x * (2.51 * x + 0.03);
    float3 den = x * (2.43 * x + 0.59) + 0.14;
    return clamp(num / max(den, float3(0.001)), 0.0, 1.0);
}

// Subtle 1-LSB triangular micro-dither eliminates 8-bit sky gradient banding on OLED screens
float3 oledDither(float2 fragCoord) {
    float d = hash21(fragCoord) - 0.5;
    return float3(d / 255.0);
}
"""

private const val AGSL_RAINDROP_GLASS_LIB = """
float3 rainDropLayer(float2 uv, float t, float speedScale) {
    float2 aspect = float2(2.45, 1.0);
    float2 st = uv * aspect;
    st.y -= t * speedScale;

    float2 gv = fract(st) - 0.5;
    float2 id = floor(st);

    float n = hash21(id);
    float n2 = hash21(id + float2(31.4, 17.8));
    // Tuned stick-slip phase: pauses naturally under surface tension, never creeps upward
    float tt = t * 1.02 + n * 6.28318;

    // Organic lateral meandering along hydrophobic glass tracks
    float w = uv.y * 9.2 + n2 * 6.28318;
    float x = (n - 0.5) * 0.76;
    float sw = max(sin(w), 0.0);
    float sw2 = sw * sw;
    x += (0.40 - abs(x)) * sin(3.0 * w) * (sw2 * sw2 * sw2) * 0.40;

    // Stick-slip downward gravity wave
    float yHead = sin(tt + sin(tt + sin(tt) * 0.5)) * 0.38;
    float yCurve = clamp((gv.x - x) * (gv.x - x), 0.0, 0.055);
    float yDrop = yHead - yCurve;

    float2 dropPos = (gv - float2(x, yDrop)) / aspect;
    // Gravity-weighted plump teardrop shape (slightly fuller lower belly)
    float belly = 1.0 - clamp(dropPos.y * 2.2, -0.22, 0.22);
    float2 shapedDrop = float2(dropPos.x * belly, dropPos.y * 0.76);
    float dropSize = 0.044 + 0.018 * n2;
    float drop = 1.0 - smoothstep(dropSize * 0.28, dropSize, length(shapedDrop));

    // World-locked stationary micro-beads left behind in the wet wake above the drop head
    float2 trailPos = float2((gv.x - x) / aspect.x, (fract(uv.y * 8.5 + n * 1.7) - 0.5) / 8.5);
    float trailBead = 1.0 - smoothstep(0.006, 0.022, length(trailPos));

    // Wake strictly above drop head (yHead > gv.y in top-left Y-down coordinates)
    float aboveHead = smoothstep(-0.035, 0.035, yHead - gv.y);
    float topFade = clamp((gv.y + 0.5) / max(yHead + 0.5, 0.05), 0.0, 1.0);
    float fogTrail = aboveHead * topFade * topFade;
    trailBead *= fogTrail;
    fogTrail *= 1.0 - smoothstep(0.024, 0.052, abs(dropPos.x));

    float2 offs = drop * dropPos + trailBead * trailPos * 0.85;
    float mask = clamp(drop + trailBead * 0.78 + fogTrail * 0.34, 0.0, 1.0);
    return float3(offs.x, offs.y, mask);
}

float3 staticGlassBeads(float2 uv, float t) {
    float2 st = uv * 36.0;
    float2 id = floor(st);
    float2 gv = fract(st) - 0.5;

    float n = hash21(id);
    float n2 = hash21(id + float2(19.7, 43.1));
    float2 pos = float2(n - 0.5, n2 - 0.5) * 0.58;

    float phase = fract(t * 0.10 + n * 7.0);
    float life = smoothstep(0.0, 0.22, phase) * (1.0 - smoothstep(0.68, 1.0, phase));
    float visible = step(0.40, n2);
    float radius = (0.13 + 0.16 * n) * (0.45 + 0.55 * life);

    float d = length(gv - pos);
    float drop = (1.0 - smoothstep(radius * 0.30, radius, d)) * life * visible;
    float2 offs = (gv - pos) * drop * 0.34;
    return float3(offs.x, offs.y, drop);
}
"""

// 1. CLEAR DAY: Physical Rayleigh/Mie sky + silky sunlit cirrus + organic crepuscular shafts (zero pinwheel) + refined solar bloom
private const val CLEAR_DAY_AGSL = """
uniform float2 resolution;
uniform float time;
""" + AGSL_NOISE_LIB + """
float3 lensGhost(float2 p, float2 center, float radius, float3 tint) {
    float d = length(p - center);
    float body = (1.0 - smoothstep(0.0, radius, d)) * 0.30;
    float ring = smoothstep(radius * 0.65, radius * 0.90, d) * (1.0 - smoothstep(radius * 0.90, radius * 1.08, d)) * 0.52;
    return tint * (body + ring);
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / resolution;
    float aspect = resolution.x / resolution.y;
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);

    // Gracefully elevated upper-right sun keeps clock digits clean & luminous
    float2 sunUV = float2(0.82, 0.085);
    float2 sunP = float2((sunUV.x - 0.5) * aspect, sunUV.y - 0.5);
    float2 rel = p - sunP;
    float sunDist = length(rel);

    // Physical Rayleigh atmospheric gradient (deep royal cerulean zenith -> airy horizon)
    float3 zenith = float3(0.042, 0.220, 0.595);
    float3 midSky = float3(0.135, 0.465, 0.855);
    float3 horizon = float3(0.545, 0.780, 0.945);
    float3 sky = mix(zenith, midSky, smoothstep(0.0, 0.48, uv.y));
    sky = mix(sky, horizon, smoothstep(0.42, 1.0, uv.y));

    // Warm Mie forward-scattering golden-peach halo near sun & horizon azimuth
    float mieWide = exp(-sunDist * 1.55);
    float azimuthGlow = exp(-abs(p.x - sunP.x) * 1.15) * smoothstep(0.30, 1.0, uv.y);
    sky += float3(0.28, 0.21, 0.10) * mieWide * 0.52;
    sky += float3(0.18, 0.14, 0.07) * azimuthGlow * 0.72;

    // Delicate high-altitude wind-swept sunlit cirrus filaments
    float2 cirrusUV = float2(p.x * 1.50 - time * 0.010, p.y * 4.10 + time * 0.003);
    float cWarp = fbm4(cirrusUV * 0.85 + float2(3.1, 1.7));
    float cirrus = fbm5(cirrusUV + float2(cWarp * 0.92, -cWarp * 0.16));
    float cirrusMask = smoothstep(0.55, 0.87, cirrus) * (1.0 - smoothstep(0.42, 0.90, uv.y)) * 0.40;
    float3 cirrusColor = mix(float3(0.92, 0.96, 1.0), float3(1.0, 0.95, 0.84), exp(-sunDist * 1.7));
    sky = mix(sky, cirrusColor, cirrusMask);

    // Organic, smooth angular-FBM crepuscular rays (attenuated near sun core -> ZERO pinwheel pinch!)
    float ang = atan(rel.y, rel.x + 0.00001);
    float beamNoise = fbm4(float2(ang * 2.6 + time * 0.035, sunDist * 0.55 - time * 0.045));
    float fineBeam = valueNoise(float2(ang * 5.8 - time * 0.055, sunDist * 0.90));
    float organicBeams = smoothstep(0.42, 0.84, beamNoise * 0.72 + fineBeam * 0.28);
    float rayEnv = smoothstep(0.07, 0.26, sunDist) * exp(-sunDist * 1.65);
    // Warm sunlit ivory-amber rays blended gently without shifting sky to green
    sky += float3(1.0, 0.93, 0.78) * organicBeams * rayEnv * 0.34;

    // Blazing solar disc + Mie corona + soft optical bloom
    float solarCore = exp(-sunDist * 34.0);
    float solarCorona = exp(-sunDist * 9.5);
    float solarBloom = exp(-sunDist * 2.45);
    sky += float3(1.0, 0.85, 0.58) * solarBloom * 0.46;
    sky += float3(1.0, 0.93, 0.74) * solarCorona * 0.82;
    sky += float3(1.0, 0.99, 0.95) * solarCore * 1.45;

    // Ultra-refined optical camera flare ghosts (low-alpha atmospheric bokeh, never distracting)
    float2 axis = -sunP;
    float3 flare = float3(0.0);
    flare += lensGhost(p, sunP + axis * 0.52, 0.050, float3(1.0, 0.90, 0.68)) * 0.16;
    flare += lensGhost(p, sunP + axis * 1.08, 0.034, float3(0.66, 0.92, 1.0)) * 0.13;
    flare += lensGhost(p, sunP + axis * 1.62, 0.078, float3(1.0, 0.84, 0.90)) * 0.11;
    sky += flare * (0.92 + 0.08 * sin(time * 0.5));

    // Gentle exposure curve preserving rich cerulean blues while blooming highlights cleanly
    float3 col = sky / (float3(1.0) + sky * 0.20) + oledDither(fragCoord);
    return half4(clamp(col, 0.0, 1.0), 1.0);
}
"""

// 2. CLEAR NIGHT: Deep cosmic indigo + Milky Way dust + 3D waxing-gibbous moon with terminator & maria + razor-sharp starfield + dynamic meteor
private const val CLEAR_NIGHT_AGSL = """
uniform float2 resolution;
uniform float time;
""" + AGSL_NOISE_LIB + """
float3 starLayer(float2 p, float scale, float t, float brightness, float allowCross) {
    float2 st = p * scale;
    float2 id = floor(st);
    float2 gv = fract(st) - 0.5;

    float h1 = hash21(id);
    float h2 = hash21(id + float2(37.2, 19.8));
    float h3 = hash21(id + float2(71.9, 53.4));

    if (h1 < 0.74) return float3(0.0);

    float2 pos = float2(h2 - 0.5, h3 - 0.5) * 0.74;
    float2 dVec = gv - pos;
    float d2 = dot(dVec, dVec);

    float mag = (h1 - 0.74) / 0.26;
    float twinkle = 0.56 + 0.44 * sin(t * (1.6 + h2 * 3.4) + h3 * 45.0);
    // Tight Gaussian pinpoint cores for crisp OLED starlight
    float core = exp(-d2 * (340.0 - mag * 190.0)) * (0.45 + 0.55 * mag);
    float halo = exp(-sqrt(max(d2, 0.0)) * (26.0 - mag * 10.0)) * mag * 0.24;

    float crossGlow = 0.0;
    if (allowCross > 0.5 && mag > 0.68) {
        float sx = exp(-abs(dVec.y) * 72.0) * exp(-abs(dVec.x) * 10.5);
        float sy = exp(-abs(dVec.x) * 72.0) * exp(-abs(dVec.y) * 10.5);
        crossGlow = (sx + sy) * (mag - 0.68) * 1.45;
    }

    // Planckian stellar color temperature (O/B blue-white -> pure white -> G/K warm gold)
    float3 blueStar = float3(0.70, 0.85, 1.0);
    float3 warmStar = float3(1.0, 0.89, 0.72);
    float3 starTint = mix(blueStar, warmStar, h3 * h3);
    return starTint * (core + halo + crossGlow) * twinkle * brightness;
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / resolution;
    float aspect = resolution.x / resolution.y;
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);

    // Deep cosmic indigo zenith -> velvety sapphire -> nocturnal horizon airglow
    float3 zenith = float3(0.011, 0.022, 0.078);
    float3 midSky = float3(0.030, 0.064, 0.172);
    float3 horizon = float3(0.082, 0.145, 0.275);
    float3 col = mix(zenith, midSky, smoothstep(0.0, 0.56, uv.y));
    col = mix(col, horizon, smoothstep(0.50, 1.0, uv.y));

    // Diagonal Milky Way galactic band with luminous nebula clouds & dark interstellar dust rifts
    float2 mw = float2(p.x * 0.80 + p.y * 0.60, -p.x * 0.60 + p.y * 0.80);
    float bandMask = exp(-mw.y * mw.y * 10.5) * (1.0 - smoothstep(0.46, 0.94, uv.y));
    float dust = fbm5(mw * 4.4 + float2(2.3, 1.1));
    float darkRift = smoothstep(0.34, 0.70, fbm4(mw * 7.8 + float2(8.1, 4.4)));
    float3 mwCool = float3(0.10, 0.15, 0.29);
    float3 mwWarm = float3(0.17, 0.15, 0.27);
    col += mix(mwCool, mwWarm, dust) * bandMask * dust * (0.38 + 0.62 * darkRift) * 0.92;

    // Moon geometry positioned cleanly in upper-right sky
    float2 moonUV = float2(0.80, 0.11);
    float2 moonP = float2((moonUV.x - 0.5) * aspect, moonUV.y - 0.5);
    float2 mRel = p - moonP;
    float mDist = length(mRel);
    float moonRadius = 0.040;

    // Layered atmospheric lunar aureole + subtle 22-degree ice-crystal halo
    col += float3(0.36, 0.56, 0.92) * exp(-mDist * 3.6) * 0.30;
    col += float3(0.76, 0.86, 1.0) * exp(-mDist * 14.0) * 0.54;
    float ringDist = abs(mDist - 0.145);
    col += float3(0.52, 0.70, 0.96) * exp(-ringDist * 38.0) * 0.065;

    // Multi-magnitude twinkling starfield (occluded behind moon disc)
    float starMask = (1.0 - smoothstep(0.52, 0.94, uv.y)) * smoothstep(moonRadius * 0.96, moonRadius * 1.32, mDist);
    float mwBoost = 1.0 + bandMask * 0.55;
    col += starLayer(p + float2(time * 0.0005, 0.0), 62.0, time, 0.72 * mwBoost, 0.0) * starMask;
    col += starLayer(p + float2(11.3, 4.7) + float2(time * 0.0008, 0.0), 34.0, time * 1.08, 1.05, 0.0) * starMask;
    col += starLayer(p + float2(23.1, 9.4) + float2(time * 0.0011, 0.0), 16.0, time * 0.94, 1.40, 1.0) * starMask;

    // Photorealistic 3D spherical waxing-gibbous moon with terminator shading, lunar maria & earthshine
    float moonDisc = 1.0 - smoothstep(moonRadius - 0.0028, moonRadius + 0.0018, mDist);
    if (moonDisc > 0.001) {
        float2 sphereUV = mRel / moonRadius;
        float z = sqrt(max(0.0, 1.0 - dot(sphereUV, sphereUV)));
        float3 normal = normalize(float3(sphereUV.x, sphereUV.y, max(z, 0.001)));
        float3 sunDir = normalize(float3(0.66, -0.26, 0.70));

        float ndl = dot(normal, sunDir);
        float daySide = smoothstep(-0.14, 0.34, ndl);
        float earthshine = 0.09;

        float maria = fbm5(sphereUV * 3.2 + float2(2.4, 5.1));
        float craters = valueNoise(sphereUV * 10.5 + float2(1.2, 3.8));
        float3 highland = float3(0.96, 0.97, 1.0);
        float3 sea = float3(0.64, 0.70, 0.80);
        float3 albedo = mix(highland, sea, smoothstep(0.43, 0.72, maria) * 0.68);
        albedo *= 0.88 + 0.12 * craters;

        float limb = 0.76 + 0.24 * pow(max(z, 0.0001), 0.42);
        float3 litMoon = albedo * (earthshine + daySide * 0.94) * limb;
        // Cool silvery-blue tint on earthshine shadow side
        litMoon += float3(0.05, 0.09, 0.18) * (1.0 - daySide) * limb;
        col = mix(col, litMoon, moonDisc);
    }

    // Dynamic shooting star with varied upper-sky origin per 8.5s cycle
    float meteorPeriod = 8.5;
    float meteorCycle = mod(time + 2.2, meteorPeriod);
    float meteorIdx = floor((time + 2.2) / meteorPeriod);
    if (meteorCycle < 1.05) {
        float mProg = meteorCycle / 1.05;
        float r1 = hash21(float2(meteorIdx, 1.7));
        float r2 = hash21(float2(meteorIdx, 5.3));
        float2 mStart = float2((-0.44 + r1 * 0.34) * aspect, -0.42 + r2 * 0.14);
        float2 mDir = normalize(float2(0.84, 0.38 + r2 * 0.14));
        float2 mHead = mStart + mDir * (mProg * 0.48);
        float2 toP = p - mHead;
        float along = dot(toP, -mDir);
        float perp = length(toP + mDir * along);
        float tailMask = smoothstep(0.0, 0.010, along) * (1.0 - smoothstep(0.010, 0.21, along));
        float fadeEnv = smoothstep(0.0, 0.15, mProg) * (1.0 - smoothstep(0.66, 1.0, mProg));
        float headGlow = exp(-length(toP) * 155.0);
        float streak = exp(-perp * 290.0) * tailMask * (1.0 - along / 0.21);
        col += float3(0.86, 0.95, 1.0) * (headGlow * 1.45 + streak * 0.95) * fadeEnv;
    }

    col += oledDither(fragCoord);
    return half4(clamp(col, 0.0, 1.0), 1.0);
}
"""

// 3. CLOUDY: Flagship 3-step Beer-Lambert volumetric cumulus with crisp sunlit tops, silver-blue undersides, Henyey-Greenstein silver lining & atmospheric perspective (ZERO pinwheels!)
private const val CLOUDY_AGSL = """
uniform float2 resolution;
uniform float time;
uniform float isDay;
""" + AGSL_NOISE_LIB + """
// Fast 3-octave cumulus lobe sampler for directional light-march transmittance (keeps 120fps on OLED)
float cumulusLightFbm(float2 p) {
    float v = 0.0;
    float amp = 0.57;
    float2x2 rot = float2x2(0.80, 0.60, -0.60, 0.80);
    for (int i = 0; i < 3; i++) {
        float n = valueNoise(p);
        float billow = 1.0 - abs(2.0 * n - 1.0);
        float sampleVal = (i < 1) ? mix(n, billow * billow, 0.28) : mix(n, billow, 0.48);
        v += amp * sampleVal;
        p = rot * p * 2.05 + float2(13.7, 29.3);
        amp *= 0.50;
    }
    return v;
}

// Returns float2(density, volumetricLight) using shared domain warp + Beer-Lambert light march
float2 sampleCumulusLayer(float2 p, float2 lightDir, float t, float speed, float coverage) {
    float2 q = p + float2(-t * speed, 0.0);
    float2 warp = float2(
        fbm4(q * 0.82 + float2(3.7, 1.9)),
        fbm4(q * 0.82 + float2(8.3, 5.4))
    );
    float2 warped = q * 1.28 + (warp - 0.5) * 0.72;
    float base = cumulusFbm(warped);
    float density = smoothstep(coverage, coverage + 0.34, base);

    // 3-step Beer-Lambert directional light march toward upper-right sun/moon
    float s1 = smoothstep(coverage, coverage + 0.34, cumulusLightFbm(warped + lightDir * 0.075));
    float s2 = smoothstep(coverage, coverage + 0.34, cumulusLightFbm(warped + lightDir * 0.175));
    float s3 = smoothstep(coverage, coverage + 0.34, cumulusLightFbm(warped + lightDir * 0.300));
    float opticalDepth = s1 * 0.48 + s2 * 0.34 + s3 * 0.18;
    float transmittance = exp(-opticalDepth * 2.65);

    // Local sunward slope brightens cauliflower tops and deepens shadowed bases
    float slopeLit = clamp((density - s1) * 2.0 + 0.48, 0.0, 1.0);
    float light = clamp(transmittance * 0.62 + slopeLit * 0.44, 0.0, 1.0);
    return float2(density, light);
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / resolution;
    float aspect = resolution.x / resolution.y;
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);

    // Vibrant flagship sky base (crisp alpine cerulean day / deep nocturnal sapphire night)
    float3 dayTop = float3(0.068, 0.265, 0.615);
    float3 dayMid = float3(0.205, 0.480, 0.815);
    float3 dayBot = float3(0.555, 0.725, 0.870);

    float3 nightTop = float3(0.018, 0.038, 0.105);
    float3 nightMid = float3(0.052, 0.095, 0.195);
    float3 nightBot = float3(0.112, 0.168, 0.278);

    float3 skyTop = mix(nightTop, dayTop, isDay);
    float3 skyMid = mix(nightMid, dayMid, isDay);
    float3 skyBot = mix(nightBot, dayBot, isDay);
    float3 col = mix(skyTop, skyMid, smoothstep(0.0, 0.50, uv.y));
    col = mix(col, skyBot, smoothstep(0.46, 1.0, uv.y));

    // Off-corner upper-right sun/moon gives crisp directional sculpting with zero starburst artifact
    float2 lightP = float2(0.46 * aspect, -0.48);
    float2 toLight = lightP - p;
    float lightDist = length(toLight);
    float2 lightDir = toLight / max(lightDist, 0.001);

    // Smooth atmospheric Mie glow radiating gently from upper-right sky
    float3 sunTint = mix(float3(0.62, 0.78, 1.0), float3(1.0, 0.94, 0.82), isDay);
    col += sunTint * exp(-lightDist * 1.85) * mix(0.24, 0.44, isDay);

    // Layer 0: Delicate high-altitude cirrus streaks visible inside blue sky windows
    float2 cirrusP = float2(p.x * 1.85 - time * 0.008, p.y * 4.4);
    float cirrus = smoothstep(0.56, 0.86, fbm4(cirrusP)) * (1.0 - smoothstep(0.45, 0.88, uv.y));
    float3 cirrusCol = mix(float3(0.20, 0.30, 0.46), float3(0.92, 0.96, 1.0), isDay);
    col = mix(col, cirrusCol, cirrus * 0.30);

    // Subtle atmospheric perspective compression toward horizon
    float perspY = 1.0 + smoothstep(0.25, 1.0, uv.y) * 0.55;

    // Layer 1: Mid-altitude sunlit cumulus deck (3-step Beer-Lambert volumetric lighting)
    float2 farP = float2(p.x * 2.15, p.y * 2.15 * perspY + 0.18);
    float2 farCloud = sampleCumulusLayer(farP, lightDir, time, 0.014, 0.44);
    float farD = farCloud.x;
    float farLit = farCloud.y;

    float3 farShadow = mix(float3(0.06, 0.10, 0.19), float3(0.44, 0.56, 0.72), isDay);
    float3 farBright = mix(float3(0.28, 0.39, 0.58), float3(0.98, 0.99, 1.0), isDay);
    float3 farCol = mix(farShadow, farBright, farLit);
    // Distant clouds blend gently into horizon haze for photographic depth
    float farHaze = smoothstep(0.52, 1.0, uv.y) * 0.45;
    farCol = mix(farCol, skyBot, farHaze);
    col = mix(col, farCol, farD * 0.82 * (1.0 - smoothstep(0.72, 1.0, uv.y) * 0.55));

    // Layer 2: Near foreground billowing cumulus with crisp cauliflower tops & silver lining
    float2 nearP = float2(p.x * 1.62 + 4.1, p.y * 1.72 * (0.95 + uv.y * 0.25) - 0.08);
    float2 nearCloud = sampleCumulusLayer(nearP, lightDir, time, 0.026, 0.46);
    float nearD = nearCloud.x;
    float diffuse = nearCloud.y;

    // Physical forward-scattering silver lining concentrated along thin sunlit edges
    float edgeMask = smoothstep(0.04, 0.36, nearD) * (1.0 - smoothstep(0.36, 0.88, nearD));
    float forwardScatter = exp(-lightDist * 1.35) * (0.45 + 0.55 * diffuse);
    float silverLining = edgeMask * forwardScatter * 1.45;

    float3 nearShadow = mix(float3(0.045, 0.075, 0.145), float3(0.36, 0.47, 0.63), isDay);
    float3 nearMid = mix(float3(0.14, 0.21, 0.34), float3(0.74, 0.82, 0.91), isDay);
    float3 nearHighlight = mix(float3(0.38, 0.50, 0.70), float3(1.0, 0.99, 0.96), isDay);

    float3 nearCol = mix(nearShadow, nearMid, smoothstep(0.0, 0.55, diffuse));
    nearCol = mix(nearCol, nearHighlight, smoothstep(0.42, 1.0, diffuse));
    nearCol += sunTint * silverLining * mix(0.40, 0.68, isDay);

    // Soft atmospheric blending toward lower frame keeps Snooze/Dismiss backdrop lush & smooth
    float nearHaze = smoothstep(0.58, 1.0, uv.y) * 0.50;
    nearCol = mix(nearCol, mix(skyMid, skyBot, 0.65), nearHaze);
    float nearAlpha = nearD * (0.90 - 0.32 * smoothstep(0.68, 1.0, uv.y));
    col = mix(col, nearCol, clamp(nearAlpha, 0.0, 0.94));

    // Gentle highlight compression + OLED dither
    col = col / (float3(1.0) + col * 0.12) + oledDither(fragCoord);
    return half4(clamp(col, 0.0, 1.0), 1.0);
}
"""

// 4. RAIN: Moody rain sky + distant rain curtains + bokeh lights + BigWigs convex-lens glass droplets with internal caustics & specular glints
private const val RAIN_AGSL = """
uniform float2 resolution;
uniform float time;
uniform float isDay;
""" + AGSL_NOISE_LIB + AGSL_RAINDROP_GLASS_LIB + """
float3 sampleRainAtmosphere(float2 uv, float t, float dayFlag) {
    // Rich realistic slate-cerulean day rain / deep rain-washed midnight navy
    float3 dayTop = float3(0.10, 0.20, 0.33);
    float3 dayMid = float3(0.22, 0.35, 0.48);
    float3 dayBot = float3(0.37, 0.50, 0.61);

    float3 nightTop = float3(0.018, 0.038, 0.088);
    float3 nightMid = float3(0.048, 0.095, 0.182);
    float3 nightBot = float3(0.095, 0.162, 0.265);

    float3 col = mix(mix(nightTop, dayTop, dayFlag), mix(nightMid, dayMid, dayFlag), smoothstep(0.0, 0.50, uv.y));
    col = mix(col, mix(nightBot, dayBot, dayFlag), smoothstep(0.46, 1.0, uv.y));

    // Heavy drifting rain-bearing nimbostratus cloud canopy
    float2 cUV = float2(uv.x * 2.5 - t * 0.024, uv.y * 2.1);
    float clouds = fbm4(cUV);
    float3 cloudDark = mix(float3(0.028, 0.055, 0.115), float3(0.14, 0.22, 0.32), dayFlag);
    float3 cloudLight = mix(float3(0.13, 0.23, 0.36), float3(0.48, 0.60, 0.72), dayFlag);
    col = mix(col, mix(cloudDark, cloudLight, smoothstep(0.30, 0.78, clouds)), 0.62 * (1.0 - smoothstep(0.56, 1.0, uv.y)));

    // Subtle out-of-focus distant rain curtains drifting diagonally across background sky
    float2 curtainUV = float2(uv.x * 9.0 - uv.y * 1.15 - t * 0.12, uv.y * 2.4 - t * 0.65);
    float curtain = smoothstep(0.42, 0.82, valueNoise(curtainUV)) * 0.085;
    col += mix(float3(0.30, 0.45, 0.65), float3(0.65, 0.76, 0.86), dayFlag) * curtain;

    // Out-of-focus atmospheric bokeh light pools so convex glass raindrops refract vivid highlights
    float g1 = exp(-length(uv - float2(0.22, 0.66)) * 3.9);
    float g2 = exp(-length(uv - float2(0.78, 0.58)) * 3.4);
    float g3 = exp(-length(uv - float2(0.50, 0.26)) * 2.7);
    float g4 = exp(-length(uv - float2(0.34, 0.82)) * 4.4);
    float3 warmBokeh = mix(float3(0.46, 0.31, 0.17), float3(0.50, 0.58, 0.66), dayFlag);
    float3 coolBokeh = mix(float3(0.18, 0.38, 0.64), float3(0.58, 0.72, 0.85), dayFlag);
    col += warmBokeh * (g1 * 0.44 + g4 * 0.32);
    col += coolBokeh * (g2 * 0.46 + g3 * 0.36);
    return col;
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / resolution;
    float aspect = resolution.x / resolution.y;
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);

    // 3 layered glass water droplet fields: hero sliding drops + medium drops + fine mist beads
    float3 d1 = rainDropLayer(p * 3.15, time, 0.25);
    float3 d2 = rainDropLayer(p * 5.10 + float2(5.7, 2.3), time * 1.10, 0.29);
    float3 ds = staticGlassBeads(p, time);

    float2 totalOffs = d1.xy * 1.15 + d2.xy * 0.72 + ds.xy * 0.46;
    float dropMask = clamp(d1.z + d2.z * 0.78 + ds.z * 0.66, 0.0, 1.0);

    // True convex water lens refraction (inverts & magnifies sky/bokeh through spherical droplet)
    float2 refractedUV = clamp(uv - totalOffs * 3.35, 0.002, 0.998);
    float3 bgClear = sampleRainAtmosphere(refractedUV, time, isDay);

    // Subtle frosted condensation haze on untouched glass; cleared inside drops & wet trails
    float3 bgMisty = sampleRainAtmosphere(uv, time, isDay) * 0.91 + float3(0.025, 0.045, 0.072);
    float3 col = mix(bgMisty, bgClear * 1.14, clamp(dropMask * 1.38, 0.0, 1.0));

    // Physical 3D water meniscus shading: dark TIR rim + lower caustic crescent + sharp specular glint
    float2 n2 = totalOffs * 26.0;
    float3 normal = normalize(float3(n2.x, n2.y, 0.34));
    float3 skyLight = normalize(float3(-0.34, -0.70, 0.63));
    float3 causticDir = normalize(float3(0.22, 0.80, 0.56));

    float spec = pow(max(dot(normal, skyLight), 0.0001), 18.0) * dropMask;
    float lowerCaustic = pow(max(dot(normal, causticDir), 0.0001), 5.0) * dropMask * 0.52;
    float meniscusRim = smoothstep(0.05, 0.34, dropMask) * (1.0 - smoothstep(0.34, 0.84, dropMask));

    col -= float3(0.065, 0.085, 0.115) * meniscusRim;
    col += float3(0.78, 0.90, 1.0) * lowerCaustic * mix(0.68, 0.98, isDay);
    col += float3(0.97, 0.99, 1.0) * spec * mix(0.90, 1.20, isDay);

    col += oledDither(fragCoord);
    return half4(clamp(col, 0.0, 1.0), 1.0);
}
"""

// 5. STORM: Towering supercell cumulonimbus + multi-branch fractal forked lightning + volumetric cloud-bounce illumination + wind-driven glass rain
private const val STORM_AGSL = """
uniform float2 resolution;
uniform float time;
uniform float isDay;
""" + AGSL_NOISE_LIB + AGSL_RAINDROP_GLASS_LIB + """
float lightningBolt(float2 p, float boltX, float seed) {
    // Jagged fractal main trunk descending from supercell anvil
    float yMask = smoothstep(-0.48, -0.39, p.y) * (1.0 - smoothstep(0.14, 0.28, p.y));
    float jag = (valueNoise(float2(p.y * 13.0, seed * 7.3)) - 0.5) * 0.14;
    jag += (valueNoise(float2(p.y * 32.0, seed * 19.1)) - 0.5) * 0.048;
    jag += (valueNoise(float2(p.y * 68.0, seed * 37.9)) - 0.5) * 0.016;
    float trunkX = boltX + (p.y + 0.45) * 0.13 + jag;
    float dMain = abs(p.x - trunkX);
    float core = (exp(-dMain * 195.0) * 1.55 + exp(-dMain * 28.0) * 0.48) * yMask;

    // Dynamic branch heights per strike seed so every storm flash feels genuinely unique
    float f1Y = -0.28 + seed * 0.10;
    float f1Mask = smoothstep(f1Y, f1Y + 0.035, p.y) * (1.0 - smoothstep(f1Y + 0.22, f1Y + 0.32, p.y));
    float f1Start = boltX + (f1Y + 0.45) * 0.13 + (valueNoise(float2(f1Y * 13.0, seed * 7.3)) - 0.5) * 0.14;
    float f1X = f1Start - (p.y - f1Y) * 0.56 + (valueNoise(float2(p.y * 28.0, seed + 4.2)) - 0.5) * 0.052;
    float dF1 = abs(p.x - f1X);
    float fork1 = (exp(-dF1 * 215.0) * 1.00 + exp(-dF1 * 34.0) * 0.28) * f1Mask;

    float f2Y = -0.14 + (1.0 - seed) * 0.09;
    float f2Mask = smoothstep(f2Y, f2Y + 0.035, p.y) * (1.0 - smoothstep(f2Y + 0.18, f2Y + 0.27, p.y));
    float f2Start = boltX + (f2Y + 0.45) * 0.13 + (valueNoise(float2(f2Y * 13.0, seed * 7.3)) - 0.5) * 0.14;
    float f2X = f2Start + (p.y - f2Y) * 0.48 + (valueNoise(float2(p.y * 34.0, seed + 9.7)) - 0.5) * 0.042;
    float dF2 = abs(p.x - f2X);
    float fork2 = (exp(-dF2 * 225.0) * 0.85 + exp(-dF2 * 38.0) * 0.24) * f2Mask;

    // Subtle secondary twig branching off fork1
    float f3Y = f1Y + 0.10;
    float f3Mask = smoothstep(f3Y, f3Y + 0.025, p.y) * (1.0 - smoothstep(f3Y + 0.10, f3Y + 0.16, p.y));
    float f3Start = f1Start - (f3Y - f1Y) * 0.56 + (valueNoise(float2(f3Y * 28.0, seed + 4.2)) - 0.5) * 0.052;
    float f3X = f3Start + (p.y - f3Y) * 0.36 + (valueNoise(float2(p.y * 42.0, seed + 13.1)) - 0.5) * 0.028;
    float dF3 = abs(p.x - f3X);
    float fork3 = (exp(-dF3 * 250.0) * 0.62 + exp(-dF3 * 46.0) * 0.16) * f3Mask;

    return core + fork1 + fork2 + fork3;
}

float3 sampleStormSky(float2 uv, float2 p, float t, float flash, float boltX, float boltSeed, float dayFlag) {
    float3 topCol = mix(float3(0.020, 0.030, 0.068), float3(0.055, 0.085, 0.148), dayFlag);
    float3 botCol = mix(float3(0.062, 0.088, 0.145), float3(0.135, 0.178, 0.245), dayFlag);
    float3 sky = mix(topCol, botCol, smoothstep(0.0, 1.0, uv.y));

    // Towering domain-warped supercell cumulonimbus layers
    float2 q1 = float2(p.x * 1.55 - t * 0.055, p.y * 2.05 + t * 0.010);
    float warp1 = fbm4(q1 * 0.92 + float2(2.7, 6.1));
    float clouds = cumulusFbm(q1 * 1.38 + float2(warp1 * 0.85, -warp1 * 0.45));

    float2 q2 = float2(p.x * 2.35 - t * 0.085 + 5.1, p.y * 2.65);
    float lowScud = fbm4(q2);

    float3 anvilCore = float3(0.025, 0.036, 0.072);
    float3 anvilSteel = mix(float3(0.13, 0.17, 0.27), float3(0.23, 0.29, 0.40), dayFlag);
    float3 cloudCol = mix(anvilCore, anvilSteel, smoothstep(0.30, 0.78, clouds));
    cloudCol = mix(cloudCol, anvilCore * 0.85, smoothstep(0.50, 0.85, lowScud) * 0.45);
    sky = mix(sky, cloudCol, 0.86);

    // Subtle brooding intra-cloud sheet glow even between major strikes
    float heatPulse = 0.5 + 0.5 * sin(t * 1.35 + boltSeed * 6.28);
    float heatSpread = exp(-length(p - float2(-0.18 * (0.5 + boltSeed), -0.28)) * 2.4);
    sky += float3(0.28, 0.38, 0.62) * (1.0 - smoothstep(0.38, 0.82, clouds)) * heatSpread * heatPulse * 0.10;

    // Dramatic volumetric cloud-bounce sky illumination during lightning strikes:
    // thin cloud crevices blaze electric blue-white while thick anvil cores silhouette cleanly!
    float2 strikeCenter = float2(boltX, -0.22);
    float flashSpread = exp(-length(p - strikeCenter) * 1.95);
    float cloudThinness = 1.0 - smoothstep(0.32, 0.80, clouds) * 0.72;
    sky += float3(0.56, 0.76, 1.0) * flash * (0.24 + cloudThinness * flashSpread * 1.32);

    // Jagged multi-branch lightning plasma bolt behind wet glass
    if (flash > 0.04) {
        float bolt = lightningBolt(p, boltX, boltSeed);
        sky += float3(0.62, 0.80, 1.0) * bolt * flash * 0.88;
        sky += float3(1.0, 0.99, 1.0) * clamp(bolt - 0.52, 0.0, 1.4) * flash * 1.05;
    }

    return sky;
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / resolution;
    float aspect = resolution.x / resolution.y;
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);

    // Synchronized double-flicker storm strike cycle (7.2s period, matches Kotlin foreground rain)
    float cycle = mod(time, 7.2);
    float strikeIndex = floor(time / 7.2);
    float boltSeed = hash21(float2(strikeIndex, 3.7));
    float boltX = (boltSeed - 0.5) * aspect * 0.62;

    float flash = 0.0;
    if (cycle < 0.14) {
        flash = (1.0 - cycle / 0.14) * 1.0;
    } else if (cycle > 0.20 && cycle < 0.36) {
        flash = (1.0 - (cycle - 0.20) / 0.16) * 0.72;
    } else if (cycle > 3.80 && cycle < 4.02) {
        // Distant sheet-lightning pulse
        flash = (1.0 - (cycle - 3.80) / 0.22) * 0.28;
    }

    // Gale-tilted glass raindrops racing diagonally down the screen
    float2 windP = float2(p.x - p.y * 0.17, p.y);
    float3 d1 = rainDropLayer(windP * 3.35, time * 1.15, 0.30);
    float3 d2 = rainDropLayer(windP * 5.35 + float2(4.1, 8.3), time * 1.28, 0.35);
    float3 ds = staticGlassBeads(p, time * 1.20);

    float2 totalOffs = d1.xy * 1.14 + d2.xy * 0.74 + ds.xy * 0.44;
    float dropMask = clamp(d1.z + d2.z * 0.76 + ds.z * 0.60, 0.0, 1.0);

    float2 refUV = clamp(uv - totalOffs * 2.95, 0.002, 0.998);
    float2 refP = float2((refUV.x - 0.5) * aspect, refUV.y - 0.5);
    float3 col = sampleStormSky(refUV, refP, time, flash, boltX, boltSeed, isDay);

    // Wet specular highlights catching both brooding sky glow & electric lightning flashes
    float2 n2 = totalOffs * 26.0;
    float3 normal = normalize(float3(n2.x, n2.y, 0.34));
    float3 skyLight = normalize(float3(-0.30, -0.70, 0.64));
    float spec = pow(max(dot(normal, skyLight), 0.0001), 14.0) * dropMask;
    col += float3(0.84, 0.93, 1.0) * spec * (0.80 + flash * 1.25);

    col = filmicToneMap(col * 1.08) + oledDither(fragCoord);
    return half4(clamp(col, 0.0, 1.0), 1.0);
}
"""

// 6. SNOW: Luminous alpine winter sky + soft backlit snow clouds + 6-layer curl-wind photographic bokeh snowfall
private const val SNOW_AGSL = """
uniform float2 resolution;
uniform float time;
uniform float isDay;
""" + AGSL_NOISE_LIB + """
float snowBokehLayer(float2 p, float scale, float speed, float t, float softness, float seedOffset) {
    float2 st = p * scale;
    // Multi-frequency curl-like wind gusts so flakes swirl & flutter naturally in 3D space
    float gust = sin(t * 0.44 + seedOffset + p.y * 2.5) * 0.38 + cos(t * 0.76 - p.x * 2.1 + seedOffset * 1.3) * 0.22;
    st.x -= t * speed * 0.26 + gust;
    st.y -= t * speed;

    float2 id = floor(st);
    float2 gv = fract(st) - 0.5;

    float h1 = hash21(id + float2(seedOffset, seedOffset * 1.7));
    float h2 = hash21(id + float2(seedOffset + 19.3, 41.2));
    float h3 = hash21(id + float2(61.7, seedOffset + 11.4));

    if (h1 < 0.48) return 0.0;

    float2 pos = float2(h2 - 0.5, h3 - 0.5) * 0.62;
    pos.x += sin(t * (0.85 + h2 * 1.15) + h3 * 12.0) * 0.11;

    float radius = 0.075 + 0.145 * h1;
    float d = length(gv - pos);
    float disc = 1.0 - smoothstep(radius * (1.0 - softness), radius, d);
    // Creamy lens-bokeh outer diffraction ring on close foreground snowflakes
    float rim = smoothstep(radius * 0.56, radius * 0.86, d) * (1.0 - smoothstep(radius * 0.86, radius * 1.02, d)) * softness * 0.40;
    return (disc + rim) * (0.55 + 0.45 * h3);
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / resolution;
    float aspect = resolution.x / resolution.y;
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);

    // Crisp alpine winter sky (luminous glacier cerulean day / deep alpine sapphire night)
    float3 dayTop = float3(0.13, 0.34, 0.62);
    float3 dayMid = float3(0.38, 0.59, 0.79);
    float3 dayBot = float3(0.71, 0.82, 0.91);

    float3 nightTop = float3(0.024, 0.056, 0.148);
    float3 nightMid = float3(0.074, 0.148, 0.288);
    float3 nightBot = float3(0.165, 0.265, 0.415);

    float3 col = mix(mix(nightTop, dayTop, isDay), mix(nightMid, dayMid, isDay), smoothstep(0.0, 0.50, uv.y));
    col = mix(col, mix(nightBot, dayBot, isDay), smoothstep(0.46, 1.0, uv.y));

    // Diffused winter sun / moon luminescence veiled behind snow canopy
    float2 winterGlowP = float2(0.30 * aspect, -0.36);
    float glowDist = length(p - winterGlowP);
    col += mix(float3(0.42, 0.60, 0.90), float3(0.98, 0.96, 0.90), isDay) * exp(-glowDist * 1.8) * mix(0.24, 0.36, isDay);

    // Soft volumetric winter snow clouds across upper sky
    float2 cUV = float2(p.x * 1.38 - time * 0.014, p.y * 1.85);
    float clouds = cumulusFbm(cUV);
    float cloudMask = smoothstep(0.40, 0.82, clouds) * (1.0 - smoothstep(0.56, 1.0, uv.y));
    float3 cloudDark = mix(float3(0.11, 0.19, 0.34), float3(0.62, 0.72, 0.84), isDay);
    float3 cloudBright = mix(float3(0.28, 0.40, 0.58), float3(0.95, 0.98, 1.0), isDay);
    float3 cloudCol = mix(cloudDark, cloudBright, exp(-glowDist * 1.5) * 0.65 + 0.35);
    col = mix(col, cloudCol, cloudMask * 0.56);

    // 6 parallax depth-of-field snow bokeh layers (sparkling distant crystals -> creamy foreground bokeh)
    float sMicro = snowBokehLayer(p, 44.0, 0.26, time, 0.20, 0.7) * 0.28;
    float sFar = snowBokehLayer(p, 30.0, 0.36, time, 0.28, 2.3) * 0.38;
    float sMid1 = snowBokehLayer(p, 20.0, 0.50, time, 0.42, 5.9) * 0.50;
    float sMid2 = snowBokehLayer(p, 13.0, 0.66, time, 0.58, 10.4) * 0.58;
    float sNear = snowBokehLayer(p, 8.2, 0.84, time, 0.80, 16.7) * 0.46;
    float sBokeh = snowBokehLayer(p, 4.8, 1.04, time, 0.94, 24.1) * 0.30;

    float3 flakeCrisp = mix(float3(0.84, 0.92, 1.0), float3(1.0, 1.0, 1.0), isDay);
    float3 flakeSoft = mix(float3(0.76, 0.88, 1.0), float3(0.96, 0.99, 1.0), isDay);
    col += flakeCrisp * (sMicro + sFar + sMid1 + sMid2);
    col += flakeSoft * (sNear + sBokeh);

    col += oledDither(fragCoord);
    return half4(clamp(col, 0.0, 1.0), 1.0);
}
"""

// 7. FOG: Luminous atmospheric dawn/alpine mist with 4 depth-sheared rolling fog banks & diffused Mie glow
private const val FOG_AGSL = """
uniform float2 resolution;
uniform float time;
uniform float isDay;
""" + AGSL_NOISE_LIB + """
half4 main(float2 fragCoord) {
    float2 uv = fragCoord / resolution;
    float aspect = resolution.x / resolution.y;
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);

    // Refined atmospheric mist sky (cool slate-blue zenith -> pearlescent misty horizon)
    float3 dayTop = float3(0.18, 0.31, 0.47);
    float3 dayMid = float3(0.46, 0.58, 0.70);
    float3 dayBot = float3(0.73, 0.79, 0.84);

    float3 nightTop = float3(0.028, 0.056, 0.118);
    float3 nightMid = float3(0.088, 0.142, 0.228);
    float3 nightBot = float3(0.168, 0.235, 0.328);

    float3 col = mix(mix(nightTop, dayTop, isDay), mix(nightMid, dayMid, isDay), smoothstep(0.0, 0.50, uv.y));
    col = mix(col, mix(nightBot, dayBot, isDay), smoothstep(0.46, 1.0, uv.y));

    // Soft Mie diffused dawn-sun / lunar glow permeating the fog (ultra-smooth, zero hard spokes)
    float2 glowPos = float2(0.24 * aspect, -0.26);
    float glowDist = length(p - glowPos);
    float3 diffusedLight = mix(float3(0.46, 0.64, 0.88), float3(1.0, 0.92, 0.80), isDay);
    col += diffusedLight * exp(-glowDist * 1.55) * mix(0.30, 0.54, isDay);

    // Layer 1: High-altitude slow drifting atmospheric mist veil
    float2 p1 = float2(p.x * 1.75 - time * 0.018, p.y * 2.35 + 0.25);
    float w1 = fbm4(p1 * 0.82 + float2(2.1, 4.7));
    float mist1 = smoothstep(0.28, 0.82, fbm5(p1 + float2(w1 * 0.78, 0.0)));

    // Layer 2: Mid-altitude counter-shearing mist ribbon with lit upper crest
    float2 p2 = float2(p.x * 2.15 + time * 0.028 + 5.2, p.y * 2.75 - 0.15);
    float w2 = fbm4(p2 * 0.90 + float2(6.3, 1.4));
    float m2Field = fbm5(p2 + float2(-w2 * 0.85, w2 * 0.24));
    float mist2 = smoothstep(0.32, 0.84, m2Field);
    float mist2Crest = clamp((m2Field - fbm4(p2 + float2(0.0, -0.14))) * 2.2 + 0.45, 0.0, 1.0);
    float bank2Mask = smoothstep(0.08, 0.44, uv.y) * (1.0 - smoothstep(0.76, 1.0, uv.y) * 0.30);

    // Layer 3: Lush lower-valley rolling fog bank
    float2 p3 = float2(p.x * 1.55 - time * 0.042 + 9.8, p.y * 2.05 + 1.05);
    float w3 = fbm4(p3 + float2(1.9, 8.2));
    float mist3 = smoothstep(0.26, 0.78, fbm5(p3 * 1.18 + float2(w3 * 0.92, 0.0)));
    float bank3Mask = smoothstep(0.30, 0.84, uv.y);

    // Layer 4: Foreground sweeping low-ground mist tendrils
    float2 p4 = float2(p.x * 1.25 + time * 0.055 + 14.3, p.y * 1.70 + 2.1);
    float mist4 = smoothstep(0.34, 0.82, fbm4(p4));
    float bank4Mask = smoothstep(0.56, 1.0, uv.y);

    float3 mistBright = mix(float3(0.36, 0.48, 0.64), float3(0.94, 0.96, 0.98), isDay);
    float3 mistDeep = mix(float3(0.13, 0.20, 0.31), float3(0.60, 0.70, 0.79), isDay);
    float glowFactor = exp(-glowDist * 1.35) * 0.72 + 0.28;
    float3 mistColor = mix(mistDeep, mistBright, glowFactor);

    col = mix(col, mistColor, mist1 * 0.36);
    col = mix(col, mix(mistDeep, mix(mistBright, diffusedLight, 0.26), mist2Crest), mist2 * bank2Mask * 0.48);
    col = mix(col, mistColor, mist3 * bank3Mask * 0.44);
    col = mix(col, mistBright, mist4 * bank4Mask * 0.30);

    col += oledDither(fragCoord);
    return half4(clamp(col, 0.0, 1.0), 1.0);
}
"""
