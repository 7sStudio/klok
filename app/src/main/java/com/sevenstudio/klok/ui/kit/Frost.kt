package com.sevenstudio.klok.ui.kit

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.sevenstudio.klok.ui.theme.Klok
import kotlin.math.roundToInt

/** What lies behind the page, already out of focus, for panes of glass to show their part of. */
@Stable
class Backdrop {
    var picture by mutableStateOf<ImageBitmap?>(null)

    /** Size of what [picture] shows, in pixels of the screen. */
    var size by mutableStateOf(IntSize.Zero)

    /** How far that has moved up. Read while drawing. */
    var shift: () -> Float = { 0f }

    /** What lies between the picture and the page, as a colour with its strength. Read while drawing. */
    var shade: () -> Color = { Color.Transparent }

    /** The colour of the page itself, which glides along with the landscape. Read while drawing. */
    var floor: (() -> Color)? = null
}

val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * Frosted glass. Blurring what is behind every pane on every frame is what makes such pages stutter;
 * here the blur exists once, and a pane only draws a piece of it. Clip before this.
 */
@Composable
fun Modifier.frosted(): Modifier {
    val backdrop = LocalBackdrop.current ?: return this
    var at by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { at = it.positionInRoot() }.drawBehind {
        val picture = backdrop.picture ?: return@drawBehind
        drawImage(
            image = picture,
            dstOffset = IntOffset(-at.x.roundToInt(), (-at.y - backdrop.shift()).roundToInt()),
            dstSize = backdrop.size,
            filterQuality = FilterQuality.High,
        )
        drawRect(backdrop.shade())
    }
}

/**
 * A fill made of the page's own colour. On the landscape that glides along with the sky, without
 * composing anything anew; elsewhere it is [still]. Clip before this.
 */
@Composable
fun Modifier.pageTint(still: Color, tint: (floor: Color) -> Color): Modifier {
    val floor = LocalBackdrop.current?.floor?.takeIf { Klok.colors.isLandscape } ?: return background(still)
    return drawBehind { drawRect(tint(floor())) }
}
