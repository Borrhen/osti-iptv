@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.borealis.tv.ui.vod

import com.borealis.tv.ui.shell.fadeEdges
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import com.borealis.tv.ui.shell.TvTextField
import com.borealis.tv.ui.shell.focusHighlight
import com.borealis.tv.ui.theme.glass
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import com.borealis.tv.ui.theme.tvStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.borealis.tv.model.Category
import com.borealis.tv.data.WatchMarks
import com.borealis.tv.model.Kind
import com.borealis.tv.ui.login.Button
import com.borealis.tv.ui.shell.wholeItemSteps
import com.borealis.tv.ui.theme.LocalTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PAGE = 30
internal const val CONTINUE = "Continuer la lecture"

private sealed interface FilterState {
    data object Loading : FilterState
    data object Unset : FilterState
    data class Set(val ids: kotlin.collections.Set<String>) : FilterState
}

/** The tile to put the focus back on when a detail page is closed: its row ([ROW_GRID] for the grid) and its id. */
class Restore(val row: String, val id: Int)

const val ROW_GRID = "grid"

/**
 * Moves the remote between the shelves one shelf at a time. The list scrolls the shelf under the remote to a steady spot, which leaves the
 * shelf above out of composition, so the remote could not find it and jumped to the buttons: here each shelf registers how to put the focus
 * on one of its tiles (by column), and Up / Down ask the next one, scrolling it into view first.
 */
class RowNav {
    val focusers = java.util.TreeMap<Int, (Int) -> Unit>()
}

/** What the buttons on top are set to. Held by the screen, which stays while a detail page is open, so Back finds the same results. */
class BrowseState {
    var searching by mutableStateOf(false)
    var query by mutableStateOf("")
    var sort by mutableStateOf("categories")
}

private val SORTS = listOf("categories" to "Par catégorie", "recent" to "Plus récents", "rated" to "Mieux notés", "az" to "A → Z")

/**
 * Films and Séries share this: first time a category filter, afterwards one poster row per chosen category
 * (each row loads 30 posters at a time, and only when it scrolls into view). The buttons on top search all titles and
 * sort the chosen categories (most recent, best rated, A to Z) into one grid. Closing a detail page puts the focus back
 * on the tile that opened it ([restore]).
 */
