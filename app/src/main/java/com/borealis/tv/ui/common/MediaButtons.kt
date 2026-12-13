package com.borealis.tv.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.borealis.tv.ui.shell.focusHighlight
import com.borealis.tv.ui.theme.LocalSkin
import com.borealis.tv.ui.theme.LocalTheme
import com.borealis.tv.ui.theme.SKIN_CINEMA
import com.borealis.tv.ui.theme.tvStyle

/** The icons of the action buttons, drawn as fine rounded lines so they stay crisp at three metres. */
enum class ActionIcon { Play, Heart, HeartFilled, Info, Similar, Restart, Dice }

internal val GoldBrushed = Brush.verticalGradient(listOf(Color(0xFFF7E6B6), Color(0xFFDDB86A), Color(0xFFC29A4B), Color(0xFF9C7634)))
private val Ink = Color(0xFF1B1308)

fun DrawScope.drawActionIcon(icon: ActionIcon, color: Color) {
    val u = size.minDimension / 24f
    val line = Stroke(1.9f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun p(x: Float, y: Float) = Offset(x * u, y * u)
    when (icon) {
        ActionIcon.Play -> Path().apply { moveTo(7f * u, 4.5f * u); lineTo(19f * u, 12f * u); lineTo(7f * u, 19.5f * u); close() }.let { drawPath(it, color); drawPath(it, color, style = Stroke(1.6f * u, join = StrokeJoin.Round)) }
        ActionIcon.Heart, ActionIcon.HeartFilled -> {
            val path = Path().apply {
                moveTo(12f * u, 20.2f * u)
                cubicTo(5f * u, 15.2f * u, 3f * u, 11.6f * u, 3f * u, 8.6f * u)
                cubicTo(3f * u, 5.9f * u, 5f * u, 4f * u, 7.4f * u, 4f * u)
                cubicTo(9.3f * u, 4f * u, 11f * u, 5f * u, 12f * u, 6.8f * u)
                cubicTo(13f * u, 5f * u, 14.7f * u, 4f * u, 16.6f * u, 4f * u)
                cubicTo(19f * u, 4f * u, 21f * u, 5.9f * u, 21f * u, 8.6f * u)
                cubicTo(21f * u, 11.6f * u, 19f * u, 15.2f * u, 12f * u, 20.2f * u)
                close()
            }
            if (icon == ActionIcon.HeartFilled) drawPath(path, color)
            drawPath(path, color, style = line)
        }
        ActionIcon.Info -> { drawCircle(color, 9f * u, p(12f, 12f), style = line); drawLine(color, p(12f, 11f), p(12f, 16.5f), line.width, StrokeCap.Round); drawCircle(color, 1.1f * u, p(12f, 7.7f)) }
        ActionIcon.Similar -> {
            drawRoundRect(color, p(8f, 3.5f), Size(12.5f * u, 12.5f * u), androidx.compose.ui.geometry.CornerRadius(3f * u), style = line)
            drawRoundRect(color, p(3.5f, 8f), Size(12.5f * u, 12.5f * u), androidx.compose.ui.geometry.CornerRadius(3f * u), style = line)
        }
        ActionIcon.Dice -> {
            drawRoundRect(color, p(3.5f, 3.5f), Size(17f * u, 17f * u), androidx.compose.ui.geometry.CornerRadius(4.5f * u), style = line)
            listOf(8.3f to 8.3f, 15.7f to 8.3f, 12f to 12f, 8.3f to 15.7f, 15.7f to 15.7f).forEach { (x, y) -> drawCircle(color, 1.5f * u, p(x, y)) }
        }
        ActionIcon.Restart -> {
            // 290 degrees of circle, an arrow head at its end (tangent to the circle)
            val c = p(12f, 12f); val r = 7.6f * u
            val start = -60f; val sweep = 290f
            drawArc(color, start, sweep, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = line)
            val end = Math.toRadians((start + sweep).toDouble())
            val tip = Offset(c.x + r * Math.cos(end).toFloat(), c.y + r * Math.sin(end).toFloat())
            val tx = (-Math.sin(end)).toFloat(); val ty = Math.cos(end).toFloat()       // direction of travel
            fun wing(deg: Double): Offset { val a2 = Math.atan2(ty.toDouble(), tx.toDouble()) + Math.PI + Math.toRadians(deg); return Offset(tip.x + 4.4f * u * Math.cos(a2).toFloat(), tip.y + 4.4f * u * Math.sin(a2).toFloat()) }
            drawLine(color, tip, wing(38.0), line.width, StrokeCap.Round); drawLine(color, tip, wing(-38.0), line.width, StrokeCap.Round)
        }
    }
}

/**
 * The main action: brushed champagne gold with dark capitals. [progress] (0..1) draws how far the viewer got, under the words.
 * At rest it is already gold; the remote lifts it by 5 %, lights a halo and runs the gold light round its edge.
 */
@Composable
fun GoldAction(label: String, icon: ActionIcon, modifier: Modifier = Modifier, progress: Float? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.then(if (progress != null) Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max) else Modifier).height(ActionHeight).focusHighlight(shape, 1.05f).clip(shape)
            .background(GoldBrushed, shape)
            .drawBehind { // brushed metal: fine light and dark lines across the surface, a bright top edge
                var y = 0f
                while (y < size.height) { drawLine(Color.White.copy(alpha = 0.07f), Offset(0f, y), Offset(size.width, y), 1f); drawLine(Color.Black.copy(alpha = 0.05f), Offset(0f, y + 1.5f), Offset(size.width, y + 1.5f), 1f); y += 3f }
                drawLine(Color.White.copy(alpha = 0.55f), Offset(16f, 1.5f), Offset(size.width - 16f, 1.5f), 2f)
            }
            .clickable(onClick = onClick).padding(horizontal = 13.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Canvas(Modifier.size(13.dp)) { drawActionIcon(icon, Ink) }
            BasicText(label.uppercase(), maxLines = 1, style = actionText(Ink))
        }
        // how far the viewer got: a fine line along the foot of the button
        if (progress != null) Box(Modifier.align(Alignment.BottomCenter).padding(horizontal = 4.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Ink.copy(alpha = 0.22f))) {
            Box(Modifier.fillMaxWidth(progress.coerceIn(0.03f, 1f)).height(3.dp).background(Ink.copy(alpha = 0.78f)))
        }
    }
}

