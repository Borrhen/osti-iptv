package com.borealis.tv.ui.login

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.borealis.tv.ui.theme.AppEmblem
import com.borealis.tv.ui.theme.LocalTheme
import com.borealis.tv.ui.theme.appBackground
import com.borealis.tv.ui.theme.tvStyle
import kotlinx.coroutines.delay

/** Shown while a list is being loaded (IPVIO's loading screen): breathing logo, current phase, thin progress line. */
@Composable
fun LoadingScreen(phase: String, fraction: Float, received: Long, onCancel: () -> Unit) {
    val t = LocalTheme.current
    val breathe = rememberInfiniteTransition(label = "load").animateFloat(
        0.6f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe",
    )
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(600), label = "fraction")

    // One accidental Back does not cancel: only a second press within 3 s
    var lastBack by remember { mutableLongStateOf(0L) }
    var hint by remember { mutableStateOf(false) }
    BackHandler {
        val now = System.currentTimeMillis()
        if (now - lastBack < 3000) onCancel() else { lastBack = now; hint = true }
    }
    LaunchedEffect(lastBack) { if (lastBack > 0) { delay(3000); hint = false } }
    val holder = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { holder.requestFocus() } }

    Box(Modifier.fillMaxSize().appBackground().focusRequester(holder).focusable(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.graphicsLayer { alpha = breathe.value }) { AppEmblem(72.dp) } // read in the draw phase: no recomposition
            Spacer(Modifier.height(36.dp))
            BasicText("Chargement de ta liste", style = tvStyle(color = t.text, fontSize = 22.sp, fontWeight = FontWeight.Medium))
            Spacer(Modifier.height(8.dp))
            Crossfade(phase.ifEmpty { "Connexion au serveur…" }, animationSpec = tween(450), label = "phase") {
                BasicText(it, style = tvStyle(color = t.textDim, fontSize = 15.sp))
            }
            Spacer(Modifier.height(28.dp))
            Box(Modifier.width(360.dp).height(3.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.08f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(shown).background(t.accent))
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.width(360.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                BasicText(if (received > 0) "%.1f Mo".format(received / 1_048_576.0) else "", style = tvStyle(color = t.textDim, fontSize = 13.sp))
                BasicText("${(shown * 100).toInt()} %", style = tvStyle(color = t.textDim, fontSize = 13.sp))
            }
            Spacer(Modifier.height(30.dp))
            BasicText(
                if (hint) "Appuie encore sur Retour pour annuler" else "Les grandes listes peuvent prendre quelques minutes.",
                style = tvStyle(color = if (hint) t.accent else t.textDim, fontSize = 13.sp),
            )
        }
    }
}
