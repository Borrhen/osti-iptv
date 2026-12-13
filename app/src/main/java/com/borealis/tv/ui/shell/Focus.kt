package com.borealis.tv.ui.shell

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.borealis.tv.ui.theme.LocalTheme

enum class Section { LIVE, MOVIES, SERIES, SEARCH, SETTINGS }

/**
 * Focus look for the remote, the same everywhere: the item turns at once into a bright pane of glass with a lit edge and
 * lifts with a short spring. No sweeping reflection or glow: redrawing them at every frame made moving feel slow on the TV. Only drawing changes while it animates: nothing is recomposed or laid
 * out again, and nothing keeps moving afterwards. Put it BEFORE `.clickable`/`.focusable` so it sees their focus.
 */
@Composable
fun Modifier.focusHighlight(shape: Shape = RoundedCornerShape(14.dp), scaleOnFocus: Float = 1.06f): Modifier {
    var focused by remember { mutableStateOf(false) }
    return this.onFocusChanged { focused = it.isFocused }.focusGlass(focused, shape, scaleOnFocus)
}

/** The look alone, for items that already know whether they are focused. */
@Composable
fun Modifier.focusGlass(focused: Boolean, shape: Shape, scaleOnFocus: Float = 1f): Modifier {
    val accent = LocalTheme.current.accent
    val skin = com.borealis.tv.ui.theme.LocalSkin.current
    val editorial = skin == com.borealis.tv.ui.theme.SKIN_EDITORIAL
    val cinema = skin == com.borealis.tv.ui.theme.SKIN_CINEMA
    // The light that travels round the edge turns only on the item the remote is on
    val sweep = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val motionOff = androidx.compose.runtime.remember { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    androidx.compose.runtime.LaunchedEffect(focused, cinema) {
        if (cinema && focused && !motionOff) while (true) { sweep.snapTo(0f); sweep.animateTo(360f, androidx.compose.animation.core.tween(2800, easing = androidx.compose.animation.core.LinearEasing)) }
    }
    // Only the size moves, as a layer: a modest TV processor redraws nothing while it does
    val lift = animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 0.82f, stiffness = 650f), label = "focusLift")
    val on = rememberUpdatedState(focused)
    return this
        .graphicsLayer { val s = 1f + ((if (cinema) minOf(scaleOnFocus, 1.05f) else scaleOnFocus) - 1f) * lift.value; scaleX = s; scaleY = s }
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            // A bright pane of glass behind the content, a reflection over its top half and a crisp lit edge
            val pane = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.09f)))
            val tint = accent.copy(alpha = 0.20f)
            val edge = Brush.verticalGradient(listOf(Color.White, accent, Color.White.copy(alpha = 0.55f)))
            val shine = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.22f), 0.5f to Color.White.copy(alpha = 0.05f), 0.52f to Color.Transparent)
            if (cinema) {
                // A gold halo, a thin gold edge, and a bright point of light running round it
                val halo = Stroke(6.dp.toPx()); val edge = Stroke(1.6.dp.toPx()); val runner = Stroke(2.8.dp.toPx())
                val shader = android.graphics.SweepGradient(
                    size.width / 2f, size.height / 2f,
                    intArrayOf(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT, accent.toArgb(), 0xFFFFF3D6.toInt(), accent.toArgb(), android.graphics.Color.TRANSPARENT),
                    floatArrayOf(0f, 0.45f, 0.68f, 0.76f, 0.84f, 1f),
                )
                val runnerBrush = androidx.compose.ui.graphics.ShaderBrush(shader)
                val m = android.graphics.Matrix()
                return@drawWithCache onDrawWithContent {
                    val lit = on.value
                    drawContent()
                    if (lit) {
                        drawOutline(outline, accent.copy(alpha = 0.13f), style = halo)
                        drawOutline(outline, accent.copy(alpha = 0.55f), style = edge)
                        m.setRotate(sweep.value, size.width / 2f, size.height / 2f); shader.setLocalMatrix(m)
                        drawOutline(outline, runnerBrush, style = runner)
                    }
                }
            }
            if (editorial) {
                // A white ring with an accent glow around it, a faint accent wash inside: nothing frosted
                val glow = Stroke(9.dp.toPx()); val white = Stroke(3.dp.toPx()); val wash = accent.copy(alpha = 0.14f); val halo = accent.copy(alpha = 0.32f)
                return@drawWithCache onDrawWithContent {
                    val lit = on.value
                    if (lit) drawOutline(outline, wash)
                    drawContent()
                    if (lit) { drawOutline(outline, halo, style = glow); drawOutline(outline, Color.White, style = white) }
                }
            }
            val ring = Stroke(2.2.dp.toPx()) // at least 2 px and well above 3:1 against the ground (ui-ux-pro-max focus-appearance rule)
            onDrawWithContent {
                val lit = on.value
                if (lit) {
                    drawOutline(outline, pane)
                    drawOutline(outline, tint)
                }
                drawContent()
                if (lit) {
                    drawOutline(outline, shine)
                    drawOutline(outline, edge, style = ring)
                }
            }
        }
}

/**
 * Every control here draws its own focus. The default look of a pressed or focused control (a dark wash over the whole
 * thing, very visible on a poster while OK is held) is replaced by nothing.
 */
object NoShade : androidx.compose.foundation.IndicationNodeFactory {
    override fun create(interactionSource: androidx.compose.foundation.interaction.InteractionSource): androidx.compose.ui.node.DelegatableNode =
        object : androidx.compose.ui.Modifier.Node() {}
    override fun equals(other: Any?) = other === this
    override fun hashCode() = -1
}
