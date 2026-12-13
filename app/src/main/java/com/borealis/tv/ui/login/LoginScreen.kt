package com.borealis.tv.ui.login

import com.borealis.tv.ui.theme.appBackground
import com.borealis.tv.ui.theme.glass
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.borealis.tv.ui.theme.tvStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.borealis.tv.LocalContainer
import com.borealis.tv.model.Account
import com.borealis.tv.ui.shell.TvTextField
import com.borealis.tv.ui.shell.focusHighlight
import com.borealis.tv.ui.theme.LocalTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** First launch (or "add a list"): server, user, password by remote, or sent from a phone (QR code). */
@Composable
fun LoginScreen(onDone: (Account) -> Unit, onCancel: (() -> Unit)? = null) {
    val t = LocalTheme.current
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var phoneMode by remember { mutableStateOf(false) }
    var fraction by remember { mutableStateOf(0f) }
    var received by remember { mutableStateOf(0L) }
    var job by remember { mutableStateOf<Job?>(null) }
    val first = remember { FocusRequester() }
    // The form leaves the screen for the phone panel and the loading screen: take the focus back each time it returns
    LaunchedEffect(busy, phoneMode) { if (!busy && !phoneMode) runCatching { first.requestFocus() } }

    fun submit(s: String = server, u: String = user, p: String = pass) {
        if (busy) return
        busy = true; error = null; phoneMode = false
        progress = ""; fraction = 0f; received = 0L
        job = scope.launch {
            when (val r = LoginFlow.run(container, s, u, p, { progress = it }) { f, b -> fraction = f; received = b }) {
                is LoginOutcome.Success -> onDone(r.account)
                is LoginOutcome.Failure -> { error = r.message; busy = false }
            }
        }
    }

    if (busy) {
        LoadingScreen(progress, fraction, received) { job?.cancel(); busy = false }
        return
    }

    if (phoneMode) {
        PhoneEntryPanel(
            onCredentials = { s, u, p -> server = s; user = u; pass = p; submit(s, u, p) },
            onBack = { phoneMode = false },
        )
        return
    }

    Box(Modifier.fillMaxSize().appBackground(), contentAlignment = Alignment.Center) {
        Column(Modifier.width(520.dp).verticalScroll(rememberScrollState()).padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                com.borealis.tv.ui.theme.AppEmblem(72.dp)
                com.borealis.tv.ui.theme.Wordmark(fontSize = 44f)
            }
            BasicText("Connecte ton compte Xtream", style = tvStyle(color = t.textDim, fontSize = 16.sp))
            Spacer(Modifier.height(4.dp))

            Field("Serveur", "http://exemple.com:8080", server, { server = it }, Modifier.focusRequester(first), KeyboardType.Uri,
                ImeAction.Next) { focus.moveFocus(FocusDirection.Down) }
            Field("Nom d'utilisateur", "", user, { user = it }, Modifier, KeyboardType.Ascii, ImeAction.Next) { focus.moveFocus(FocusDirection.Down) }
            Field("Mot de passe", "", pass, { pass = it }, Modifier, KeyboardType.Password, ImeAction.Done, password = true) { focus.moveFocus(FocusDirection.Down) }

            error?.let { BasicText(it, style = tvStyle(color = Color(0xFFFF7A7A), fontSize = 16.sp)) }

            Button("Se connecter", primary = true) { submit() }
            Button("Envoyer depuis le téléphone", primary = false) { phoneMode = true }
            if (onCancel != null) Button("Annuler", primary = false) { onCancel() }
        }
    }
}

@Composable
private fun Field(
    label: String, hint: String, value: String, onChange: (String) -> Unit, modifier: Modifier,
    keyboard: KeyboardType, ime: ImeAction, password: Boolean = false, onNext: () -> Unit,
) {
    val t = LocalTheme.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(label, style = tvStyle(color = t.textDim, fontSize = 14.sp))
        TvTextField(value, onChange, modifier, hint, keyboard, ime, password, onNext)
    }
}

@Composable
internal fun Button(text: String, primary: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    if (com.borealis.tv.ui.theme.LocalSkin.current == com.borealis.tv.ui.theme.SKIN_EDITORIAL || com.borealis.tv.ui.theme.LocalSkin.current == com.borealis.tv.ui.theme.SKIN_CINEMA) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { com.borealis.tv.ui.common.Pill(text, Modifier.fillMaxWidth(), filled = primary) { if (enabled) onClick() } }
        return
    }
    val t = LocalTheme.current
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier.fillMaxWidth()
            .then(if (primary) Modifier.background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(t.fill, Color.White, 0.22f), t.fill)), shape) else Modifier.glass(shape))
            .focusHighlight(shape, 1.03f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text,
            style = tvStyle(color = if (primary) t.onFill else t.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
        )
    }
}
