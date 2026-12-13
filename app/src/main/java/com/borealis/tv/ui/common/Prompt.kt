package com.borealis.tv.ui.common

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.borealis.tv.ui.shell.focusHighlight
import com.borealis.tv.ui.theme.LocalTheme
import com.borealis.tv.ui.theme.glass
import com.borealis.tv.ui.theme.tvStyle

/**
 * A question over the screen, in the colours of the chosen design: a glass card on a dimmed ground. The remote stays
 * inside it; Back answers like [secondary]. [initialPrimary]: which answer is under the remote when it appears.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Prompt(
    kicker: String, title: String, message: String,
    primary: String, secondary: String,
    onPrimary: () -> Unit, onSecondary: () -> Unit,
    initialPrimary: Boolean = false,
    onBack: () -> Unit = onSecondary,
    /** Opened by a long press: the key still held down must not answer. */
    heldOpen: Boolean = false,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    val t = LocalTheme.current
    val first = remember { FocusRequester() }
    BackHandler(onBack = onBack)
    var armed by remember { mutableStateOf(!heldOpen) }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    val card = RoundedCornerShape(28.dp)
    Box(
        Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = 0.72f), Offset(-size.width, -size.height), Size(size.width * 3, size.height * 3)) }.testTag("prompt").onPreviewKeyEvent { e ->
            if (e.key != Key.DirectionCenter && e.key != Key.Enter && e.key != Key.NumPadEnter) return@onPreviewKeyEvent false
            if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) armed = true
            !armed
        },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.width(520.dp)
                .background(Brush.verticalGradient(listOf(t.surfaceFocused, t.surface)), card)
                .border(1.dp, Brush.verticalGradient(listOf(t.accent.copy(alpha = 0.9f), Color.White.copy(alpha = 0.08f))), card)
                .focusProperties { onExit = { cancelFocusChange() } }.focusGroup()
                .padding(horizontal = 34.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BasicText(kicker.uppercase(), style = tvStyle(color = t.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp))
            BasicText(shelfTitle(title), style = tvStyle(color = t.text, fontSize = 27.sp, fontWeight = FontWeight.SemiBold).copy(textAlign = TextAlign.Center))
            if (message.isNotEmpty()) BasicText(message, style = tvStyle(color = t.textDim, fontSize = 16.sp).copy(textAlign = TextAlign.Center))
            extra()
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PromptButton(primary, filled = true, if (initialPrimary) Modifier.focusRequester(first) else Modifier, onPrimary)
                PromptButton(secondary, filled = false, if (initialPrimary) Modifier else Modifier.focusRequester(first), onSecondary)
            }
        }
    }
}

@Composable
private fun PromptButton(label: String, filled: Boolean, modifier: Modifier, onClick: () -> Unit) = Pill(label, modifier, filled = filled, onClick = onClick)
