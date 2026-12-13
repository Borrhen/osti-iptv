package com.borealis.tv.ui.shell

import com.borealis.tv.ui.theme.glass
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import com.borealis.tv.ui.theme.tvStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.borealis.tv.ui.theme.LocalTheme

val Section.label: String
    get() = when (this) {
        Section.LIVE -> "TV en direct"
        Section.MOVIES -> "Films"
        Section.SERIES -> "Séries"
        Section.SEARCH -> "Recherche"
        Section.SETTINGS -> "Réglages"
    }

val CollapsedBannerWidth = 68.dp
private val ExpandedBannerWidth = 198.dp

/** Left banner: icons only, opened over the content when [expanded] (no relayout of the screen behind). [Shell] decides when. */
@Composable
fun Banner(
    selected: Section,
    expanded: Boolean,
    onSelect: (Section) -> Unit,
    requesters: Map<Section, FocusRequester>,
    modifier: Modifier = Modifier,
) {
    val t = LocalTheme.current
    // Read at layout time only: the opening animation re-measures the banner, it does not recompose it
    val width = animateDpAsState(if (expanded) ExpandedBannerWidth else CollapsedBannerWidth, tween(160), label = "bannerWidth")
    Column(
        modifier
            .fillMaxHeight()
            .layout { measurable, constraints ->
                val w = width.value.roundToPx()
                val placed = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                layout(w, placed.height) { placed.place(0, 0) }
            }
            .background(t.bgDark.copy(alpha = if (expanded) 1f else 0.45f))
            .testTag("banner").semantics { stateDescription = if (expanded) "ouvert" else "mini" }
            // Coming from the content always lands on the open section, not on whichever item is nearest
            .focusProperties { onEnter = { requesters.getValue(selected).requestFocus() } }
            .focusGroup()
            .padding(horizontal = 12.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Section.entries.forEach { s ->
            BannerItem(s, selected = s == selected, expanded = expanded, requester = requesters.getValue(s)) { onSelect(s) }
        }
    }
}

@Composable
private fun BannerItem(section: Section, selected: Boolean, expanded: Boolean, requester: FocusRequester, onClick: () -> Unit) {
    val t = LocalTheme.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(13.dp)
    val tint = if (selected || focused) t.accent else t.textDim
    Row(
        Modifier.fillMaxWidth().height(44.dp).focusGlass(focused, shape, 1.04f).clip(shape)
            .then(if (focused) Modifier.glass(shape, strong = true) else if (selected) Modifier.glass(shape) else Modifier)
            .focusRequester(requester)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Canvas(Modifier.size(22.dp)) { drawSectionIcon(section, tint) }
        // Always composed (so it exists for accessibility and tests); only visible while the banner is open.
        BasicText(
            section.label,
            style = tvStyle(color = if (focused || selected) t.text else t.textDim, fontSize = 15.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            maxLines = 1,
            modifier = Modifier.alpha(if (expanded) 1f else 0f),
        )
    }
}

/** Two-tone line icons on a 24 unit grid: a soft tint filling the main shape, a fine rounded outline over it. */
internal fun DrawScope.drawSectionIcon(section: Section, c: Color) {
    val u = size.minDimension / 24f
    val line = Stroke(width = 1.7f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val soft = c.copy(alpha = 0.20f)
    fun p(x: Float, y: Float) = Offset(x * u, y * u)
    fun pane(left: Float, top: Float, width: Float, height: Float, radius: Float) {
        drawRoundRect(soft, p(left, top), Size(width * u, height * u), CornerRadius(radius * u))
        drawRoundRect(c, p(left, top), Size(width * u, height * u), CornerRadius(radius * u), style = line)
    }
    fun stroke(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(c, p(x1, y1), p(x2, y2), line.width, StrokeCap.Round)
    fun play(x: Float, y: Float, h: Float) {
        val path = Path().apply { moveTo(x * u, (y - h / 2) * u); lineTo((x + h * 0.82f) * u, y * u); lineTo(x * u, (y + h / 2) * u); close() }
        drawPath(path, c)
        drawPath(path, c, style = Stroke(1.2f * u, join = StrokeJoin.Round))
    }
    when (section) {
        Section.LIVE -> { // a screen with its antenna
            stroke(8.2f, 2.8f, 12f, 6.4f); stroke(15.8f, 2.8f, 12f, 6.4f)
            pane(2.5f, 7f, 19f, 14f, 4.5f)
            play(10f, 14f, 6f)
        }
        Section.MOVIES -> { // a clapperboard
            pane(3f, 9.5f, 18f, 11.5f, 3f)
            pane(3f, 3.5f, 18f, 4.6f, 1.8f)
            stroke(7f, 7.6f, 9.4f, 4f); stroke(11.6f, 7.6f, 14f, 4f); stroke(16.2f, 7.6f, 18.6f, 4f)
        }
        Section.SERIES -> { // a stack of episodes
            stroke(8f, 3f, 16f, 3f); stroke(5.5f, 6.2f, 18.5f, 6.2f)
            pane(2.8f, 9.4f, 18.4f, 12f, 3.6f)
            play(10.2f, 15.4f, 5.4f)
        }
        Section.SEARCH -> { // a magnifying glass
            drawCircle(soft, 6.6f * u, p(10.5f, 10.5f))
            drawCircle(c, 6.6f * u, p(10.5f, 10.5f), style = line)
            stroke(15.4f, 15.4f, 20.6f, 20.6f)
        }
        Section.SETTINGS -> { // three sliders
            listOf(5.5f to 15.5f, 12f to 8.5f, 18.5f to 14f).forEach { (y, knob) ->
                stroke(3f, y, knob - 3.2f, y); stroke(knob + 3.2f, y, 21f, y)
                drawCircle(soft, 2.4f * u, p(knob, y))
                drawCircle(c, 2.4f * u, p(knob, y), style = line)
            }
        }
    }
}
