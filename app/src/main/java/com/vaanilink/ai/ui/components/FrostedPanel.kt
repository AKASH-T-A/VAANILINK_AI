package com.vaanilink.ai.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import kotlin.math.exp
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import kotlin.random.Random

// Share a single seeded grain tile. It stays still during recomposition and scrolling.
private val grain by lazy {
    val side = 192
    val random = Random(723)
    val pixels = IntArray(side * side) {
        val level = random.nextInt(256)
        android.graphics.Color.rgb(level, level, level)
    }
    val tile = Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888).asImageBitmap()
    ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
}

enum class FrostLight { Soft, Feature, Corner }

// Combine the diffuse highlights before drawing. Only two small maps are needed,
// even when several panels are scrolling or changing theme at the same time.
private val featureHaze by lazy { lightMap(true) }
private val cornerHaze by lazy { lightMap(false) }

private fun lightMap(feature: Boolean): ImageBitmap {
    val side = 144
    val pixels = IntArray(side * side)
    for (index in pixels.indices) {
        val x = (index % side + .5f) / side
        val y = (index / side + .5f) / side
        fun glow(cx: Float, cy: Float, radius: Float): Float {
            val dx = (x - cx) / radius
            val dy = (y - cy) / radius
            return exp(-3.5f * (dx * dx + dy * dy))
        }
        val cx = if (feature) .94f else 1.035f
        val cy = if (feature) .33f else .94f
        val sky = glow(cx - .06f, cy, .30f)
        val pearl = glow(cx, cy + .02f, .17f)
        val warm = glow(cx + .07f, cy + .09f, .22f)
        val top = if (feature) glow(.68f, -.045f, .19f) else 0f
        val rim = glow(-.04f, .85f, .16f)
        val weight = sky + pearl + warm + top + rim
        if (weight < .002f) continue
        val alpha = (255f * (.81f * sky + .7f * pearl + .68f * warm + .65f * top + .5f * rim))
            .roundToInt().coerceAtMost(255)
        val cool = (sky + top + rim) / weight
        val gold = warm / weight
        pixels[index] = android.graphics.Color.argb(alpha,
            (251 - 61 * cool).toInt(), (249 - 29 * cool - 23 * gold).toInt(),
            (255 - 91 * gold).toInt())
    }
    return Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888).asImageBitmap()
}

@Composable
fun Modifier.frostedPanel(
    shape: Shape = RoundedCornerShape(24.dp),
    light: FrostLight = FrostLight.Soft
): Modifier {
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    val largeText = LocalDensity.current.fontScale > 1.2f
    val edge = remember(dark) {
        val tint = if (dark) Color.White else Color.Black
        Brush.linearGradient(
            0f to tint.copy(alpha = if (dark) .38f else .19f),
            .32f to tint.copy(alpha = .09f),
            .7f to tint.copy(alpha = .15f),
            1f to tint.copy(alpha = if (dark) .4f else .15f)
        )
    }
    return clip(shape).drawWithCache {
        val finish = Brush.linearGradient(
            if (dark) listOf(Color(0xF0333335), Color(0xF0202022), Color(0xED19191B))
            else listOf(Color(0xF0F6F6F7), Color(0xF0E5E6E9))
        )
        // Diffuse light on the blank side of the panel. Text and icons stay unfiltered.
        val strength = when {
            !dark -> .38f
            largeText -> .28f
            light == FrostLight.Feature -> 1f
            light == FrostLight.Corner -> .58f
            else -> .23f
        }
        val haze = if (light == FrostLight.Feature) featureHaze else cornerHaze
        val bounds = IntSize(size.width.roundToInt(), size.height.roundToInt())
        onDrawBehind {
            drawRect(finish)
            if (bounds.width > 0 && bounds.height > 0) {
                drawImage(haze, dstSize = bounds, alpha = strength)
            }
            drawRect(grain, alpha = if (dark) .05f else .035f)
        }
    }.border(1.dp, edge, shape)
}
