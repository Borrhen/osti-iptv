package com.borealis.tv.ui.shell

import com.borealis.tv.ui.theme.glass
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.borealis.tv.ui.theme.tvStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.borealis.tv.ui.theme.LocalTheme

/**
 * Single-line text field made for a TV remote:
 * - read-only until OK is pressed, so the keyboard opens on purpose and not whenever focus passes over the field;
 * - Up/Down move focus instead of the cursor (a text field would swallow them and trap the user).
 */
@Composable
fun TvTextField(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String = "",
    keyboard: KeyboardType = KeyboardType.Text,
    ime: ImeAction = ImeAction.Done,
    password: Boolean = false,
    onNext: () -> Unit = {},
) {
    val t = LocalTheme.current
    val focusManager = LocalFocusManager.current
    val softKeyboard = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier.fillMaxWidth().then(if (focused) Modifier.background(t.surfaceFocused, shape) else Modifier.glass(shape))
            .border(if (focused) 2.dp else 1.dp, if (focused) t.accent else t.textDim.copy(alpha = 0.25f), shape)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true, readOnly = !editing,
            modifier = modifier.fillMaxWidth()
                .onFocusChanged {
                    focused = it.isFocused
                    if (!it.isFocused) editing = false
                }
                .onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyUp && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter)) {
                        editing = true; softKeyboard?.show(); return@onPreviewKeyEvent true
                    }
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        Key.DirectionDown -> { focusManager.moveFocus(FocusDirection.Down); true }
                        Key.DirectionUp -> { focusManager.moveFocus(FocusDirection.Up); true }
                        // while nothing is being typed the arrows move the remote, not an invisible cursor
                        Key.DirectionLeft -> if (editing) false else { focusManager.moveFocus(FocusDirection.Left); true }
                        Key.DirectionRight -> if (editing) false else { focusManager.moveFocus(FocusDirection.Right); true }
                        else -> false
                    }
                },
            textStyle = tvStyle(color = t.text, fontSize = 15.sp),
            cursorBrush = Brush.verticalGradient(listOf(t.accent, t.accent)),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ime),
            keyboardActions = KeyboardActions(onNext = { onNext() }, onDone = { onNext() }, onSearch = { editing = false; softKeyboard?.hide(); focusManager.moveFocus(FocusDirection.Down) }),
            decorationBox = { inner ->
                if (value.isEmpty() && hint.isNotEmpty()) BasicText(hint, style = tvStyle(color = t.textDim.copy(alpha = 0.5f), fontSize = 15.sp))
                inner()
            },
        )
    }
}