@Composable
fun VodBrowser(
    kind: Kind, accountId: Long, services: VodServices,
    loadPage: (categoryId: String, limit: Int, offset: Int) -> List<Poster>,
    loadSorted: (categoryIds: Set<String>, sort: String, limit: Int, offset: Int) -> List<Poster>,
    loadSearch: (query: String, limit: Int) -> List<Poster>,
    onOpen: (row: String, id: Int) -> Unit,
    browse: BrowseState = remember { BrowseState() },
    restore: Restore? = null,
    onRestored: () -> Unit = {},
    extraRows: List<Pair<String, () -> List<Poster>>> = emptyList(),
) {
    val t = LocalTheme.current
    var editing by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    var focusAfterSave by remember { mutableStateOf(false) }
    val filterButton = remember { androidx.compose.ui.focus.FocusRequester() }
    var searching by browse::searching
    var query by browse::query
    var sort by browse::sort
    val searchField = remember { FocusRequester() }
    val state by produceState<FilterState>(FilterState.Loading, accountId, kind, editing, reload) {
        value = withContext(Dispatchers.IO) { services.user.filter(accountId, kind) }?.let { FilterState.Set(it) } ?: FilterState.Unset
    }
    val version by services.catalog.catalogVersion.collectAsState()
    val categories by produceState<List<Category>>(emptyList(), accountId, kind, version) {
        value = withContext(Dispatchers.IO) { services.catalog.categories(accountId, kind) }
    }

    // Reloaded when the screen comes back, and after the player closes (it writes the position in the background)
    val plays = LocalPlaybackCount.current
    val marks by produceState<Map<Int, Mark>>(emptyMap(), accountId, kind, plays) {
        if (plays > 0) kotlinx.coroutines.delay(300)
        value = withContext(Dispatchers.IO) { loadMarks(services, accountId, kind) }
    }

    val shelfFavs = com.borealis.tv.ui.common.LocalFavs.current
    val favourites = shelfFavs?.let { when (kind) { Kind.LIVE -> it.live; Kind.MOVIE -> it.movies; Kind.SERIES -> it.series } }
    var removed by remember { mutableStateOf(0) }
    var held by remember { mutableStateOf<Poster?>(null) } // long press on "Continue watching"
    var backToShelves by remember { mutableStateOf(false) }
    var stillHeld by remember { mutableStateOf(false) }
    val extras by produceState<List<Pair<String, List<Poster>>>?>(null, accountId, kind, plays, favourites, version, removed) {
        if (plays > 0) kotlinx.coroutines.delay(300) // the player writes the position in the background as it closes
        value = withContext(Dispatchers.IO) { extraRows.map { it.first to it.second() }.filter { it.second.isNotEmpty() } }
    }

    val shelfScope = androidx.compose.runtime.rememberCoroutineScope()
    val st = state
    // The filter screen is gone after Valider: put the focus back in this screen rather than letting it fall to the banner.
    androidx.compose.runtime.LaunchedEffect(st, editing, focusAfterSave) {
        if (focusAfterSave && st is FilterState.Set && !editing) { runCatching { filterButton.requestFocus() }; focusAfterSave = false }
    }
    when {
        st is FilterState.Loading -> Box(Modifier.fillMaxSize())
        st is FilterState.Unset || editing -> CategoryFilter(kind, accountId, services) { editing = false; reload++; focusAfterSave = true }
        else -> {
            val chosen = categories.filter { it.id in (st as FilterState.Set).ids }
            val rows = rememberLazyListState()
            val shelves = extras.orEmpty()
            val rowKeys = shelves.map { "x-" + it.first } + chosen.map { it.id }
            LaunchedEffect(restore, chosen.size, shelves.size) {
                val i = restore?.let { r -> rowKeys.indexOf(r.row) } ?: -1
                if (i > 0) rows.scrollToItem(i)
            }
            val firstPages = remember(accountId, kind, version) { java.util.concurrent.ConcurrentHashMap<String, List<Poster>>() }
            LaunchedEffect(firstPages, chosen) {
                withContext(Dispatchers.IO) { chosen.forEach { c -> if (!firstPages.containsKey(c.id)) firstPages[c.id] = loadPage(c.id, PAGE, 0) } }
            }
            // back from a page whose tile has left its shelf (taken off the favourites there): the first title of that shelf,
            // or of the first shelf, rather than letting the remote fly up to the menu
            val gone = restore?.takeIf { r -> extras != null && r.row.startsWith("x-") && shelves.none { "x-" + it.first == r.row && it.second.any { p -> p.id == r.id } } }
            val grid = query.isNotBlank() || sort != "categories"
            val nav = remember { RowNav() }
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val firstChip = remember { FocusRequester() }
            val gridEntry = remember { FocusRequester() }
            // Down from the buttons goes back to the column left; Up from the first shelf lands on the button above; between shelves one by one
            val lastColumn = remember { IntArray(1) }
            fun move(from: Int, delta: Int, col: Int): Boolean {
                lastColumn[0] = col
                // by position, not by what is on screen: the shelf above has scrolled out of the list and is no longer there to ask;
                // a shelf with nothing in it is skipped; above the first one the focus goes back to the buttons
                val last = rows.layoutInfo.totalItemsCount - 1
                scope.launch {
                    var cand = from + delta
                    while (cand in 0..last) {
                        nav.focusers[cand]?.let { f -> f(col); return@launch }   // already there: no jump, the list follows the focus smoothly
                        rows.scrollToItem(cand)
                        repeat(30) { kotlinx.coroutines.delay(16); nav.focusers[cand]?.let { f -> f(col); return@launch } }
                        cand += delta
                    }
                    if (delta < 0) runCatching { (if (col >= 4) filterButton else firstChip).requestFocus() }
                }
                return true
            }
            LaunchedEffect(gone?.row, gone?.id) {
                if (gone == null) return@LaunchedEffect
                val at = shelves.indexOfFirst { "x-" + it.first == gone.row }.coerceAtLeast(0)
                rows.scrollToItem(at)
                repeat(40) {
                    kotlinx.coroutines.delay(50)
                    nav.focusers[at]?.let { place -> place(0); onRestored(); return@LaunchedEffect }
                }
                onRestored()
            }
            // after the question: the remote returns to the first shelf (the one it was on may be gone)
            LaunchedEffect(backToShelves, extras) {
                if (!backToShelves) return@LaunchedEffect
                kotlinx.coroutines.delay(400) // starts again when the shelves have been read anew
                nav.focusers.firstEntry()?.value?.invoke(0) ?: runCatching { firstChip.requestFocus() }
                backToShelves = false
            }
            Column(Modifier.fillMaxSize().padding(start = 28.dp, top = 28.dp).onPreviewKeyEvent { e ->
                    // the OK still held after a long press must not act on whatever got the remote next
                    if (!stillHeld || (e.key != Key.DirectionCenter && e.key != Key.Enter && e.key != Key.NumPadEnter)) return@onPreviewKeyEvent false
                    if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) { stillHeld = false; false } else true
                }) {
                Row(Modifier.fillMaxWidth().padding(end = 28.dp), horizontalArrangement = Arrangement.End, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Row(
                        Modifier.onPreviewKeyEvent { e ->
                            if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) {
                                if (grid) runCatching { gridEntry.requestFocus() } else nav.focusers.firstEntry()?.value?.invoke(lastColumn[0])
                                true
                            } else false
                        },
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        HeaderChip(if (searching) "Fermer la recherche" else "Rechercher", Modifier.focusRequester(firstChip)) {
                            searching = !searching
                            if (!searching) query = ""
                        }
                        HeaderChip("Tri : " + SORTS.first { it.first == sort }.second, Modifier.testTag("sort")) {
                            sort = SORTS[(SORTS.indexOfFirst { it.first == sort } + 1) % SORTS.size].first
                        }
                        HeaderChip("Modifier le filtre", Modifier.focusRequester(filterButton)) { editing = true }
                    }
                }
                if (searching) {
                    LaunchedEffect(Unit) { runCatching { searchField.requestFocus() } }
                    Box(Modifier.padding(top = 10.dp, end = 28.dp).width(520.dp)) {
                        TvTextField(query, { query = it }, modifier = Modifier.focusRequester(searchField).testTag("vod_search"), hint = if (kind == Kind.MOVIE) "Rechercher un film" else "Rechercher une série", ime = androidx.compose.ui.text.input.ImeAction.Search)
                    }
                }
                if (chosen.isEmpty() && !grid) {
                    BasicText("Aucune catégorie choisie", style = tvStyle(color = t.textDim, fontSize = 10.sp), modifier = Modifier.padding(top = 24.dp))
                }
                if (grid) {
                    val search = query.isNotBlank()
                    PosterGrid(
                        gridKey = if (search) "s:" + query.trim() else "o:$sort:" + chosen.joinToString(",") { it.id },
                        search = search, kind = kind, marks = marks, onOpen = { id -> onOpen(ROW_GRID, id) },
                        focusId = restore?.takeIf { it.row == ROW_GRID }?.id, onRestored = onRestored, entry = gridEntry,
                        emptyText = if (search) "Aucun résultat" else "Aucun titre",
                    ) { limit, offset ->
                        if (search) (if (offset == 0) loadSearch(query.trim(), limit) else emptyList()) else loadSorted(chosen.map { it.id }.toSet(), sort, limit, offset)
                    }
                } else if (extras != null) { // all at once: a shelf added above later would sit out of sight
                    LazyColumn(Modifier.fillMaxSize().testTag("vod_rows").fadeEdges(top = 0.dp), state = rows, contentPadding = PaddingValues(top = 34.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        itemsIndexed(shelves, key = { _, r -> "x-" + r.first }) { ri, (title, titles) ->
                            StaticRow(title, kind, titles, marks, onHold = if (title == CONTINUE) { p -> held = p } else null,
                                onRemove = if (title == CONTINUE) null else { p, _ -> stillHeld = true; shelfFavs?.toggle(kind, p.id) }, onOpen = { id -> onOpen("x-$title", id) }, restore?.takeIf { it.row == "x-$title" }?.id, onRestored, nav, ri, ::move)
                        }
                        itemsIndexed(chosen, key = { _, c -> c.id }) { ci, c ->
                            PosterRow(c.name, c.id, kind, loadPage, firstPages, marks, { id -> onOpen(c.id, id) }, restore?.takeIf { it.row == c.id }?.id, onRestored, nav, shelves.size + ci, ::move)
                        }
                    }
                }
            }
        }
    }
    held?.let { p ->
        val favourite = shelfFavs?.has(kind, p.id) == true
        // closing gives the remote back to the shelves
        fun close() { held = null; backToShelves = true }
        com.borealis.tv.ui.common.Prompt(
            CONTINUE, p.title, "", "Retirer de la liste", if (favourite) "Retirer des favoris" else "Ajouter aux favoris",
            onPrimary = {
                shelfScope.launch { withContext(Dispatchers.IO) { services.user.dismissResume(accountId, kind, p.id) }; removed++; close() }
            },
            onSecondary = { shelfFavs?.toggle(kind, p.id); close() },
            onBack = { close() }, initialPrimary = true, heldOpen = true,
        )
    }
}

