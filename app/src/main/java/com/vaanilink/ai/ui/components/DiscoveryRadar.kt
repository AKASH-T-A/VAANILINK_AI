package com.vaanilink.ai.ui.components

import android.app.ActivityManager
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.vaanilink.ai.domain.model.DiscoveredDevice
import com.vaanilink.ai.domain.model.TransportType
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.*

private val phosphor = Color(0xFFF4F9FF)
internal val bluetoothMarker = Color(0xFF86BBFF)
internal val wifiMarker = phosphor
private const val cycleMs = 6000f
private const val trail = .35f

private data class Contact(val unit: Offset, val bluetooth: Boolean, val appeared: Long)

// Stable symbolic slots only. Neither discovery API supplies a physical bearing.
private fun contact(id: String, bluetooth: Boolean, born: Long): Contact {
    val hash = id.hashCode() * -1640531527
    val angle = (hash ushr 16) * (2 * PI / 65536)
    val distance = .24f + .64f * (hash and 65535) / 65535f
    return Contact(Offset(cos(angle).toFloat(), sin(angle).toFloat()) * distance, bluetooth, born)
}

/** Native Canvas interpretation of https://reactbits.dev/backgrounds/radar.
 * Static geometry is separate from the sweep. Only the draw pass reads frame time.
 */
@Composable
fun DiscoveryRadar(devices: List<DiscoveredDevice>, scanning: Boolean, session: Int) {
    val context = LocalContext.current
    val economical = remember(context, session) {
        context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true ||
            context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
    }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val visible = lifecycle == Lifecycle.State.RESUMED
    val clock = remember(session) { mutableLongStateOf(0L) }
    val contacts = devices.map { device ->
        val id = device.transport.name + "/" + device.address
        key(session, id) {
            remember { contact(id, device.transport == TransportType.BLUETOOTH_CLASSIC, clock.longValue) }
        }
    }
    LaunchedEffect(scanning, visible, session, economical) {
        if (!scanning || !visible) return@LaunchedEffect
        val motion = coroutineContext[MotionDurationScale]
        var last = SystemClock.uptimeMillis()
        while (isActive) {
            val scale = motion?.scaleFactor ?: 1f
            if (scale <= 0f) {
                clock.longValue = 0
                break
            }
            delay(if (economical) 64L else 32L)
            val now = SystemClock.uptimeMillis()
            clock.longValue += ((now - last) / scale).toLong()
            last = now
        }
    }
    val beam = remember {
        // Sample exponential phosphor decay once, outside the frame loop.
        Brush.sweepGradient(*(0..32).map { i ->
            val t = i / 32f
            t to phosphor.copy(alpha = .5f * exp((t - 1f) * 2f * PI.toFloat() / trail))
        }.toTypedArray())
    }
    BoxWithConstraints(Modifier.fillMaxWidth().height(224.dp), contentAlignment = Alignment.Center) {
        val diameter = minOf(maxWidth, maxHeight)
        val density = LocalDensity.current
        val pixels = with(density) { diameter.toPx() }
        if (pixels <= 0f) return@BoxWithConstraints
        val renderSize = min(pixels, if (economical) 380f else 640f)
        val zoom = pixels / renderSize
        Box(Modifier.size(with(density) { renderSize.toDp() }).graphicsLayer {
            scaleX = zoom
            scaleY = zoom
        }) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension * .45f
                val line = max(1f, r / 155)
                repeat(6) { ring ->
                    drawCircle(phosphor.copy(alpha = if (ring == 5) .60f else .19f),
                        r * (ring + 1) / 6, style = Stroke(line))
                }
                repeat(12) { i ->
                    rotate(30f * i) {
                        drawLine(phosphor.copy(alpha = .17f), center, center + Offset(r, 0f), line)
                    }
                }
                repeat(if (economical) 24 else 60) { i ->
                    rotate((if (economical) 15f else 6f) * i) {
                        drawLine(phosphor.copy(alpha = .52f), center + Offset(r * 1.02f, 0f),
                            center + Offset(r * 1.055f, 0f), line)
                    }
                }
            }
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension * .45f
                val line = max(1f, r / 120)
                val time = clock.longValue
                val moving = scanning && visible && time > 0
                if (moving) {
                    val wave = (time % 2800L) / 2800f
                    drawCircle(phosphor.copy(alpha = .42f * sin(PI.toFloat() * wave)), r * wave,
                        style = Stroke(line))
                }
                if (scanning) {
                    rotate((time % 6000L) / cycleMs * 360f - 90f) {
                        drawCircle(beam, r)
                        drawLine(phosphor.copy(alpha = .16f), center, center + Offset(r, 0f), line * 4)
                        drawLine(phosphor, center, center + Offset(r, 0f), line)
                    }
                }
                val pulse = if (moving) (time % 1500L) / 1500f else 0f
                drawCircle(phosphor.copy(alpha = .24f * (1f - pulse)), r * (.07f + pulse * .23f))
                drawCircle(phosphor, r * .029f)
                for (marker in contacts) {
                    val pos = center + marker.unit * r
                    val color = if (marker.bluetooth) bluetoothMarker else wifiMarker
                    val age = if (moving) ((time - marker.appeared) / 800f).coerceIn(0f, 1f) else 1f
                    val dot = r * .043f * min(1f, .35f + age * 3)
                    if (!economical) drawLine(color.copy(alpha = .26f), center, pos, line)
                    if (age < 1f) drawCircle(color.copy(alpha = 1f - age), dot + age * r * .15f,
                        pos, style = Stroke(line))
                    drawCircle(color.copy(alpha = .18f), dot * 2, pos)
                    if (marker.bluetooth) {
                        rotate(45f, pos) { drawRect(color, pos - Offset(dot, dot),
                            androidx.compose.ui.geometry.Size(2 * dot, 2 * dot)) }
                    } else drawCircle(color, dot, pos)
                }
            }
        }
    }
}
