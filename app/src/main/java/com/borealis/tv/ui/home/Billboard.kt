@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.borealis.tv.ui.home

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.borealis.tv.data.CatalogRepository
import com.borealis.tv.data.NetflixTop
import com.borealis.tv.model.Kind
import com.borealis.tv.ui.shell.wholeItemSteps
import com.borealis.tv.ui.theme.LocalTheme
import com.borealis.tv.ui.theme.glass
import com.borealis.tv.ui.theme.tvStyle
import com.borealis.tv.ui.vod.Poster
import com.borealis.tv.ui.vod.PosterCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.random.Random

class Rail(val title: String, val cards: List<Card>)

/** The month, as written after "Top 10". */
internal val MONTH: String = java.text.SimpleDateFormat("MMMM", java.util.Locale.FRANCE).format(java.util.Date()).replaceFirstChar { it.uppercase() }
internal val TOP_FILMS = "Top 20 films $MONTH"
internal val TOP_SERIES = "Top 20 séries $MONTH"
private const val ASK_AT_MOST = 24

/** What the billboard keeps while a page covers it: the rails drawn at this start and the tile to come back to. */
class BillboardState {
    var rails by mutableStateOf<List<Rail>?>(null)
    var drawnFor = -1
    var lastKey by mutableStateOf<String?>(null)
    /** "Surprends-moi": each press draws the rails again. */
    var round by androidx.compose.runtime.mutableIntStateOf(0)
    var drawnRound = 0
    /** Film sheets already asked of the provider, by film id. */
    val meta = HashMap<Int, com.borealis.tv.xtream.VodMeta>()
}

/** The rails every alternative start screen draws from: drawn once per start (and per refreshed playlist), kept in [state]. */
@Composable
fun rememberRails(
    accountId: Long, catalog: CatalogRepository, state: BillboardState,
    /** The genre the provider's sheet gives a film, asked for the few much watched films whose category says nothing. */
    filmGenre: (suspend (Int) -> String?)? = null,
): List<Rail>? {
    val version by catalog.catalogVersion.collectAsState()
    val rails by produceState(state.rails, accountId, version, state.round) {
        if (state.drawnFor == version && state.drawnRound == state.round && state.rails != null) return@produceState
        // At the start the charts of last time show at once; they are worked out again only once a day, for next time
        val folder = withContext(Dispatchers.IO) { catalog.cacheFolder() }
        val saved = if (state.round == 0 && version == 0) withContext(Dispatchers.IO) { HomeCache.read(folder, accountId) } else null
        if (saved != null) {
            value = saved.rails; state.rails = saved.rails; state.drawnFor = version; state.drawnRound = state.round
            if (saved.day == HomeCache.today()) return@produceState
        }
        var toAsk = emptyList<Int>()
        val started = System.currentTimeMillis()
        val drawn = withContext(Dispatchers.IO) {
            val random = Random(System.nanoTime())
            val films = catalog.categories(accountId, Kind.MOVIE)
            fun cards(band: String, rows: List<Triple<Int, String, String>>, series: Boolean = false) =
                rows.shuffled(random).take(18).map { (id, title, image) -> Card(id, title, image, band, series) }
            // The two charts: French or English versions, this year's first, most watched first
            val seriesCats = catalog.categories(accountId, Kind.SERIES)
            val netflix = NetflixTop.load(catalog.cacheFolder())
            val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
            val older = state.round > 0
            fun entries(series: Boolean, strict: Boolean): List<ChartEntry> {
                val cats = (if (series) seriesCats else films)
                val names = cats.associate { it.id to it.name }
                val allowed = allowedCategories(cats).toSet()
                val out = ArrayList<ChartEntry>()
                catalog.chartRows(accountId, series, if (older) (year - 5..year).toList() else listOf(year)) { id, name, poster, category, rating, genre ->
                    if (category !in allowed || (!older && releaseYear(name) != year)) return@chartRows
                    val label = names[category].orEmpty()
                    val version = versionOf(name, label, strict) ?: return@chartRows
                    out += ChartEntry(id, name, poster, label + " " + genre.orEmpty(), rating, version)
                }
                return out
            }
            var filmEntries = entries(false, true)
            var showEntries = entries(true, true)
            if (filmEntries.isEmpty() && showEntries.isEmpty()) { filmEntries = entries(false, false); showEntries = entries(true, false) }
            // Much watched films whose category names no genre: their sheet is asked, a few at a time, and remembered
            val known = FilmGenres.read(catalog.cacheFolder())
            val unknown = filmEntries.filter { genreTier(it.genres) == null && NetflixTop.key(displayTitle(it.name)) in netflix.films }.map { it.id }
            toAsk = unknown.filterNot { it in known }.take(ASK_AT_MOST)
            val genres = known
            val withGenres = filmEntries.map { e -> genres[e.id]?.let { ChartEntry(e.id, e.name, e.poster, e.genres + " " + it, e.rating, e.version) } ?: e }
            fun cardsOf(band: String, list: List<ChartEntry>, series: Boolean) = list.map { Card(it.id, it.name, it.poster, band, series) }
            val topFilms = cardsOf(TOP_FILMS, chart(withGenres, netflix.films, year, older, random), false)
            val topShows = cardsOf(TOP_SERIES, chart(showEntries, netflix.series, year, older, random), true)
            buildList {
                add(Rail(TOP_FILMS, topFilms))
                add(Rail(TOP_SERIES, topShows))
                pickBands(films).forEach { b -> add(Rail(b.title, cards(b.title, catalog.latestPosters(accountId, b.categoryIds, 80)))) }
                add(Rail("Séries récentes", cards("Séries récentes", catalog.latestSeries(accountId, 80), series = true)))
            }.filter { it.cards.isNotEmpty() }.let { list ->
                val all = list.flatMap { it.cards }
                val films = catalog.ratings(accountId, false, all.filter { !it.series }.map { it.id })
                val shows = catalog.ratings(accountId, true, all.filter { it.series }.map { it.id })
                list.map { r -> Rail(r.title, r.cards.map { c -> Card(c.id, c.title, c.image, c.band, c.series, (if (c.series) shows else films)[c.id]) }) }
            }
        }
        withContext(Dispatchers.IO) { HomeCache.write(folder, accountId, drawn) }
        android.util.Log.i("OstiTop", "charts in ${System.currentTimeMillis() - started} ms")
        // charts already on screen are not swapped under the remote: the new ones wait for the next opening
        if (saved == null) { value = drawn; state.rails = drawn; state.drawnFor = version; state.drawnRound = state.round }
        // the sheets of much watched films without a genre are read quietly afterwards, one by one, for the next draw
        if (filmGenre != null) toAsk.forEach { id -> FilmGenres.ask(folder, listOf(id), filmGenre) }
    }
    return rails
}

