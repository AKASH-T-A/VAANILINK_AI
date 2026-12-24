package com.vaanilink.ai.ui.components

import androidx.compose.animation.core.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.dp

/** Preserve text semantics and layout while the heading settles. */
fun Modifier.reveal(distance: Int = 10) = composed {
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) { entrance.animateTo(1f, tween(360, easing = LinearOutSlowInEasing)) }
    graphicsLayer {
        alpha = .45f + .55f * entrance.value
        translationY = distance.dp.toPx() * (1f - entrance.value)
    }
}

/** Observe gestures without consuming taps, scrolling or Material ripple events. */
fun Modifier.respondToPointer(card: Boolean = false) = composed {
    var pressed by remember { mutableStateOf(false) }
    var hovering by remember { mutableStateOf(false) }
    var position by remember { mutableStateOf(Offset(.5f, .5f)) }
    val scale = animateFloatAsState(
        when {
            pressed -> if (card) .99f else .95f
            hovering -> if (card) 1.008f else 1.025f
            else -> 1f
        }, spring(dampingRatio = .72f, stiffness = 620f), label = "Press and hover"
    )
    val light = animateFloatAsState(if (hovering || pressed) 1f else 0f, tween(160), label = "Pointer light")
    val tilt = animateFloatAsState(if (card && hovering) 1f else 0f, tween(180), label = "Card tilt")
    pointerInput(Unit) {
        try {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val change = event.changes.firstOrNull() ?: continue
                    val point = change.position
                    val inside = point.x in 0f..size.width.toFloat() && point.y in 0f..size.height.toFloat()
                    hovering = inside && change.type == PointerType.Mouse && event.type != PointerEventType.Exit
                    pressed = inside && change.pressed &&
                        (event.type == PointerEventType.Press || (pressed && !change.isConsumed))
                    if (card && (hovering || pressed)) {
                        position = Offset(point.x / size.width.coerceAtLeast(1), point.y / size.height.coerceAtLeast(1))
                    }
                }
            }
        } finally {
            pressed = false
            hovering = false
        }
    }.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
        rotationX = (.5f - position.y) * 4f * tilt.value
        rotationY = (position.x - .5f) * 4f * tilt.value
        cameraDistance = 20f * density
    }.drawWithContent {
        drawContent()
        if (card && light.value > 0f) {
            drawRoundRect(Brush.radialGradient(
                listOf(Color(0xFFADC9EC).copy(alpha = .16f * light.value), Color.Transparent),
                center = Offset(position.x * size.width, position.y * size.height),
                radius = 110.dp.toPx()
            ), cornerRadius = androidx.compose.ui.geometry.CornerRadius(20.dp.toPx()))
        }
    }
}
