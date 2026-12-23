package com.sevenstudio.klok.ui.kit

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A row that continues past the screen. It reaches out over the page's [margin] on both sides and
 * dissolves wherever there is more to see, so it never looks cut off.
 */
@Composable
fun SideScrollRow(margin: Dp, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val scroll = rememberScrollState()
    Row(
        modifier = modifier
            .layout { measurable, constraints ->
                val reach = margin.roundToPx()
                val wide = constraints.maxWidth + reach * 2
                val placeable = measurable.measure(constraints.copy(minWidth = wide, maxWidth = wide))
                layout(constraints.maxWidth, placeable.height) { placeable.place(-reach, 0) }
            }
            // Its own layer, so that the mask fades the cards and not the page behind them.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val fade = 72.dp.toPx()
                // Eases in over the first stretch of scrolling instead of appearing at once.
                val before = (scroll.value / fade).coerceIn(0f, 1f)
                val after = ((scroll.maxValue - scroll.value) / fade).coerceIn(0f, 1f)
                drawRect(
                    Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 1f - before), Color.Black), endX = fade),
                    blendMode = BlendMode.DstIn,
                )
                drawRect(
                    Brush.horizontalGradient(
                        listOf(Color.Black, Color.Black.copy(alpha = 1f - after)), startX = size.width - fade, endX = size.width,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
            .horizontalScroll(scroll)
            .padding(horizontal = margin)
            .height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}