@Composable
private fun HeaderChip(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) = com.borealis.tv.ui.common.Pill(label, modifier, onClick = onClick)

/** Posters in a grid: a search result or the chosen categories in one order. [load] gives a page; it is asked again near the end. */
@Composable
private fun PosterGrid(
    gridKey: String, search: Boolean, kind: Kind, marks: Map<Int, Mark>, onOpen: (Int) -> Unit,
    focusId: Int?, onRestored: () -> Unit, emptyText: String, entry: FocusRequester,
    load: (limit: Int, offset: Int) -> List<Poster>,
) {
    val t = LocalTheme.current
    // while typing, the previous answers stay until the new ones are there
    val items = remember(if (search) "search" else gridKey) { mutableStateListOf<Poster>() }
    var loaded by remember(gridKey) { mutableStateOf(false) }
    var end by remember(gridKey) { mutableStateOf(false) }
    val state = rememberLazyGridState()
    val favs = com.borealis.tv.ui.common.LocalFavs.current
    val target = remember { FocusRequester() }
    suspend fun more() {
        val page = withContext(Dispatchers.IO) { load(PAGE_GRID, items.size) }
        items.addAll(page); if (page.size < PAGE_GRID) end = true
    }
    LaunchedEffect(gridKey) {
        if (search) {
            val page = withContext(Dispatchers.IO) { load(PAGE_GRID, 0) }
            items.clear(); items.addAll(page); end = page.size < PAGE_GRID
        } else more()
        loaded = true
    }
    LaunchedEffect(state, items.size, end, loaded) {
        if (end || !loaded) return@LaunchedEffect
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }.collect { last ->
            if (last >= items.size - 12 && items.isNotEmpty()) { more(); return@collect }
        }
    }
    LaunchedEffect(focusId, loaded) {
        if (focusId == null || !loaded) return@LaunchedEffect
        var i = items.indexOfFirst { it.id == focusId }
        var guard = 0
        while (i < 0 && !end && guard++ < 12) { more(); i = items.indexOfFirst { it.id == focusId } }
        if (i >= 0) { state.scrollToItem(i); kotlinx.coroutines.delay(150); runCatching { target.requestFocus() } }
        onRestored()
    }
    if (loaded && items.isEmpty()) {
        BasicText(emptyText, style = tvStyle(color = t.textDim, fontSize = 18.sp), modifier = Modifier.padding(top = 24.dp))
        return
    }
    LazyVerticalGrid(
        GridCells.Adaptive(minSize = 150.dp), Modifier.fillMaxSize().testTag("vod_grid").fadeEdges(), state = state,
        contentPadding = PaddingValues(top = 16.dp, bottom = 40.dp, end = 28.dp, start = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        itemsIndexed(items, key = { _, p -> p.id }) { gi, p ->
            // Left / Right stay on the line
            val edges = Modifier.onPreviewKeyEvent { e ->
                if (e.key != Key.DirectionLeft && e.key != Key.DirectionRight) return@onPreviewKeyEvent false
                val shown = state.layoutInfo.visibleItemsInfo
                val column = shown.firstOrNull { it.index == gi }?.column ?: return@onPreviewKeyEvent false
                if (e.key == Key.DirectionLeft) column == 0 else column == shown.maxOf { it.column } || gi == items.lastIndex
            }
            PosterCard(
                p, edges.then(if (p.id == focusId) Modifier.focusRequester(target) else Modifier).then(if (gi == 0) Modifier.focusRequester(entry) else Modifier), width = 138.dp,
                favorite = favs?.has(kind, p.id) == true, mark = marks[p.id], onLongClick = { favs?.toggle(kind, p.id) },
            ) { onOpen(p.id) }
        }
    }
}

