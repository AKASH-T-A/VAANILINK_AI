package com.vaanilink.ai.ui.components

import android.content.Context
import android.os.PowerManager
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.math.*

@Composable
fun ActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    val touches = remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    val scale = animateFloatAsState(
        if (pressed) .96f else 1f,
        if (pressed) tween(80) else spring(dampingRatio = .66f, stiffness = 460f),
        label = "Button pressure"
    )
    Button(onClick = onClick, enabled = enabled, interactionSource = touches,
        modifier = modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value },
        shape = MaterialTheme.shapes.medium, colors = colors, contentPadding = contentPadding,
        content = content)
}

@Composable
fun Modifier.arrive(delay: Int = 0, key: Any? = Unit): Modifier {
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(progress) { progress.animateTo(1f, tween(340, delay, LinearOutSlowInEasing)) }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 13.dp.toPx()
    }
}

// Keep the animation clock out of composition. Only the drawing layers read its value.
@Composable
fun motionPhase(period: Int): State<Float> {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(Context.POWER_SERVICE) as? PowerManager }
    if (lifecycle != Lifecycle.State.RESUMED || power?.isPowerSaveMode == true) {
        return remember { mutableFloatStateOf(0f) }
    }
    return rememberInfiniteTransition(label = "Signal").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(period, easing = LinearEasing)),
        label = "Signal phase"
    )
}

@Composable
fun SearchWave() {
    val phase = motionPhase(1650)
    val ink = LocalContentColor.current
    Canvas(Modifier.fillMaxWidth().height(32.dp)) {
        val step = size.width / 40
        for (index in 0 until 40) {
            val x = (index + .5f) * step
            val wave = (.5 + .5 * cos(2 * PI * (index / 40f - phase.value))).pow(4).toFloat()
            val h = size.height * (.07f + .37f * wave * (.75f + .25f * cos(index * 1.6f)))
            drawLine(ink.copy(alpha = .24f + .76f * wave), Offset(x, center.y - h), Offset(x, center.y + h),
                strokeWidth = min(step * .45f, 3.dp.toPx()), cap = StrokeCap.Round)
        }
    }
}