/** The one height of every action button, so a row of them lines up. */
internal val ActionHeight = 32.dp

/** The one text of every button: same face, size, weight and spacing, so nothing differs from one button to the next. */
internal fun actionText(color: Color) = tvStyle(color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)

/**
 * A secondary action: dark smoked glass with a hairline at rest; under the remote the outline turns gold and the icon lights up.
 * Same height as the gold button. [stacked] (icon above the words) is only for tiles that are not in a row with it.
 */
@Composable
fun GlassAction(label: String, icon: ActionIcon, modifier: Modifier = Modifier, stacked: Boolean = false, iconOnly: Boolean = false, onClick: () -> Unit) {
    val t = LocalTheme.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val tint = if (focused) t.accent else t.text.copy(alpha = 0.82f)
    val base = modifier.then(if (stacked) Modifier else Modifier.height(ActionHeight)).onFocusChanged { focused = it.isFocused }.focusHighlight(shape, 1.05f).clip(shape)
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.03f))), shape)
        .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
        .clickable(onClick = onClick)
    if (stacked) Column(base.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(18.dp)) { drawActionIcon(icon, tint) }
        BasicText(label.uppercase(), maxLines = 2, style = actionText(tint).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center))
    }
    else Row(base.padding(horizontal = if (iconOnly) 9.dp else 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.size(if (iconOnly) 16.dp else 13.dp)) { drawActionIcon(icon, tint) }
        if (!iconOnly) BasicText(label.uppercase(), maxLines = 1, style = actionText(tint))
    }
}

/** In the cinema look the new buttons; elsewhere the buttons the app always had. */
@Composable
fun MediaAction(label: String, icon: ActionIcon, primary: Boolean, modifier: Modifier = Modifier, progress: Float? = null, stacked: Boolean = false, onClick: () -> Unit) {
    if (LocalSkin.current == SKIN_CINEMA) {
        if (primary) GoldAction(label, icon, modifier, progress, onClick) else GlassAction(label, icon, modifier, stacked, onClick = onClick)
    } else com.borealis.tv.ui.login.Button(label, primary, onClick = onClick)
}