private const val PAGE_GRID = 40

@Composable
private fun PosterRow(
    title: String, categoryId: String, kind: Kind,
    loadPage: (categoryId: String, limit: Int, offset: Int) -> List<Poster>,
    ready: MutableMap<String, List<Poster>>,
    marks: Map<Int, Mark>,
    onOpen: (Int) -> Unit,
    focusId: Int? = null, onRestored: () -> Unit = {},
    nav: RowNav? = null, rowIndex: Int = 0, onVertical: (Int, Int, Int) -> Boolean = { _, _, _ -> false },
) {
    val t = LocalTheme.current
    val target = remember { FocusRequester() }
    val items = remember(categoryId) { mutableStateListOf<Poster>().apply { ready[categoryId]?.let { addAll(it) } } }
    var loaded by remember(categoryId) { mutableStateOf(ready.containsKey(categoryId)) }
    var end by remember(categoryId) { mutableStateOf(ready[categoryId]?.let { it.size < PAGE } == true) }
    val list = rememberLazyListState()
    val favs = com.borealis.tv.ui.common.LocalFavs.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val tiles = remember { HashMap<Int, FocusRequester>() }
    var column by remember { mutableStateOf(0) }
    androidx.compose.runtime.DisposableEffect(rowIndex) {
        val place: (Int) -> Unit = { c -> scope.launch { var waited = 0; while (!loaded && waited++ < 60) kotlinx.coroutines.delay(16); val i = c.coerceIn(0, (items.size - 1).coerceAtLeast(0)); val req = tiles.getOrPut(i) { FocusRequester() }; if (runCatching { req.requestFocus() }.isFailure) { list.scrollToItem(i); kotlinx.coroutines.delay(30); runCatching { req.requestFocus() } } } }
        nav?.focusers?.put(rowIndex, place)
        // only its own entry: when a shelf appears above, the one below has already taken this place
        onDispose { if (nav?.focusers?.get(rowIndex) === place) nav.focusers.remove(rowIndex) }
    }

    LaunchedEffect(categoryId) {
        if (loaded) return@LaunchedEffect
        val first = withContext(Dispatchers.IO) { loadPage(categoryId, PAGE, 0) }
        ready[categoryId] = first
        items.addAll(first); end = first.size < PAGE; loaded = true
    }
    LaunchedEffect(list, items.size, end, loaded) {
        if (end || !loaded) return@LaunchedEffect
        snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }.collect { last ->
            if (last >= items.size - 6 && items.isNotEmpty()) {
                val more = withContext(Dispatchers.IO) { loadPage(categoryId, PAGE, items.size) }
                items.addAll(more); if (more.size < PAGE) end = true
                return@collect
            }
        }
    }

    LaunchedEffect(focusId, loaded) {
        if (focusId == null || !loaded) return@LaunchedEffect
        var i = items.indexOfFirst { it.id == focusId }
        var guard = 0
        while (i < 0 && !end && guard++ < 12) {
            val more = withContext(Dispatchers.IO) { loadPage(categoryId, PAGE, items.size) }
            items.addAll(more); if (more.size < PAGE) end = true
            i = items.indexOfFirst { it.id == focusId }
        }
        if (i >= 0) { list.scrollToItem(i); kotlinx.coroutines.delay(150); runCatching { target.requestFocus() } }
        onRestored()
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BasicText(com.borealis.tv.ui.common.shelfTitle(title), style = tvStyle(color = t.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(start = 4.dp))
        if (loaded && items.isEmpty()) {
            BasicText("Aucun titre dans cette catégorie", style = tvStyle(color = t.textDim, fontSize = 10.sp), modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 4.dp))
        } else {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides wholeItemSteps(14.dp, 10.dp, 1)) {
            LazyRow(
                state = list, horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                modifier = Modifier.onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown && (e.key == Key.DirectionUp || e.key == Key.DirectionDown)) onVertical(rowIndex, if (e.key == Key.DirectionUp) -1 else 1, column) else (e.key == Key.DirectionLeft && column == 0) || (e.key == Key.DirectionRight && column >= items.lastIndex) },
            ) {
                itemsIndexed(items, key = { _, p -> p.id }) { idx, p ->
                    PosterCard(p, (if (p.id == focusId) Modifier.focusRequester(target) else Modifier).focusRequester(tiles.getOrPut(idx) { FocusRequester() }).onFocusChanged { if (it.hasFocus) column = idx }, width = 138.dp, favorite = favs?.has(kind, p.id) == true, mark = marks[p.id], onLongClick = { favs?.toggle(kind, p.id) }) { onOpen(p.id) }
                }
            }
            }
        }
    }
}

