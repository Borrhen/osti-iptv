@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.borealis.tv.ui.search

import com.borealis.tv.ui.shell.fadeEdges
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.borealis.tv.AppContainer
import com.borealis.tv.model.Channel
import com.borealis.tv.player.PlayRequest
import com.borealis.tv.ui.common.ChannelTile
import com.borealis.tv.ui.live.LiveEngine
import com.borealis.tv.ui.shell.TvTextField
import com.borealis.tv.ui.shell.wholeItemSteps
import com.borealis.tv.ui.theme.LocalTheme
import com.borealis.tv.ui.theme.tvStyle
import com.borealis.tv.ui.vod.MovieDetail
import com.borealis.tv.ui.vod.Poster
import com.borealis.tv.ui.vod.PosterCard
import com.borealis.tv.ui.vod.SeriesDetail
import com.borealis.tv.ui.vod.VodServices
import com.borealis.tv.model.Kind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private class Found(val channels: List<Channel>, val movies: List<Poster>, val series: List<Poster>) {
    val empty get() = channels.isEmpty() && movies.isEmpty() && series.isEmpty()
}

/**
 * One search over everything: channels, films and series, answered as you type (a short pause after the last key) and
 * kept apart by kind. Titles that start with what was typed come first.
 */
@Composable
fun SearchScreen(
    accountId: Long, c: AppContainer, vod: VodServices, engine: LiveEngine, covered: Boolean,
    onPlayLive: (Channel, List<Channel>) -> Unit, onPlayVod: (PlayRequest) -> Unit,
) {
    val t = LocalTheme.current
    var query by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable { mutableStateOf<Int?>(null) }          // the film or series page that is open
    var openSeries by rememberSaveable { mutableStateOf(false) }
    var lastRow by rememberSaveable { mutableStateOf<String?>(null) }    // the tile that opened it: Back lands on it
    var lastId by rememberSaveable { mutableStateOf(0) }

    // A channel played from here borrows the shared live player: stop it when the full-screen player closes
    DisposableEffect(engine) { onDispose { engine.release() } }
    var wasCovered by remember { mutableStateOf(false) }
    LaunchedEffect(covered) { if (wasCovered && !covered) engine.release(); wasCovered = covered }

    val id = open
    if (id != null) {
        BackHandler { open = null }
        if (openSeries) SeriesDetail(accountId, id, vod, onPlayVod) { open = it } else MovieDetail(accountId, id, vod, onPlayVod) { open = it }
        return
    }

    // at every letter, no waiting: channels show first, films and series follow. A new letter abandons what is left to read,
    // and the previous answers stay on screen meanwhile
    val found by produceState<Found?>(null, accountId, query) {
        val q = query.trim()
        if (q.isEmpty()) { value = null; return@produceState }
        val before = value
        val channels = withContext(Dispatchers.IO) { c.catalog.searchChannels(accountId, q, 24) }
        value = Found(channels, before?.movies.orEmpty(), before?.series.orEmpty())
        val movies = withContext(Dispatchers.IO) { c.catalog.searchMovies(accountId, q, 30).map { Poster(it.streamId, it.name, it.poster, it.rating) } }
        value = Found(channels, movies, before?.series.orEmpty())
        val series = withContext(Dispatchers.IO) { c.catalog.searchSeries(accountId, q, 30).map { Poster(it.seriesId, it.name, it.poster, it.rating) } }
        value = Found(channels, movies, series)
    }
    val favs = com.borealis.tv.ui.common.LocalFavs.current
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (lastRow == null) runCatching { field.requestFocus() } }
    // from the menu the remote goes to the field
    val entry = com.borealis.tv.ui.shell.LocalContentEntry.current
    DisposableEffect(field) { entry.focus = field; onDispose { if (entry.focus === field) entry.focus = null } }
    var group by remember { mutableStateOf<String?>(null) } // the group of results under the remote
    var inResults by remember { mutableStateOf(false) }
    // Back from the results goes to the field, before going to the menu
    BackHandler(enabled = inResults) { runCatching { field.requestFocus() } }

    Column(Modifier.fillMaxSize().padding(start = 28.dp, top = 28.dp, end = 28.dp).testTag("search")) {
        com.borealis.tv.ui.common.PageTitle("Recherche")
        Box(Modifier.padding(top = 12.dp).width(640.dp)) {
            TvTextField(query, { query = it }, modifier = Modifier.focusRequester(field).testTag("search_field"), hint = "Une chaîne, un film, une série…", ime = ImeAction.Search)
        }
        val f = found
        when {
            query.isBlank() -> BasicText("Appuie sur OK pour écrire. Les résultats apparaissent au fil de la frappe.", style = tvStyle(color = t.textDim, fontSize = 9.sp), modifier = Modifier.padding(top = 22.dp))
            f == null -> Box(Modifier.fillMaxSize())
            f.empty -> BasicText("Aucun résultat pour « ${query.trim()} »", style = tvStyle(color = t.textDim, fontSize = 10.sp), modifier = Modifier.padding(top = 22.dp))
            else -> LazyColumn(Modifier.fillMaxSize().testTag("search_results").fadeEdges().onFocusChanged { inResults = it.hasFocus }.onPreviewKeyEvent { e ->
                // Up from the first group goes to the field
                val first = if (f.channels.isNotEmpty()) "tv" else if (f.movies.isNotEmpty()) "films" else "series"
                if (e.key != Key.DirectionUp || group != first) return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyDown) runCatching { field.requestFocus() }
                true
            }, contentPadding = PaddingValues(top = 14.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (f.channels.isNotEmpty()) item(key = "tv") {
                    Group("TV en direct", f.channels.size, onFocus = { group = "tv" }) {
                        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides wholeItemSteps(12.dp, 10.dp, 1)) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
                                items(f.channels, key = { it.streamId }) { ch ->
                                    Box(Modifier.width(300.dp)) {
                                        ChannelTile(ch, favorite = favs?.has(Kind.LIVE, ch.streamId) == true, onLongClick = { favs?.toggle(Kind.LIVE, ch.streamId) }) { onPlayLive(ch, f.channels) }
                                    }
                                }
                            }
                        }
                    }
                }
                if (f.movies.isNotEmpty()) item(key = "films") {
                    Group("Films", f.movies.size, onFocus = { group = "films" }) {
                        Posters(f.movies, Kind.MOVIE, "films", lastRow, lastId, { lastRow = null }) { row, tile -> lastRow = row; lastId = tile; openSeries = false; open = tile }
                    }
                }
                if (f.series.isNotEmpty()) item(key = "series") {
                    Group("Séries", f.series.size, onFocus = { group = "series" }) {
                        Posters(f.series, Kind.SERIES, "series", lastRow, lastId, { lastRow = null }) { row, tile -> lastRow = row; lastId = tile; openSeries = true; open = tile }
                    }
                }
            }
        }
    }
}

