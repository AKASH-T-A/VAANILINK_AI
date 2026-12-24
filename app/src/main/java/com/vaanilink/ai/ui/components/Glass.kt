package com.vaanilink.ai.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

// All light is confined to the panel. No screen-sized textures or scroll tracking.
@Composable
fun Modifier.glass(shape: Shape = RoundedCornerShape(24.dp)): Modifier {
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    val rim = remember(dark) {
        val edge = if (dark) Color.White else Color.Black
        Brush.linearGradient(
            0f to edge.copy(alpha = if (dark) .72f else .24f),
            .28f to edge.copy(alpha = .12f),
            .58f to edge.copy(alpha = if (dark) .35f else .17f),
            .76f to edge.copy(alpha = .10f),
            1f to edge.copy(alpha = if (dark) .54f else .24f)
        )
    }
    return clip(shape).drawWithCache {
        val white = Color.White
        val tint = if (dark) white else Color.Black
        val pane = Brush.linearGradient(
            0f to tint.copy(alpha = .15f),
            .36f to tint.copy(alpha = .074f),
            .72f to tint.copy(alpha = .042f),
            1f to tint.copy(alpha = .105f)
        )
        // A soft diagonal reflection and a narrow glint along the inner top edge.
        val reflection = Brush.linearGradient(
            0f to white.copy(alpha = 0f),
            .25f to white.copy(alpha = if (dark) .025f else .28f),
            .42f to white.copy(alpha = if (dark) .09f else .54f),
            .46f to white.copy(alpha = if (dark) .039f else .24f),
            .61f to white.copy(alpha = 0f),
            1f to white.copy(alpha = 0f),
            start = Offset.Zero, end = Offset(size.width * .86f, size.height * .64f)
        )
        val glint = Brush.verticalGradient(
            listOf(white.copy(alpha = if (dark) .12f else .55f), white.copy(alpha = 0f)),
            endY = minOf(size.height * .24f, 15.dp.toPx())
        )
        val reflectionAtBase = Brush.radialGradient(
            listOf(white.copy(alpha = if (dark) .13f else .6f), white.copy(alpha = 0f)),
            center = Offset(size.width * .88f, size.height * 1.22f),
            radius = minOf(size.width * .56f, size.height * .95f)
        )
        onDrawBehind {
            drawRect(pane)
            drawRect(reflection)
            drawRect(glint)
            drawRect(reflectionAtBase)
        }
    }.border(1.dp, rim, shape)
}
