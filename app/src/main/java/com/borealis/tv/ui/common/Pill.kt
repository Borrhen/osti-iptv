package com.borealis.tv.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.borealis.tv.ui.shell.focusHighlight
import com.borealis.tv.ui.theme.LocalSkin
import com.borealis.tv.ui.theme.LocalTheme
import com.borealis.tv.ui.theme.SKIN_EDITORIAL
import com.borealis.tv.ui.theme.glass
import com.borealis.tv.ui.theme.tvStyle

/**
 * The one button of the app. Editorial: a solid accent pill when [selected] or [filled], otherwise an outlined one, in capitals.
 * Glass: a pane of glass (brighter when [selected] or [filled]).
 */
@Composable
fun Pill(label: String, modifier: Modifier = Modifier, selected: Boolean = false, filled: Boolean = false, onClick: () -> Unit) {
    val t = LocalTheme.current
    val editorial = LocalSkin.current == SKIN_EDITORIAL
    val shape = RoundedCornerShape(50)
    val hot = selected || filled
    if (LocalSkin.current == com.borealis.tv.ui.theme.SKIN_CINEMA) {
        // Projection room: gold gradient for the main action, tinted glass for the chosen one, plain glass otherwise; sentence case, large
        val gold = androidx.compose.ui.graphics.Brush.linearGradient(listOf(t.accent, t.fill))
        val shape = RoundedCornerShape(10.dp)
        Box(
            modifier.height(com.borealis.tv.ui.common.ActionHeight).focusHighlight(shape, 1.05f)
                .then(if (filled) Modifier.clip(shape).background(gold, shape) else if (selected) Modifier.glass(shape, strong = true).background(t.accent.copy(alpha = 0.16f), shape) else Modifier.glass(shape))
                .clickable(onClick = onClick).padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(label.uppercase(), maxLines = 1, style = actionText(if (filled) t.onFill else if (selected) t.accent else t.text))
        }
        return
    }
    Box(
        modifier.focusHighlight(shape, 1.06f)
            .then(
                if (editorial) { if (hot) Modifier.clip(shape).background(t.accent, shape) else Modifier.border(2.dp, t.accent.copy(alpha = 0.75f), shape) }
                else Modifier.glass(shape, strong = hot),
            )
            .clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            if (editorial) label.uppercase() else label, maxLines = 1,
            style = tvStyle(
                color = if (editorial) (if (hot) t.bgDark else t.accent) else if (selected) t.accent else t.text,
                fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = if (editorial) 1.sp else TextUnit.Unspecified,
            ),
        )
    }
}

/** A page title: big, capitals and a fading accent in the editorial look; plain bold in the glass one. */
@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier) {
    val t = LocalTheme.current
    if (LocalSkin.current == SKIN_EDITORIAL) {
        BasicText(
            text.uppercase(), maxLines = 1, modifier = modifier,
            style = tvStyle(fontSize = 52.sp).copy(
                fontFamily = com.borealis.tv.ui.theme.Fonts.now.strong, letterSpacing = (-1).sp,
                brush = androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(t.accent, t.accent.copy(alpha = 0.45f))),
            ),
        )
    } else {
        BasicText(text, modifier = modifier, style = tvStyle(color = t.text, fontSize = if (LocalSkin.current == com.borealis.tv.ui.theme.SKIN_CINEMA) 36.sp else 34.sp, fontWeight = FontWeight.Bold))
    }
}

/** A shelf title: capitals with wide spacing in the editorial look. */
@Composable
fun shelfTitle(text: String): String = if (LocalSkin.current == SKIN_EDITORIAL) text.uppercase() else text
