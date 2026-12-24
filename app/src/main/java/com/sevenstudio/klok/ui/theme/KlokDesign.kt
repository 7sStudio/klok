package com.sevenstudio.klok.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.sevenstudio.klok.R

/**
 * Klok's own palette. Two moments of one day: the blue hour, and a hazy morning. The sun is the
 * only bright colour and always means "this will ring" or "this is the thing to press".
 */
@Immutable
data class KlokColors(
    val isDark: Boolean,
    /** The page itself. */
    val ground: Color,
    /** Something you can press or type in. */
    val raised: Color,
    val line: Color,
    val ink: Color,
    val dim: Color,
    val sun: Color,
    val onSun: Color,
    val alert: Color,
    val onAlert: Color,
    /** Whether [ground] is that of a landscape, which changes with the sky; see Modifier.pageTint. */
    val isLandscape: Boolean = false,
)

val NightColors = KlokColors(
    isDark = true,
    ground = Color(0xFF15203A),
    raised = Color(0xFF213052),
    line = Color(0xFF34466F),
    ink = Color(0xFFF5F1E6),
    dim = Color(0xFFA9B6D0),
    sun = Color(0xFFFFC44D),
    onSun = Color(0xFF17213A),
    alert = Color(0xFFFF9A80),
    onAlert = Color(0xFF3B0F06),
)

val MorningColors = KlokColors(
    isDark = false,
    ground = Color(0xFFDDE6ED),
    raised = Color(0xFFF1F5F8),
    line = Color(0xFFB9C8D4),
    ink = Color(0xFF16233D),
    dim = Color(0xFF4D5E78),
    sun = Color(0xFFFFC23D),
    onSun = Color(0xFF17213A),
    alert = Color(0xFFA9341C),
    onAlert = Color(0xFFFFFFFF),
)

/**
 * The page under a landscape. It is made of the landscape's own colour, so there is no seam to hide,
 * and it is always deep enough for light letters.
 */
fun landscapeColors(floor: Color) = NightColors.copy(
    ground = floor,
    raised = raisedFrom(floor),
    line = lerp(floor, Color.White, 0.26f),
    dim = Color.White.copy(alpha = 0.70f),
    isLandscape = true,
)

/** The same colour with a [share] of its strength, whatever that is already. */
fun Color.fainter(share: Float) = copy(alpha = alpha * share)

fun raisedFrom(floor: Color) = lerp(floor, Color.White, 0.13f)

val LocalKlokColors = staticCompositionLocalOf { NightColors }

/**
 * Google Sans Flex, the Pixel typeface. Figures and titles use its fully rounded cut, which echoes
 * the sun; running text uses the plain one.
 */
@OptIn(ExperimentalTextApi::class)
private fun googleSans(roundness: Float) = FontFamily(
    listOf(400, 500, 600, 700).map { weight ->
        Font(
            resId = R.font.google_sans_flex,
            weight = FontWeight(weight),
            variationSettings = FontVariation.Settings(
                FontVariation.weight(weight),
                FontVariation.Setting("ROND", roundness),
            ),
        )
    },
)

val TextFamily = googleSans(roundness = 0f)
val FigureFamily = googleSans(roundness = 100f)

private fun text(size: Int, line: Int, weight: Int, family: FontFamily = TextFamily, figures: String? = null) = TextStyle(
    fontFamily = family,
    fontWeight = FontWeight(weight),
    fontSize = size.sp,
    lineHeight = line.sp,
    fontFeatureSettings = figures,
)

object KlokType {
    val page = text(32, 38, 700, FigureFamily)
    val heading = text(23, 28, 600, FigureFamily)
    val body = text(17, 24, 500)
    val label = text(16, 21, 600)
    val note = text(15, 20, 400)

    /** Hours and minutes in a timetable: fixed-width figures so columns line up. */
    val hour = text(32, 38, 700, FigureFamily, "tnum")
    val minute = text(32, 38, 500, FigureFamily, "tnum")
    val time = text(38, 44, 600, FigureFamily, "tnum")
    val clock = text(118, 124, 700, FigureFamily, "tnum")
}

object Klok {
    val colors: KlokColors
        @Composable get() = LocalKlokColors.current
    val type = KlokType
}
