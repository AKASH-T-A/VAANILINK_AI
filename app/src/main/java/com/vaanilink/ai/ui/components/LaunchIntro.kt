package com.vaanilink.ai.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vaanilink.ai.R
import kotlin.math.sin

private fun Float.segment(start: Float, end: Float): Float =
    ((this - start) / (end - start)).coerceIn(0f, 1f)

/** Continue from the centered system icon. No timer keeps the user waiting at zero motion scale. */
@Composable
fun LaunchIntro(onFinished: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val finish by rememberUpdatedState(onFinished)
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(1480, easing = LinearEasing))
        finish()
    }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = 1f - FastOutSlowInEasing.transform(progress.value.segment(.78f, 1f)) }
            .background(Color.Black)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(216.dp).graphicsLayer {
            val t = progress.value
            val rise = FastOutSlowInEasing.transform(t.segment(.04f, .47f))
            translationY = -34.dp.toPx() * rise
            val pulse = sin(t.segment(.03f, .43f) * Math.PI).toFloat()
            scaleX = 1f + .055f * pulse - .08f * rise
            scaleY = scaleX
        }) {
            Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
            Canvas(Modifier.matchParentSize()) {
                val unit = size.width / 108f
                val source = Offset(66f * unit, 44.2f * unit)
                repeat(2) { index ->
                    val start = index * .14f
                    val p = progress.value.segment(start, start + .55f)
                    if (p > 0f && p < 1f) {
                        drawCircle(
                            color = Color.White,
                            center = source,
                            radius = unit * (6f + 36f * p),
                            alpha = .65f * (1f - p),
                            style = Stroke(unit * (1.1f - .6f * p))
                        )
                    }
                }
            }
        }
        Text(
            "VaaniLink AI",
            modifier = Modifier.graphicsLayer {
                val t = progress.value
                val appear = FastOutSlowInEasing.transform(t.segment(.12f, .39f))
                translationY = (55.dp + 13.dp * (1f - appear)).toPx()
                alpha = appear
            },
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-.8).sp,
            color = Color.White
        )
    }
}
