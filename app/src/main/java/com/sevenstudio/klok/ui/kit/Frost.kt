package com.sevenstudio.klok.ui.kit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp

/** What lies behind the page, in screen coordinates, for panes of glass to blur. */
val LocalBackdrop = staticCompositionLocalOf<GraphicsLayer?> { null }

/** Lets [layer] show this content as well. */
fun Modifier.asBackdrop(layer: GraphicsLayer): Modifier = drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
}

/** Frosted glass: the backdrop seen out of focus, live. Clip before this. */
@Composable
fun Modifier.frosted(): Modifier {
    val backdrop = LocalBackdrop.current ?: return this
    val pane = rememberGraphicsLayer()
    var at by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { at = it.positionInRoot() }.drawBehind {
        val radius = 30.dp.toPx()
        pane.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
        pane.record { translate(-at.x, -at.y) { drawLayer(backdrop) } }
        drawLayer(pane)
    }
}