@Composable
private fun Group(title: String, count: Int, onFocus: () -> Unit, content: @Composable () -> Unit) {
    val t = LocalTheme.current
    Column(Modifier.onFocusChanged { if (it.hasFocus) onFocus() }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(com.borealis.tv.ui.common.shelfTitle("$title  ·  $count"), style = tvStyle(color = t.accent, fontSize = 18.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(start = 4.dp))
        content()
    }
}

@Composable
private fun Posters(items: List<Poster>, kind: Kind, row: String, restoreRow: String?, restoreId: Int, onRestored: () -> Unit, onOpen: (String, Int) -> Unit) {
    val favs = com.borealis.tv.ui.common.LocalFavs.current
    val state = rememberLazyListState()
    val target = remember { FocusRequester() }
    val focusId = if (restoreRow == row) restoreId else null
    LaunchedEffect(focusId) {
        if (focusId == null) return@LaunchedEffect
        val i = items.indexOfFirst { it.id == focusId }
        if (i >= 0) { state.scrollToItem(i); delay(150); runCatching { target.requestFocus() } }
        onRestored()
    }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides wholeItemSteps(14.dp, 10.dp, 1)) {
        LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)) {
            items(items, key = { it.id }) { p ->
                PosterCard(p, if (p.id == focusId) Modifier.focusRequester(target) else Modifier, width = 138.dp, favorite = favs?.has(kind, p.id) == true, onLongClick = { favs?.toggle(kind, p.id) }) { onOpen(row, p.id) }
            }
        }
    }
}