/**
 * The other start screen: a large picture of the title under the remote across the top (it changes as the focus moves),
 * its name and kind on the left, and rails of posters underneath, ready to browse. OK opens the page.
 */
@Composable
fun Billboard(accountId: Long, catalog: CatalogRepository, state: BillboardState, onOpen: (Card) -> Unit) {
    val t = LocalTheme.current
    val rails = rememberRails(accountId, catalog, state)
    val list = rails
    if (list.isNullOrEmpty()) return
    var hero by remember { mutableStateOf(list.first().cards.first()) }
    val column = rememberLazyListState()
    val back = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        val key = state.lastKey ?: return@LaunchedEffect
        val r = list.indexOfFirst { rail -> rail.cards.any { key == rail.title + "|" + it.id } }
        if (r >= 0) { column.scrollToItem(r); delay(250); runCatching { back.requestFocus() } }
        state.lastKey = null
    }

    Box(Modifier.fillMaxSize().testTag("billboard")) {
        // The picture: right half, dissolving into the ground to the left and below
        Crossfade(hero.image, Modifier.align(Alignment.TopEnd).fillMaxWidth(0.62f).fillMaxHeight(0.66f), label = "hero") { url ->
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(url).size(640, 960).crossfade(false).build(),
                contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize(),
            )
        }
        Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(0.62f).fillMaxHeight(0.66f).background(Brush.horizontalGradient(listOf(t.bgDark, t.bgDark.copy(alpha = 0.55f), Color.Transparent))))
        Box(Modifier.align(Alignment.TopEnd).fillMaxWidth().fillMaxHeight(0.7f).background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to t.bgDark)))
        Column(Modifier.padding(start = 34.dp, top = 40.dp).widthIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BasicText((if (hero.series) "SÉRIE" else "FILM") + "  ·  " + hero.band.uppercase(), style = tvStyle(color = t.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp))
            BasicText(hero.title, maxLines = 3, overflow = TextOverflow.Ellipsis, style = tvStyle(color = t.text, fontSize = 40.sp, fontWeight = FontWeight.Bold))
            BasicText("OK pour ouvrir la fiche", style = tvStyle(color = t.textDim, fontSize = 14.sp), modifier = Modifier.clip(RoundedCornerShape(50)).glass(RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 6.dp))
        }
        LazyColumn(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().height(300.dp), state = column,
            contentPadding = PaddingValues(start = 24.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(list, key = { it.title }) { rail ->
                Column {
                    BasicText(rail.title, style = tvStyle(color = t.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(start = 6.dp))
                    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides wholeItemSteps(14.dp, 10.dp, 1)) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
                            items(rail.cards, key = { it.id }) { card ->
                                val mine = state.lastKey == rail.title + "|" + card.id
                                PosterCard(
                                    Poster(card.id, card.title, card.image),
                                    Modifier.then(if (mine) Modifier.focusRequester(back) else Modifier).onFocusChanged { if (it.hasFocus) hero = card },
                                ) { state.lastKey = rail.title + "|" + card.id; onOpen(card) }
                            }
                        }
                    }
                }
            }
        }
    }
}
