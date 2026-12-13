package com.borealis.tv.ui.vod

import com.borealis.tv.ui.shell.fadeEdges
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.borealis.tv.ui.theme.glass
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import com.borealis.tv.ui.theme.tvStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.rememberLazyListState
import com.borealis.tv.data.Resume
import com.borealis.tv.data.ResumeEntry
import com.borealis.tv.data.WatchMarks
import androidx.compose.ui.Alignment
import com.borealis.tv.model.Episode
import com.borealis.tv.model.Kind
import com.borealis.tv.player.EpisodeRef
import com.borealis.tv.player.PlayRequest
import com.borealis.tv.ui.login.Button
import com.borealis.tv.ui.shell.focusHighlight
import com.borealis.tv.ui.theme.LocalTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun formatTime(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

private class MovieInfo(val title: String, val poster: String?, val rating: Float?, val ext: String, val plot: String?, val meta: com.borealis.tv.xtream.VodMeta? = null)

private enum class Panel { Info, Similar }

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun MovieDetail(accountId: Long, movieId: Int, services: VodServices, onPlay: (PlayRequest) -> Unit, onOpenOther: (Int) -> Unit = {}) {
    val t = LocalTheme.current
    val favs = com.borealis.tv.ui.common.LocalFavs.current
    val scope = rememberCoroutineScope()
    val info by produceState<MovieInfo?>(null, movieId) {
        value = withContext(Dispatchers.IO) {
            val m = services.catalog.movieById(accountId, movieId) ?: return@withContext null
            val a = services.user.account(accountId)
            val pass = services.password(accountId)
            (if (a != null && pass != null) services.client.vodMeta(a, pass, movieId) else null).let { meta -> MovieInfo(m.name, m.poster, m.rating, m.ext, meta?.plot, meta) }
        }
    }
    var resumeMs by remember { mutableStateOf(0L) }
    var resumeFraction by remember { mutableStateOf(0f) }
    var favorite by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    val plays = LocalPlaybackCount.current
    LaunchedEffect(movieId, plays) {
        if (plays > 0) kotlinx.coroutines.delay(300) // the player writes the position in the background as it closes
        withContext(Dispatchers.IO) {
            val r = services.user.loadResume(accountId, Kind.MOVIE, movieId.toString())
            resumeMs = r?.startMs ?: 0L; resumeFraction = if (r != null && !r.watched) r.fraction else 0f
            favorite = movieId in services.user.favoriteIds(accountId, Kind.MOVIE)
        }
    }
    val first = remember { FocusRequester() }
    val m = info
    LaunchedEffect(m != null, panel) { if (m != null && panel == null) { if (panel == null) kotlinx.coroutines.delay(60); runCatching { first.requestFocus() } } }
    if (m == null) return
    val similar by produceState<List<Poster>>(emptyList(), movieId) { value = withContext(Dispatchers.IO) { services.catalog.similarMovies(accountId, movieId, 24).map { Poster(it.streamId, it.name, it.poster, it.rating) } } }
    if (panel == Panel.Info) {
        val mt = m.meta
        InfoPanel(
            m.title, m.plot ?: "Pas de synopsis.",
            listOfNotNull(
                m.rating?.takeIf { it > 0.05f }?.let { "Note" to "★ %.1f".format(java.util.Locale.FRANCE, it) }, mt?.year?.let { "Année" to it },
                mt?.minutes?.let { "Durée" to if (it >= 60) "${it / 60} h ${"%02d".format(it % 60)}" else "$it min" }, mt?.genre?.let { "Genre" to it },
                mt?.director?.let { "Réalisateur" to it }, mt?.cast?.let { "Distribution" to it }, mt?.country?.let { "Pays" to it }, "Format" to m.ext.uppercase(),
            ),
        ) { panel = null }
        return
    }
    if (panel == Panel.Similar) {
        SimilarPanel("Films similaires", similar, Kind.MOVIE, { panel = null }) { panel = null; onOpenOther(it) }
        return
    }

    fun play(from: Long) = scope.launch {
        val url = withContext(Dispatchers.IO) {
            val a = services.user.account(accountId); val pass = services.password(accountId)
            if (a != null && pass != null) services.client.streamUrl(a, pass, Kind.MOVIE, movieId, m.ext) else null
        } ?: return@launch
        onPlay(PlayRequest(Kind.MOVIE, movieId.toString(), m.title, url, null, from))
    }

    Row(Modifier.fillMaxSize().padding(start = 36.dp, top = 36.dp, end = 36.dp), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
        Box(Modifier.width(220.dp)) { PosterCard(Poster(movieId, m.title, m.poster)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BasicText(m.title, style = tvStyle(color = t.text, fontSize = 26.sp, fontWeight = FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
            BasicText(listOfNotNull(m.rating?.let { "★ %.1f".format(it) }, m.ext.uppercase()).joinToString("  ·  "), style = tvStyle(color = t.accent, fontSize = 13.sp))
            BasicText(m.plot ?: "Pas de synopsis.", style = tvStyle(color = t.textDim, fontSize = 12.sp), maxLines = 6, overflow = TextOverflow.Ellipsis)
            // one row, one height: Lecture first, the others on its right, the left edge on the text above
            androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.focusRequester(first)) { com.borealis.tv.ui.common.MediaAction(if (resumeMs > 5_000) "Reprendre à ${formatTime(resumeMs)}" else "Lecture", com.borealis.tv.ui.common.ActionIcon.Play, primary = true, progress = if (resumeMs > 5_000 && resumeFraction > 0f) resumeFraction else null) { play(resumeMs) } }
                if (resumeMs > 5_000) com.borealis.tv.ui.common.MediaAction("Depuis le début", com.borealis.tv.ui.common.ActionIcon.Restart, primary = false) { play(0) }
                com.borealis.tv.ui.common.MediaAction(
                    if (favorite) "Dans mes favoris" else "Favoris", if (favorite) com.borealis.tv.ui.common.ActionIcon.HeartFilled else com.borealis.tv.ui.common.ActionIcon.Heart, primary = false,
                ) { scope.launch { favorite = withContext(Dispatchers.IO) { services.user.toggleFavorite(accountId, Kind.MOVIE, movieId) }; favs?.refresh(Kind.MOVIE) } }
                com.borealis.tv.ui.common.MediaAction("Infos", com.borealis.tv.ui.common.ActionIcon.Info, primary = false) { panel = Panel.Info }
                if (similar.isNotEmpty()) com.borealis.tv.ui.common.MediaAction("Similaires", com.borealis.tv.ui.common.ActionIcon.Similar, primary = false) { panel = Panel.Similar }
            }
        }
    }
}

private class SeriesInfo(val title: String, val poster: String?, val plot: String?)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SeriesDetail(accountId: Long, seriesId: Int, services: VodServices, onPlay: (PlayRequest) -> Unit, onOpenOther: (Int) -> Unit = {}) {
    val t = LocalTheme.current
    val favs = com.borealis.tv.ui.common.LocalFavs.current
    val scope = rememberCoroutineScope()
    var retry by remember { mutableStateOf(0) }
    val info by produceState<SeriesInfo?>(null, seriesId) {
        value = withContext(Dispatchers.IO) { services.catalog.seriesById(accountId, seriesId)?.let { SeriesInfo(it.name, it.poster, it.plot) } }
    }
    // null = loading, empty = none, failure = error text
    val episodes by produceState<Result<List<Episode>>?>(null, seriesId, retry) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val a = services.user.account(accountId) ?: error("compte introuvable")
                val pass = services.password(accountId) ?: error("mot de passe introuvable")
                services.client.seriesEpisodes(a, pass, seriesId)
            }
        }
    }
    var favorite by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    LaunchedEffect(seriesId) { favorite = withContext(Dispatchers.IO) { seriesId in services.user.favoriteIds(accountId, Kind.SERIES) } }
    var season by remember(seriesId) { mutableStateOf<Int?>(null) }
    val target = remember { FocusRequester() }
    val seasonChip = remember { FocusRequester() }
    val list = rememberLazyListState()
    val plays = LocalPlaybackCount.current
    // null until read: the screen must not pick an episode before it knows what was watched
    val watched by produceState<List<ResumeEntry>?>(null, seriesId, plays) {
        if (plays > 0) kotlinx.coroutines.delay(300) // the player writes the position in the background as it closes
        value = withContext(Dispatchers.IO) { services.user.resumeEntries(accountId, Kind.SERIES, 5_000) }
    }
    val s = info ?: return
    val similarSeries by produceState<List<Poster>>(emptyList(), seriesId) { value = withContext(Dispatchers.IO) { services.catalog.similarSeries(accountId, seriesId, 24).map { Poster(it.seriesId, it.name, it.poster, it.rating) } } }
    if (panel == Panel.Info) {
        val shownEps = episodes?.getOrNull().orEmpty()
        InfoPanel(
            s.title, s.plot ?: "Pas de synopsis.",
            listOfNotNull(
                "Saisons" to shownEps.map { it.season }.distinct().size.toString(), "Épisodes" to shownEps.size.toString(),
            ).filter { it.second != "0" },
        ) { panel = null }
        return
    }
    if (panel == Panel.Similar) {
        SimilarPanel("Séries similaires", similarSeries, Kind.SERIES, { panel = null }) { panel = null; onOpenOther(it) }
        return
    }
    val eps = episodes?.getOrNull().orEmpty().sortedWith(compareBy({ it.season }, { it.number }))
    val seasons = eps.map { it.season }.distinct()
    val openId = watched?.let { w -> WatchMarks.episodeToOpen(eps.map { it.id }, w) }
    val shownSeason = season ?: eps.firstOrNull { it.id == openId }?.season ?: seasons.firstOrNull()
    val shown = eps.filter { it.season == shownSeason }
    val targetId = shown.firstOrNull { it.id == openId }?.id ?: shown.firstOrNull()?.id
    val progress = watched.orEmpty().associate { it.itemId to it.resume }
    LaunchedEffect(eps.isNotEmpty() && watched != null, shownSeason, openId) {
        if (eps.isEmpty() || watched == null) return@LaunchedEffect
        list.scrollToItem(shown.indexOfFirst { it.id == targetId }.coerceAtLeast(0))
        androidx.compose.runtime.withFrameNanos {}
        runCatching { target.requestFocus() }
    }

    // Blocking: builds the request of one episode (URL, resume position) with the URLs of all episodes for previous / next.
    fun episodeRequest(e: Episode, list: List<Episode>): PlayRequest? {
        val a = services.user.account(accountId); val pass = services.password(accountId)
        if (a == null || pass == null) return null
        val refs = list.mapNotNull { x ->
            val id = x.id.toIntOrNull() ?: return@mapNotNull null
            EpisodeRef(x.id, x.season, x.number, x.title, services.client.streamUrl(a, pass, Kind.SERIES, id, x.ext))
        }
        val me = refs.firstOrNull { it.id == e.id } ?: return null
        val start = services.user.loadResume(accountId, Kind.SERIES, e.id)?.startMs ?: 0L
        return PlayRequest(Kind.SERIES, e.id, "${s.title} · S${e.season}E${e.number} ${e.title}", me.url, null, start, seriesId, s.title, refs)
    }

    fun play(e: Episode) = scope.launch {
        val r = withContext(Dispatchers.IO) { episodeRequest(e, eps) }
        if (r != null) onPlay(r)
    }

    Row(Modifier.fillMaxSize().padding(start = 36.dp, top = 36.dp, end = 36.dp), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
        Column(Modifier.width(220.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PosterCard(Poster(seriesId, s.title, s.poster))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BasicText(s.title, style = tvStyle(color = t.text, fontSize = 24.sp, fontWeight = FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
            BasicText(s.plot ?: "", style = tvStyle(color = t.textDim, fontSize = 12.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                com.borealis.tv.ui.common.MediaAction(
                    if (favorite) "Dans mes favoris" else "Favoris", if (favorite) com.borealis.tv.ui.common.ActionIcon.HeartFilled else com.borealis.tv.ui.common.ActionIcon.Heart, primary = false,
                ) { scope.launch { favorite = withContext(Dispatchers.IO) { services.user.toggleFavorite(accountId, Kind.SERIES, seriesId) }; favs?.refresh(Kind.SERIES) } }
                com.borealis.tv.ui.common.MediaAction("Infos", com.borealis.tv.ui.common.ActionIcon.Info, primary = false) { panel = Panel.Info }
                if (similarSeries.isNotEmpty()) com.borealis.tv.ui.common.MediaAction("Similaires", com.borealis.tv.ui.common.ActionIcon.Similar, primary = false) { panel = Panel.Similar }
            }
            when {
                episodes == null -> BasicText("Chargement des épisodes…", style = tvStyle(color = t.textDim, fontSize = 12.sp))
                episodes!!.isFailure -> {
                    BasicText("Impossible de charger les épisodes", style = tvStyle(color = Color(0xFFFF7A7A), fontSize = 12.sp))
                    Box(Modifier.width(260.dp)) { Button("Réessayer", primary = true) { retry++ } }
                }
                eps.isEmpty() -> BasicText("Aucun épisode", style = tvStyle(color = t.textDim, fontSize = 12.sp))
                else -> {
                    LazyRow(Modifier.focusProperties { onEnter = { seasonChip.requestFocus() } }.focusGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 14.dp)) {
                        items(seasons, key = { it }) { n ->
                            val shape = RoundedCornerShape(20.dp)
                            BasicText(
                                "Saison $n",
                                style = tvStyle(color = if (n == shownSeason) t.onFill else t.text, fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                modifier = (if (n == shownSeason) Modifier.focusRequester(seasonChip) else Modifier).focusHighlight(shape, 1.05f).then(if (n == shownSeason) Modifier.clip(shape).background(t.fill) else Modifier.glass(shape))
                                    .clickable { season = n }.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }
                    }
                    var first by remember { mutableStateOf(false) } // the remote is on the first episode: Up goes to the seasons
                    LazyColumn(Modifier.fillMaxSize().testTag("episodes").fadeEdges().onPreviewKeyEvent { e ->
                        if (e.key == Key.DirectionLeft || e.key == Key.DirectionRight) true
                        else if (e.key == Key.DirectionUp && first) { if (e.type == KeyEventType.KeyDown) runCatching { seasonChip.requestFocus() }; true }
                        else false
                    }, state = list, verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 40.dp, top = 6.dp)) {
                        items(shown, key = { it.id }) { e ->
                            EpisodeRow(e, progress[e.id], (if (e.id == targetId) Modifier.focusRequester(target) else Modifier).onFocusChanged { if (it.hasFocus) first = e.id == shown.first().id }) { play(e) }
                        }
                    }
                }
            }
        }
    }
}

/** One episode: a check once watched, a bar and the position while in progress. */
@Composable
private fun EpisodeRow(e: Episode, resume: Resume?, modifier: Modifier, onClick: () -> Unit) {
    val t = LocalTheme.current
    val shape = RoundedCornerShape(12.dp)
    val done = resume?.watched == true
    Column(modifier.fillMaxWidth().focusHighlight(shape, 1.02f).glass(shape).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BasicText(if (done) "✓" else "${e.number}", style = tvStyle(color = t.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold), modifier = Modifier.width(26.dp))
            BasicText(e.title, style = tvStyle(color = if (done) t.textDim else t.text, fontSize = 9.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (resume != null) {
                BasicText(
                    if (done) "Vu" else "En cours · ${formatTime(resume.positionMs)}",
                    style = tvStyle(color = if (done) t.textDim else t.accent, fontSize = 8.sp, fontWeight = FontWeight.SemiBold),
                )
            }
        }
        if (resume != null && !done) {
            Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.15f))) {
                Box(Modifier.fillMaxWidth(resume.fraction.coerceAtLeast(0.02f)).height(3.dp).background(t.accent))
            }
        }
    }
}

/** "Plus d'infos": the full synopsis and every fact the provider gives, over the whole screen. Back closes it. */
@Composable
private fun InfoPanel(title: String, plot: String, facts: List<Pair<String, String>>, onClose: () -> Unit) {
    val t = LocalTheme.current
    androidx.activity.compose.BackHandler(onBack = onClose)
    val close = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { close.requestFocus() } }
    Column(Modifier.fillMaxSize().padding(start = 40.dp, top = 24.dp, end = 40.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = tvStyle(color = t.text, fontSize = 22.sp, fontWeight = FontWeight.Bold))
        BasicText(plot, maxLines = 7, overflow = TextOverflow.Ellipsis, style = tvStyle(color = t.textDim, fontSize = 12.sp).copy(lineHeight = 18.sp), modifier = Modifier.width(600.dp))
        Column(Modifier.width(600.dp).glass(RoundedCornerShape(18.dp)).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            facts.forEach { (k, v) ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    BasicText(k, modifier = Modifier.width(110.dp), style = tvStyle(color = t.textDim, fontSize = 11.sp))
                    BasicText(v, maxLines = 2, overflow = TextOverflow.Ellipsis, style = tvStyle(color = t.text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold))
                }
            }
        }
        Box(Modifier.focusRequester(close)) { com.borealis.tv.ui.common.MediaAction("Fermer", com.borealis.tv.ui.common.ActionIcon.Restart, primary = false, stacked = false) { onClose() } }
    }
}

/** "Films / Séries similaires": titles of the same category, best rated first. OK opens one. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SimilarPanel(title: String, items: List<Poster>, kind: Kind, onClose: () -> Unit, onOpen: (Int) -> Unit) {
    val t = LocalTheme.current
    androidx.activity.compose.BackHandler(onBack = onClose)
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    val favs = com.borealis.tv.ui.common.LocalFavs.current
    Column(Modifier.fillMaxSize().padding(start = 24.dp, top = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        BasicText(title, style = tvStyle(color = t.text, fontSize = 22.sp, fontWeight = FontWeight.Bold), modifier = Modifier.padding(start = 16.dp))
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides com.borealis.tv.ui.shell.wholeItemSteps(16.dp, 16.dp, 1)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(start = 16.dp, end = 40.dp, top = 12.dp, bottom = 12.dp)) {
            items(items, key = { it.id }) { p ->
                Box(Modifier.width(138.dp)) {
                    PosterCard(p, if (p.id == items.first().id) Modifier.focusRequester(first) else Modifier, width = 138.dp, favorite = favs?.has(kind, p.id) == true) { onOpen(p.id) }
                }
            }
        }
        }
    }
}
