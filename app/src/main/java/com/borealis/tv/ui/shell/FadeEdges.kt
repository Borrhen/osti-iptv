package com.borealis.tv.ui.shell

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A scrolling list that melts away at its top and bottom edges instead of being cut by a hard line: whatever scrolls past the edge fades out,
 * so no tile or row is ever seen sliced in half. Put it on the list itself (the list should reach the foot of the screen).
 */
fun Modifier.fadeEdges(top: Dp = 10.dp, bottom: Dp = 36.dp): Modifier =
    this.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val t = top.toPx(); val b = bottom.toPx()
        if (t > 0f) drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = t), Offset.Zero, Size(size.width, t), blendMode = BlendMode.DstIn)
        if (b > 0f) drawRect(Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = size.height - b, endY = size.height), Offset(0f, size.height - b), Size(size.width, b), blendMode = BlendMode.DstIn)
    }

/** Cards leaving a line melt away instead of being cut; a side fades only when there is more beyond it. */
fun androidx.compose.ui.Modifier.fadeSides(state: androidx.compose.foundation.lazy.LazyListState, width: androidx.compose.ui.unit.Dp): androidx.compose.ui.Modifier =
    this.then(
        androidx.compose.ui.Modifier
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val w = (width.toPx() / size.width).coerceIn(0f, 0.45f)
                val clear = androidx.compose.ui.graphics.Color.Transparent
                val full = androidx.compose.ui.graphics.Color.Black
                drawRect(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(
                        0f to if (state.canScrollBackward) clear else full, w to full, 1f - w to full, 1f to if (state.canScrollForward) clear else full,
                    ),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                )
            },
    )
