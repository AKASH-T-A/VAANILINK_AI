package com.vaanilink.ai.ui.components

import android.app.ActivityManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.*

/** Decorative brand mark. It never represents a microphone or a device reading. */
@Composable
fun SignalOrb(modifier: Modifier = Modifier, connected: Boolean = false, chat: Boolean = false) {
    val time = LocalAmbientTime.current
    val context = LocalContext.current
    val compact = remember { context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true }
    val strands = if (compact || chat) 10 else 22
    val points = if (compact) 48 else 96
    val unit = remember(points) { Array(points) {
        val a = 2.0 * PI * it / points
        Offset(cos(a).toFloat(), sin(a).toFloat())
    } }
    val curve = remember { Path() }
    val silk = remember {
        Brush.sweepGradient(listOf(Color(0xFFF7FBFF), Color(0xFF84ACDF), Color(0xFF3566A3),
            Color(0xFFFFFFFF), Color(0xFF567EAE), Color(0xFFACD0FF), Color(0xFFF7FBFF)))
    }
    val aura = remember { Brush.radialGradient(
        0f to Color(0xFF050C15), .43f to Color(0xFF0B1D37), .60f to Color(0xAA315988),
        .72f to Color(0x48305B90), .97f to Color(0x00305B90), 1f to Color(0x00305B90)
    ) }
    val amplitudes = remember { floatArrayOf(.15f,.33f,.61f,.92f,.49f,.73f,.34f,.18f,.10f) }
    val stroke = remember { Stroke(1.45f) }
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { }) {
            val t = time.value
            val radius = size.minDimension * .34f
            val pulse = sin(t * 1.65f)
            val core = radius * (1f + pulse * .022f)
            drawRect(aura)
            drawCircle(Color(0xFF112849), core * .82f)
            drawCircle(Color(0xFF030912), core * .69f)
            for (j in 0..strands) {
                val v = j.toFloat() / strands
                val phase = v * 4.5f + t * .72f
                val a = .105f * cos(phase)
                val b = .105f * sin(phase)
                val c = .082f * cos(t * .51f - v * 3f)
                val d = .082f * sin(t * .51f - v * 3f)
                curve.rewind()
                for (i in unit.indices) {
                    val p = unit[i]
                    val q = unit[(3*i) % points]
                    val z = unit[(2*i) % points]
                    val r = core * (.85f + .28f*v + a*q.y + b*q.x + c*z.y + d*z.x)
                    val x = center.x + p.x*r
                    val y = center.y + p.y*r
                    if (i == 0) curve.moveTo(x,y) else curve.lineTo(x,y)
                }
                curve.close()
                if (j == 0 || j == strands) {
                    drawPath(curve, silk, alpha = .13f, style = Stroke(radius * .095f))
                    drawPath(curve, silk, alpha = .98f, style = Stroke(radius * .016f))
                } else drawPath(curve, silk, alpha = .40f + .28f * sin(v * PI.toFloat()), style = stroke)
            }
            if (!chat) {
                amplitudes.forEachIndexed { i, height ->
                    val x = center.x + (i - 4) * radius * .113f
                    val y = height * radius * (.37f + .075f * sin(i * 1.4f + t * if (connected) 4f else 2f))
                    drawLine(if (connected) Color(0xFFBDDFFF) else Color.White,
                        Offset(x,center.y-y), Offset(x,center.y+y), radius * .063f, StrokeCap.Round)
                }
            }
        }
        if (chat) Icon(Icons.Rounded.Forum, null, tint = Color.White, modifier = Modifier.size(34.dp))
    }
}
