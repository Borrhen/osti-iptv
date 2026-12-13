package com.borealis.tv.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.borealis.tv.AppContainer
import com.borealis.tv.ui.shell.focusHighlight
import com.borealis.tv.ui.theme.LocalTheme
import com.borealis.tv.ui.theme.glass
import com.borealis.tv.ui.theme.tvStyle
import com.borealis.tv.xtream.AccountInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private sealed interface Check {
    data object Running : Check
    data class Failed(val reason: String) : Check
    data class Done(val info: AccountInfo, val millis: Long) : Check
}

/** "Mon abonnement": what the provider says right now about the account, and how fast it answers. */
@Composable
fun AccountScreen(accountId: Long, c: AppContainer, onBack: () -> Unit) {
    val t = LocalTheme.current
    var attempt by remember { mutableStateOf(0) }
    val again = remember { FocusRequester() }
    BackHandler(onBack = onBack)
    val check by produceState<Check>(Check.Running, accountId, attempt) {
        value = Check.Running
        value = withContext(Dispatchers.IO) {
            val a = c.user.account(accountId)
            val p = c.vault.get(accountId)
            if (a == null || p == null) return@withContext Check.Failed("compte introuvable")
            val start = System.currentTimeMillis()
            runCatching { c.client.accountInfo(a, p) }.fold(
                { Check.Done(it, System.currentTimeMillis() - start) },
                { Check.Failed("le serveur ne répond pas (${it.javaClass.simpleName})") },
            )
        }
    }
    LaunchedEffect(Unit) { runCatching { again.requestFocus() } }

    Column(Modifier.fillMaxSize().testTag("account").padding(28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        com.borealis.tv.ui.common.PageTitle("Mon abonnement")
        when (val s = check) {
            Check.Running -> BasicText("Interrogation du fournisseur…", style = tvStyle(color = t.textDim, fontSize = 18.sp))
            is Check.Failed -> BasicText("Connexion impossible : ${s.reason}", style = tvStyle(color = Color(0xFFFF8A80), fontSize = 18.sp))
            is Check.Done -> {
                val i = s.info
                val active = i.status.equals("Active", ignoreCase = true)
                Line("État", if (active) "Actif" else i.status, if (active) t.accent else Color(0xFFFF8A80))
                Line("Expiration", expiry(i.expiresAtMs), if (i.expiresAtMs != null && daysLeft(i.expiresAtMs) < 15) Color(0xFFFFB454) else t.text)
                val busy = i.allowed != null && i.inUse != null && i.inUse >= i.allowed
                Line("Écrans", if (i.inUse == null && i.allowed == null) "non communiqués par le fournisseur" else "${i.inUse ?: "?"} utilisé(s) sur ${i.allowed ?: "?"} autorisé(s)", if (busy) Color(0xFFFFB454) else t.text)
                if (busy) BasicText("Tous les écrans sont pris : une autre application ou un autre appareil utilise l'abonnement.", style = tvStyle(color = t.textDim, fontSize = 14.sp))
                if (i.trial) Line("Type", "Essai", Color(0xFFFFB454))
                Line("Réponse du serveur", "${s.millis} ms", t.text)
            }
        }
        val shape = RoundedCornerShape(50)
        Box(Modifier.padding(top = 10.dp).focusRequester(again).focusHighlight(shape, 1.06f).glass(shape).clickable { attempt++ }.padding(horizontal = 22.dp, vertical = 10.dp)) {
            BasicText("Tester à nouveau", style = tvStyle(color = t.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold))
        }
    }
}

@Composable
private fun Line(label: String, value: String, colour: Color) {
    val t = LocalTheme.current
    val shape = RoundedCornerShape(16.dp)
    Row(Modifier.width(560.dp).glass(shape).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(label, modifier = Modifier.width(200.dp), style = tvStyle(color = t.textDim, fontSize = 16.sp))
        BasicText(value, style = tvStyle(color = colour, fontSize = 17.sp, fontWeight = FontWeight.SemiBold))
    }
}

private fun daysLeft(ms: Long) = (ms - System.currentTimeMillis()) / 86_400_000L

private fun expiry(ms: Long?): String {
    if (ms == null) return "sans limite annoncée"
    val date = DateFormat.getDateInstance(DateFormat.LONG, Locale.FRANCE).format(Date(ms))
    val days = daysLeft(ms)
    return if (days < 0) "$date (expiré)" else "$date (dans $days jour${if (days > 1) "s" else ""})"
}
