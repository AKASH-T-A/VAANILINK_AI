package com.vaanilink.ai.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vaanilink.ai.domain.model.TransportConnectionState
import com.vaanilink.ai.domain.model.TransportEndpointState
import com.vaanilink.ai.domain.model.TransportType
import kotlin.math.*

/** Only the transport state controls visibility. The vertices have no device meaning. */
@Composable
fun ConnectionBackdrop(
    radios: List<TransportEndpointState>,
    onCancel: (TransportType) -> Unit
) {
    val attempts = radios.filter { it.connectionState == TransportConnectionState.CONNECTING }
    if (attempts.isEmpty()) return
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    val ink = MaterialTheme.colorScheme.onBackground
    Column(
        Modifier.fillMaxWidth().background(
            Brush.verticalGradient(listOf(
                MaterialTheme.colorScheme.background,
                if (dark) Color(0xFF0B0B0B) else Color(0xFFF2F2F2),
                MaterialTheme.colorScheme.background
            )), MaterialTheme.shapes.extraLarge
        ).padding(bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Wireframe(ink, Modifier.fillMaxWidth().heightIn(max = 320.dp).aspectRatio(1.22f))
        attempts.forEach { radio ->
            val bluetooth = radio.transport == TransportType.BLUETOOTH_CLASSIC
            val name = if (bluetooth) "Bluetooth" else "Wi-Fi Direct"
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (bluetooth) Icons.Rounded.Bluetooth else Icons.Rounded.Wifi, null)
                Spacer(Modifier.width(8.dp))
                Text("Connecting via $name", style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center)
            }
            Text(radio.statusMessage, Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            OutlinedButton(onClick = { onCancel(radio.transport) },
                modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp)) {
                Text(if (attempts.size == 1) "Cancel" else "Cancel $name")
            }
        }
    }
}

// A regular icosahedron viewed along a slightly tilted axis. Two opposing
// pentagons and the poles form 12 vertices joined by 30 equal-length edges.
private class WireMesh {
    private val xyz = FloatArray(36)
    val edges = IntArray(60)
    val points = Array(12) { Offset.Zero }
    val depth = FloatArray(12)

    init {
        val h = 1f / sqrt(5f)
        xyz[2] = 1f
        xyz[35] = -1f
        for (i in 0 until 10) {
            val angle = (i * 36f - 76f) * PI.toFloat() / 180f
            val start = 3 * (i + 1)
            xyz[start] = 2 * h * cos(angle)
            xyz[start + 1] = 2 * h * sin(angle)
            xyz[start + 2] = if (i % 2 == 0) h else -h
            val j = 6 * i
            edges[j] = i + 1
            edges[j + 1] = (i + 1) % 10 + 1
            edges[j + 2] = i + 1
            edges[j + 3] = (i + 2) % 10 + 1
            edges[j + 4] = i + 1
            edges[j + 5] = if (i % 2 == 0) 0 else 11
        }
    }

    fun project(turn: Float, origin: Offset, radius: Float) {
        val a = turn * 2f * PI.toFloat()
        val yaw = a - .23f
        val pitch = .18f + .40f * sin(a)
        val cy = cos(yaw)
        val sy = sin(yaw)
        val cp = cos(pitch)
        val sp = sin(pitch)
        for (i in points.indices) {
            val x = xyz[3 * i]
            val y = xyz[3 * i + 1]
            val z = xyz[3 * i + 2]
            val rx = cy * x + sy * z
            val rz = cy * z - sy * x
            val ry = cp * y - sp * rz
            val distance = sp * y + cp * rz
            val scale = radius / (1f - distance * .13f)
            points[i] = Offset(origin.x + rx * scale, origin.y + ry * scale)
            depth[i] = .5f + distance * .5f
        }
    }
}

@Composable
private fun Wireframe(ink: Color, modifier: Modifier) {
    val turn = motionPhase(15500)
    val mesh = remember { WireMesh() }
    val glow = remember(ink) {
        Brush.radialGradient(
            0f to ink.copy(alpha = .95f),
            .09f to ink.copy(alpha = .6f),
            .19f to ink.copy(alpha = .17f),
            .47f to ink.copy(alpha = .046f),
            1f to ink.copy(alpha = 0f)
        )
    }
    Canvas(modifier) {
        val radius = size.minDimension * .37f
        mesh.project(turn.value, center, radius)
        for (i in mesh.edges.indices step 2) {
            val a = mesh.edges[i]
            val b = mesh.edges[i + 1]
            val power = (mesh.depth[a] + mesh.depth[b]) * .5f
            val from = mesh.points[a]
            val to = mesh.points[b]
            drawLine(ink, from, to, 4.dp.toPx(), StrokeCap.Round, alpha = .012f + .018f * power)
            drawLine(ink, from, to, 1.9.dp.toPx(), StrokeCap.Round, alpha = .025f + .05f * power)
            drawLine(ink, from, to, .8.dp.toPx(), StrokeCap.Round, alpha = .065f + .21f * power)
        }
        for (i in mesh.points.indices) {
            val point = mesh.points[i]
            val power = mesh.depth[i]
            val halo = radius * .17f
            // Give the gradient local bounds so it stays centered on each vertex.
            inset(point.x - halo, point.y - halo, size.width - point.x - halo, size.height - point.y - halo) {
                drawRect(glow, alpha = .58f + .42f * power)
            }
            drawCircle(ink, radius * (.009f + .006f * power), point, alpha = .58f + .42f * power)
        }
    }
}
