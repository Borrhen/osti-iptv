package com.borealis.tv.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

// "Glass" without any blur (blur is what makes TV boxes stutter): a translucent white wash that is a little brighter at the
// top, plus a hairline edge that catches the light. Shared brushes: nothing is allocated per frame.
private val glassFill = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.04f)))
private val glassFillStrong = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.09f)))
private val glassEdge = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.05f)))

@Composable
fun Modifier.glass(shape: Shape = RoundedCornerShape(16.dp), strong: Boolean = false): Modifier {
    if (LocalSkin.current == SKIN_EDITORIAL) {
        // Flat, no light: a dark panel with a hairline
        val t = LocalTheme.current
        return this.clip(shape).background(if (strong) t.surfaceFocused else t.surface.copy(alpha = 0.85f), shape).border(1.dp, Color.White.copy(alpha = 0.09f), shape)
    }
    return this.clip(shape).background(if (strong) glassFillStrong else glassFill, shape).border(1.dp, glassEdge, shape)
}

/** Ground colour with soft coloured lights so the glass has something to catch; each design places them its own way. Drawn once per size. */
@Composable
fun Modifier.appBackground(): Modifier {
    val t = LocalTheme.current
    if (t.style == "salle") return this.salleBackground(t)
    return this.drawWithCache {
        val w = size.width; val h = size.height
        fun pool(c: Color, a: Float, at: Offset, r: Float) = Brush.radialGradient(listOf(c.copy(alpha = a), Color.Transparent), at, r) to (at to r)
        val lights: List<Pair<Brush, Pair<Offset, Float>>> = when (t.style) {
            "spotlight" -> listOf(pool(t.pool1, 0.34f, Offset(w * 0.5f, -h * 0.12f), w * 0.85f), pool(t.pool2, 0.30f, Offset(w * 0.95f, h * 1.0f), w * 0.55f))
            "ember" -> listOf(pool(t.pool1, 0.40f, Offset(w * 0.5f, h * 1.18f), w * 0.95f), pool(t.pool2, 0.14f, Offset(w * 0.1f, h * 0.05f), w * 0.5f))
            "horizon" -> listOf(pool(t.pool1, 0.30f, Offset(w * 0.5f, h * 1.12f), w * 0.9f), pool(t.pool2, 0.20f, Offset(w * 0.0f, h * 0.0f), w * 0.6f))
            else -> listOf(pool(t.pool1, 0.32f, Offset(w * 0.88f, h * 0.05f), w * 0.6f), pool(t.pool2, 0.16f, Offset(w * 0.02f, h), w * 0.5f))
        }
        val diagonal = if (t.style == "duo") Brush.linearGradient(listOf(t.pool1.copy(alpha = 0.26f), Color.Transparent, t.pool2.copy(alpha = 0.24f)), Offset.Zero, Offset(w, h)) else null
        onDrawBehind {
            drawRect(t.bgDark)
            if (diagonal != null) drawRect(diagonal)
            lights.forEach { (brush, at) -> drawCircle(brush, at.second, at.first) }
        }
    }
}


/** A fine grain, built once: tiled over the room at a whisper so the black is not flat. */
private val grain: androidx.compose.ui.graphics.ShaderBrush by lazy {
    val size = 96
    val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
    val rnd = java.util.Random(7)
    val px = IntArray(size * size) { val a = rnd.nextInt(256); (a shl 24) or 0x00FFFFFF }
    bmp.setPixels(px, 0, size, 0, 0, size, size)
    androidx.compose.ui.graphics.ShaderBrush(android.graphics.BitmapShader(bmp, android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT))
}

/** The projection room: obsidian, a key light in the corner, a glow on the floor, and the colour of the film under the remote spilled on the wall. */
@Composable
private fun Modifier.salleBackground(t: BorealisTheme): Modifier {
    val ambient = LocalAmbient.current
    val tint = androidx.compose.animation.animateColorAsState(ambient.tint, androidx.compose.animation.core.tween(550), label = "ambient")
    return this.drawBehind {
        val w = size.width; val h = size.height
        drawRect(t.bgDark)
        drawCircle(Brush.radialGradient(listOf(t.pool1.copy(alpha = 0.20f), Color.Transparent), Offset(w * 0.9f, h * 0.05f), w * 0.7f), w * 0.7f, Offset(w * 0.9f, h * 0.05f))
        val c = tint.value
        if (c.alpha > 0.01f) {
            val at = Offset(w * 0.78f, h * 0.30f)
            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.42f), Color.Transparent), at, w * 0.70f), w * 0.70f, at)
        }
        drawCircle(Brush.radialGradient(listOf(t.pool1.copy(alpha = 0.10f), Color.Transparent), Offset(w * 0.45f, h * 1.2f), w * 0.9f), w * 0.9f, Offset(w * 0.45f, h * 1.2f))
        drawRect(grain, alpha = 0.05f)
    }
}
