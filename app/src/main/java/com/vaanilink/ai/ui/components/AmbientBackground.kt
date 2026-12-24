package com.vaanilink.ai.ui.components

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.vaanilink.ai.ui.navigation.Screen
import com.vaanilink.ai.ui.theme.SilverBlue
import com.vaanilink.ai.ui.theme.OceanBlue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// Share the phase, not the animation loop, with the connection illustration.
// Read the State only from draw blocks to keep navigation and lists out of the frame loop.
internal val LocalAmbientTime = staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(0f) }

@Composable
private fun powerSaving(): Boolean {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var saving by remember { mutableStateOf(power?.isPowerSaveMode == true) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                saving = power?.isPowerSaveMode == true
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return saving
}

@Composable
fun AmbientBackground(route: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lowRam = remember(context) { context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true }
    val saving = powerSaving()
    val time = remember { mutableFloatStateOf(0f) }
    val interval = when {
        lowRam -> 80L
        route == Screen.Settings.route -> 64L
        route == Screen.Discovery.route -> 50L
        else -> 33L
    }
    LaunchedEffect(lifecycle, saving, interval) {
        if (saving) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val motion = coroutineContext[MotionDurationScale]
            snapshotFlow { motion?.scaleFactor ?: 1f }.collectLatest { scale ->
                if (scale <= 0f) return@collectLatest
                var last = SystemClock.uptimeMillis()
                while (isActive) {
                    delay(interval)
                    val now = SystemClock.uptimeMillis()
                    time.floatValue += (now - last).coerceAtMost(120L) / (1000f * scale.coerceAtLeast(.5f))
                    last = now
                }
            }
        }
    }
    CompositionLocalProvider(LocalAmbientTime provides time) {
        Box(modifier.fillMaxSize()) {
            AmbientField(route, lowRam || saving)
            content()
        }
    }
}

private class Dust(random: Random) {
    val x = random.nextFloat()
    val y = random.nextFloat()
    val depth = random.nextFloat()
    val phase = random.nextFloat() * 6.283f
    val speed = .003f + depth * .009f
    val color = when (random.nextInt(3)) {
        0 -> OceanBlue
        1 -> SilverBlue
        else -> Color(0xFFF4F8FF)
    }
}

@Composable
private fun AmbientField(route: String, compact: Boolean) {
    val time = LocalAmbientTime.current
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    val field = remember(compact) {
        val random = Random(74)
        Array(if (compact) 14 else 40) { Dust(random) }
    }
    val strength = animateFloatAsState(when (route) {
        Screen.Dashboard.route -> 1f
        Screen.Messaging.route -> .8f
        Screen.Discovery.route -> .58f
        else -> .38f
    }, tween(650), label = "Ambient intensity")
    val trails = animateFloatAsState(when (route) {
        Screen.Dashboard.route, Screen.Messaging.route -> 1f
        Screen.Discovery.route -> .18f
        else -> 0f
    }, tween(650), label = "Trail brightness")
    val chat = animateFloatAsState(if (route == Screen.Messaging.route) 1f else 0f,
        tween(800), label = "Conversation light")
    val path = remember { Path() }
    val ribbon = remember {
        Brush.horizontalGradient(0f to OceanBlue, .36f to Color(0xFFC4D9F6),
            .68f to Color(0xFF4573A2), 1f to SilverBlue)
    }
    val chatRibbon = remember {
        Brush.horizontalGradient(0f to OceanBlue, .25f to OceanBlue.copy(alpha = .35f),
            .55f to Color(0x40315780), .8f to SilverBlue.copy(alpha = .5f), 1f to SilverBlue)
    }
    val navyHalo = remember { halo(OceanBlue) }
    val silverHalo = remember { halo(Color(0xFF2D5993)) }
    val hair = remember { Stroke(width = 1.1f) }
    val density = LocalDensity.current
    val strokes = remember(density) {
        with(density) { listOf(Stroke(14.dp.toPx()), Stroke(4.dp.toPx()), Stroke(1.dp.toPx())) }
    }
    Canvas(Modifier.fillMaxSize().graphicsLayer { clip = true }) {
        val t = time.value
        val w = size.width
        val h = size.height
        val amount = strength.value * if (dark) 1f else .30f
        val sway = sin(t * .23f)
        val tide = cos(t * .18f)
        glow(navyHalo, w * (.06f + .17f * sway), h * (.15f + .09f * tide), w * .83f, amount * .46f)
        glow(silverHalo, w * (.95f + .11f * tide), h * (.5f + .2f * sway), w * .74f, amount * .39f)
        if (!compact) glow(navyHalo, w * (.45f + .3f * tide), h * .96f, w * .71f, amount * .23f)

        if (trails.value > .001f) {
            val opacity = amount * trails.value
            val base = h * (.234f + .045f * tide + chat.value * .53f)
            val waveBrush = if (chat.value > .5f) chatRibbon else ribbon
            val count = if (compact) 3 else 10
            for (i in 0 until count) {
                val fraction = i.toFloat() / count
                val phase = t * .34f + fraction * 1.5f
                val y = base + h * fraction * .052f
                path.rewind()
                path.moveTo(-.08f * w, y + h * (.12f + .08f * sin(phase)))
                path.cubicTo(w * .3f, y - h * (.29f + .085f * cos(phase)),
                    w * .57f, y + h * (.32f + .10f * sin(phase)),
                    w * 1.08f, y - h * (.12f + .14f * cos(phase)))
                if (i == 0) {
                    if (!compact) drawPath(path, waveBrush, alpha = opacity * .045f, style = strokes[0])
                    drawPath(path, waveBrush, alpha = opacity * .10f, style = strokes[1])
                    drawPath(path, waveBrush, alpha = opacity * .56f, style = strokes[2])
                } else drawPath(path, waveBrush, alpha = opacity * (.33f - fraction * .22f), style = hair)
            }
        }
        for (p in field) {
            val y = p.y - t * p.speed
            val v = y - kotlin.math.floor(y)
            val position = Offset(w * p.x + 13.dp.toPx() * sin(t * .22f + p.phase), h * v)
            val radius = (.55f + 1.05f * p.depth).dp.toPx()
            val opacity = amount * (.35f + .50f * p.depth) * (.78f + .22f * sin(t * .7f + p.phase)) *
                (minOf(v, 1f - v) * 12).coerceIn(0f, 1f)
            if (!compact && p.depth > .58f) drawCircle(p.color, radius * 3, position, alpha = opacity * .14f)
            drawCircle(p.color, radius, position, alpha = opacity)
        }
    }
}

// Unit gradients are reused while their transforms drift.
private fun halo(tone: Color) = Brush.radialGradient(
    listOf(tone, tone.copy(alpha = .44f), tone.copy(alpha = 0f)), Offset.Zero, 1f
)

private fun DrawScope.glow(brush: Brush, x: Float, y: Float, radius: Float, opacity: Float) {
    translate(x, y) {
        drawContext.canvas.save()
        drawContext.canvas.scale(radius, radius)
        drawCircle(brush, radius = 1f, center = Offset.Zero, alpha = opacity)
        drawContext.canvas.restore()
    }
}
