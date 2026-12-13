package com.borealis.tv.ui.login

import com.borealis.tv.ui.theme.appBackground
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import com.borealis.tv.ui.theme.tvStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.borealis.tv.phone.PhoneEntryInfo
import com.borealis.tv.phone.PhoneEntryServer
import com.borealis.tv.phone.QrCode
import com.borealis.tv.ui.theme.LocalTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** QR code + address + 4-digit code. The server runs only while this panel is on screen. */
@Composable
fun PhoneEntryPanel(
    onCredentials: (server: String, user: String, pass: String) -> Unit, onBack: () -> Unit,
    /** When given, the phone form is the one of the online subtitles (key, user, password of OpenSubtitles). */
    onSubtitles: ((key: String, user: String, pass: String) -> Unit)? = null,
) {
    val t = LocalTheme.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val latest by rememberUpdatedState(onCredentials)
    val latestSubs by rememberUpdatedState(onSubtitles)
    val server = remember { PhoneEntryServer(onCredentials = { s, u, p -> latest(s, u, p) }, onSubtitles = if (onSubtitles != null) { k, u, p -> latestSubs?.invoke(k, u, p) } else null) }
    var info by remember { mutableStateOf<PhoneEntryInfo?>(null) }
    var failed by remember { mutableStateOf(false) }
    val code by server.code.collectAsState()

    LaunchedEffect(server) {
        withContext(Dispatchers.IO) { runCatching { server.start() }.onSuccess { info = it }.onFailure { failed = true } }
    }
    DisposableEffect(server) { onDispose { server.stop() } }

    // On the Android emulator the TV's own address (10.0.2.15) is not reachable from the Mac: show the forwarded one instead
    // (adb forward tcp:PORT tcp:PORT). On a real TV this is always the Wi-Fi address.
    // Optional: `adb shell settings put global tntv_phone_url http://MAC_IP:PORT` (see tools/phone_relay.py) so a real phone can scan the QR.
    val override by produceState<String?>(null, info) {
        value = if (isEmulator() && info != null) withContext(Dispatchers.IO) { android.provider.Settings.Global.getString(ctx.contentResolver, "tntv_phone_url") } else null
    }
    val shownUrl = info?.let { i -> override ?: if (isEmulator()) "http://127.0.0.1:${i.port}" else i.url }
    // Trailing slash: some scanners only treat "http://host:port/" as a link
    val qr = remember(shownUrl) { shownUrl?.let { QrCode.bitmap(it.trimEnd('/') + "/", 600).asImageBitmap() } }

    Box(Modifier.fillMaxSize().appBackground(), contentAlignment = Alignment.Center) {
        Row(horizontalArrangement = Arrangement.spacedBy(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(300.dp).clip(RoundedCornerShape(20.dp)).background(androidx.compose.ui.graphics.Color.White)) {
                qr?.let { Image(it, contentDescription = "QR code", modifier = Modifier.size(300.dp)) }
            }
            Column(Modifier.width(440.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                BasicText("Saisie par téléphone", style = tvStyle(color = t.text, fontSize = 32.sp, fontWeight = FontWeight.Bold))
                BasicText("1. Scanne le QR code (même Wi-Fi)", style = tvStyle(color = t.textDim, fontSize = 18.sp))
                BasicText(shownUrl ?: if (failed) "Impossible de démarrer" else "…", style = tvStyle(color = t.accent, fontSize = 20.sp))
                BasicText("2. Entre ce code sur le téléphone", style = tvStyle(color = t.textDim, fontSize = 18.sp))
                BasicText(code, style = tvStyle(color = t.text, fontSize = 52.sp, fontWeight = FontWeight.Bold, letterSpacing = 10.sp))
                BasicText(if (onSubtitles != null) "3. Colle la clé API, l'identifiant et le mot de passe OpenSubtitles" else "3. Remplis serveur, utilisateur, mot de passe", style = tvStyle(color = t.textDim, fontSize = 18.sp))
                Box(Modifier.padding(top = 12.dp)) { Button("Retour", primary = false) { onBack() } }
            }
        }
    }
}

private fun isEmulator(): Boolean =
    android.os.Build.FINGERPRINT.startsWith("generic") || android.os.Build.HARDWARE.let { it.contains("ranchu") || it.contains("goldfish") }