/** A short row that is not paged (favourites, continue watching). Hidden while empty. */
@Composable
private fun StaticRow(
    title: String, kind: Kind, list: List<Poster>, marks: Map<Int, Mark>, onHold: ((Poster) -> Unit)? = null, onRemove: ((Poster, Boolean) -> Unit)? = null, onOpen: (Int) -> Unit, focusId: Int? = null, onRestored: () -> Unit = {},
    nav: RowNav? = null, rowIndex: Int = 0, onVertical: (Int, Int, Int) -> Boolean = { _, _, _ -> false },
) {
    val t = LocalTheme.current
    val target = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val tiles = remember { HashMap<Int, FocusRequester>() }
    var column by remember { mutableStateOf(0) }
    val favs = com.borealis.tv.ui.common.LocalFavs.current
    androidx.compose.runtime.DisposableEffect(rowIndex, list) {
        val place: (Int) -> Unit = { c -> scope.launch { val i = c.coerceIn(0, list.size - 1); val req = tiles.getOrPut(i) { FocusRequester() }; if (runCatching { req.requestFocus() }.isFailure) { listState.scrollToItem(i); kotlinx.coroutines.delay(30); runCatching { req.requestFocus() } } } }
        nav?.focusers?.put(rowIndex, place)
        // only its own entry: when a shelf appears above, the one below has already taken this place
        onDispose { if (nav?.focusers?.get(rowIndex) === place) nav.focusers.remove(rowIndex) }
    }
    LaunchedEffect(focusId, list) {
        if (focusId == null) return@LaunchedEffect
        val i = list.indexOfFirst { it.id == focusId }
        if (i < 0) return@LaunchedEffect // gone: the screen places the remote itself
        listState.scrollToItem(i); kotlinx.coroutines.delay(150); runCatching { target.requestFocus() }
        onRestored()
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BasicText(com.borealis.tv.ui.common.shelfTitle(title), style = tvStyle(color = t.accent, fontSize = 20.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(start = 4.dp))
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides wholeItemSteps(14.dp, 10.dp, 1)) {
        LazyRow(
            state = listState, horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            modifier = Modifier.onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown && (e.key == Key.DirectionUp || e.key == Key.DirectionDown)) onVertical(rowIndex, if (e.key == Key.DirectionUp) -1 else 1, column) else (e.key == Key.DirectionLeft && column == 0) || (e.key == Key.DirectionRight && column >= list.lastIndex) },
        ) {
            itemsIndexed(list, key = { _, p -> p.id }) { idx, p ->
                PosterCard(p, (if (p.id == focusId) Modifier.focusRequester(target) else Modifier).focusRequester(tiles.getOrPut(idx) { FocusRequester() }).onFocusChanged { if (it.hasFocus) column = idx }, width = 138.dp, favorite = favs?.has(kind, p.id) == true, mark = marks[p.id], onLongClick = {
                    if (onHold != null) onHold(p)
                    else if (onRemove != null) scope.launch {
                        // the remote moves to the neighbour before the tile leaves the shelf
                        val next = if (idx < list.lastIndex) idx + 1 else idx - 1
                        if (next >= 0) runCatching { tiles[next]?.requestFocus() }
                        else { onVertical(rowIndex, 1, 0); kotlinx.coroutines.delay(150) }
                        onRemove(p, list.size == 1)
                    } else favs?.toggle(kind, p.id)
                }) { onOpen(p.id) }
            }
        }
        }
    }
}

/** Blocking. Marks by movie id, or by series id. */
private fun loadMarks(services: VodServices, accountId: Long, kind: Kind): Map<Int, Mark> {
    val entries = services.user.resumeEntries(accountId, kind, 5_000)
    return if (kind == Kind.SERIES) {
        WatchMarks.series(entries).mapValues { (_, e) -> Mark(e.resume.fraction, e.resume.watched, "S${e.season} É${e.number}") }
    } else {
        entries.mapNotNull { e -> e.itemId.toIntOrNull()?.let { it to Mark(e.resume.fraction, e.resume.watched) } }.toMap()
    }
}
