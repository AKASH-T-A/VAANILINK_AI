package com.vaanilink.ai.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vaanilink.ai.ui.theme.RoyalBlueBright
import com.vaanilink.ai.ui.theme.VioletBright

@Composable
fun VaaniLinkLogo(
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
    animated: Boolean = true
) {
    val transition = rememberInfiniteTransition(label = "vaani_logo_pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val scale = if (animated) pulse else 1f

    Canvas(modifier = modifier.size(size)) {
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val radius = this.size.minDimension / 2f

        val ringBrush = Brush.linearGradient(
            colors = listOf(RoyalBlueBright, VioletBright)
        )

        // Outer wireless ripple
        drawCircle(
            brush = ringBrush,
            radius = radius * 0.92f * scale,
            center = center,
            alpha = 0.22f,
            style = Stroke(width = radius * 0.08f)
        )

        // Mid link ring
        drawCircle(
            brush = ringBrush,
            radius = radius * 0.68f,
            center = center,
            alpha = 0.7f,
            style = Stroke(width = radius * 0.10f)
        )

        // Inner filled core
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(VioletBright, RoyalBlueBright),
                center = center,
                radius = radius * 0.44f
            ),
            radius = radius * 0.42f,
            center = center
        )

        // Dual peer nodes linked across the core
        val leftNode = Offset(center.x - radius * 0.22f, center.y - radius * 0.08f)
        val rightNode = Offset(center.x + radius * 0.22f, center.y - radius * 0.08f)
        val bottomNode = Offset(center.x, center.y + radius * 0.20f)

        drawLine(
            color = Color.White,
            start = leftNode,
            end = bottomNode,
            strokeWidth = radius * 0.08f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color.White,
            start = rightNode,
            end = bottomNode,
            strokeWidth = radius * 0.08f,
            cap = StrokeCap.Round
        )
        drawCircle(color = Color.White, radius = radius * 0.085f, center = leftNode)
        drawCircle(color = Color.White, radius = radius * 0.085f, center = rightNode)
        drawCircle(color = Color.White, radius = radius * 0.095f, center = bottomNode)
    }
}
