package com.ipvio.stream

import android.content.Context
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun langName(code: String?) = if (code == "ar") "Arabe" else "Français"

/**
 * The subtitle button ("CC") of films and series: Arabic and French only. First the subtitles that come with the subscription (inside the
 * stream), always kept; when the stream has none of the two languages, the search runs by itself on OpenSubtitles and its answers are listed.
 */
@Composable
fun BoxScope.SubsPanel(
    ctx: Context, player: Player, ver: Int, url: String, title: String, season: Int, episode: Int, tmdb: Int, key: String,
    focus: FocusRequester, onChanged: () -> Unit, onClose: () -> Unit, onApplied: () -> Unit,
) {
    val own = remember(ver) {
        collectTracks(player, C.TRACK_TYPE_TEXT).filter {
            val f = it.group.getTrackFormat(it.idx)
            TrackLogic.guess(f.language, f.label) in setOf("ar", "fr")
        }
    }
    val off = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
    // search state: null = not started, "…" = running, message = failed or empty
    var hits by remember { mutableStateOf<List<SubSearch.Hit>?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val configured = SubSearch.configured(ctx)
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    suspend fun runSearch() {
        busy = true; status = "Recherche sur OpenSubtitles…"
        val r = withContext(Dispatchers.IO) { runCatching { SubSearch.search(ctx, title, season, episode, tmdb, SubSearch.movieHash(ctx, url, key)) } }
        busy = false
        val list = r.getOrNull()
        if (list == null) { status = "Recherche impossible. Vérifie la connexion et la clé dans Réglages."; hits = null }
        else if (list.isEmpty()) { status = "Aucun sous-titre arabe ou français trouvé."; hits = emptyList() }
        else { status = null; hits = list }
    }

    // always offered, whatever the stream carries: Arabic and French from OpenSubtitles are looked up as soon as the menu opens
    LaunchedEffect(ver) {
        if (configured && hits == null && !busy) runSearch()
    }
    LaunchedEffect(Unit) {
        delay(200)
        repeat(8) { if (runCatching { focus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect; delay(70) }
    }

    PPanelFrame(560.dp, "Sous-titres", "Gauche ferme le menu  ·  Arabe et français") {
        Column(
            Modifier.onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft) { onClose(); true } else false
            },
        ) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(PT.RowGap), modifier = Modifier.weight(1f, fill = false)) {
                item {
                    PPanelRow("Aucun sous-titre", off, Modifier.focusRequester(focus)) {
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                        onChanged()
                    }
                }
                if (own.isNotEmpty()) {
                    item { PColumnHeader("Dans le flux") }
                    items(own.size) { i ->
                        val t = own[i]
                        val f = t.group.getTrackFormat(t.idx)
                        val lang = TrackLogic.guess(f.language, f.label)
                        val extra = f.label?.takeIf { it.isNotBlank() && !it.equals(langName(lang), true) }
                        PPanelRow(langName(lang) + (extra?.let { " · $it" } ?: ""), t.selected && !off) {
                            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(TrackSelectionOverride(t.group.mediaTrackGroup, t.idx)).build()
                            onChanged()
                        }
                    }
                }
                item { PColumnHeader("En ligne (OpenSubtitles)") }
                if (!configured) {
                    item { Text("Ajoute ta clé OpenSubtitles dans Réglages pour chercher en ligne.", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(16.dp)) }
                } else {
                    if (hits == null && !busy) item { PPanelRow("Rechercher (arabe, français)", false, chevron = true) { scope.launch { runSearch() } } }
                    status?.let { s -> item { Text(s, color = Muted, fontSize = 14.sp, modifier = Modifier.padding(16.dp).focusable()) } }
                    hits?.let { list ->
                        items(list.size) { i ->
                            val h = list[i]
                            var downloading by remember { mutableStateOf(false) }
                            PPanelRow((if (h.exact) "✓ " else "") + langName(h.lang) + " · " + h.release.take(44), false, trailing = if (downloading) "…" else if (h.exact) "synchronisé" else null) {
                                if (downloading || busy) return@PPanelRow
                                downloading = true
                            }
                            LaunchedEffect(downloading) {
                                if (!downloading) return@LaunchedEffect
                                val ok = withContext(Dispatchers.IO) { SubSearch.download(ctx, h, key) }
                                downloading = false
                                if (ok) onApplied() else status = "Téléchargement impossible (quota ou connexion)."
                            }
                        }
                    }
                }
            }
        }
    }
}
