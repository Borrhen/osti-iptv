@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.borealis.tv.ui.live

import com.borealis.tv.ui.shell.fadeEdges
import com.borealis.tv.ui.shell.fadeSides
import com.borealis.tv.ui.theme.glass
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import com.borealis.tv.ui.theme.tvStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.borealis.tv.data.CatalogRepository
import com.borealis.tv.data.UserRepository
import com.borealis.tv.model.Category
import com.borealis.tv.model.Channel
import com.borealis.tv.model.Kind
import com.borealis.tv.ui.common.ChannelTile
import com.borealis.tv.ui.shell.TvTextField
import com.borealis.tv.ui.shell.focusHighlight
import com.borealis.tv.ui.theme.LocalTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PAGE = 60
/** Virtual category: the user's favourite channels. */
const val FAV = "__fav__"
/** Virtual category: the channels watched the longest. */
const val TOP = "__top__"

/**
 * Categories, then the channels of the chosen one (paged, 60 at a time, search on top), then the preview.
 * OK on a channel plays it small on the right; OK again on it opens it full screen ([onPlay]). [covered]: the full-screen
 * player is on top, so the preview stops (one connection at a time). [lastLive]: the channel the player was on when closed.
 */
@Composable
fun AllChannels(
    accountId: Long, user: UserRepository, catalog: CatalogRepository, onPlay: (Channel, List<Channel>) -> Unit,
    source: LiveSource? = null, covered: Boolean = false, lastLive: Int? = null,
    engine: LiveEngine = remember { LiveEngine() },
    /** "classic": categories, list, preview. "banner": categories across the top, big preview. "stage": picture and programme above a ribbon of channels. */
    style: String = "classic",
) {
    val stage = style == "stage"
    val banner = style == "banner"
    // Leaving the section ends the stream
    DisposableEffect(engine) { onDispose { engine.release() } }
    val t = LocalTheme.current
    val categories by produceState<List<Category>>(emptyList(), accountId) { value = withContext(Dispatchers.IO) { listOf(Category(FAV, "★  Favoris"), Category(TOP, "Les plus regardées")) + catalog.categories(accountId, Kind.LIVE) } }
    var selected by remember { mutableStateOf<String?>(FAV) } // the section always opens on the favourites
    var query by rememberSaveable { mutableStateOf("") }

    val items = remember { mutableStateListOf<Channel>() }
    var loaded by remember { mutableStateOf(false) }
    var end by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    fun shownLines() = list.layoutInfo.visibleItemsInfo.map { it.index }
    fun firstShown() = list.firstVisibleItemIndex
    suspend fun showLine(i: Int) { list.scrollToItem(i) }
    var here by remember { mutableStateOf(0) } // place of the channel under the remote
    var preview by remember { mutableStateOf<Channel?>(null) }
    val previewRow = remember { FocusRequester() }
    // Zapping in full screen: the preview follows at once (hidden), so coming back shows the same channel without a reload
    LaunchedEffect(lastLive) {
        if (!covered || lastLive == null || lastLive == preview?.streamId) return@LaunchedEffect
        items.firstOrNull { it.streamId == lastLive }?.let { preview = it }
    }
    val favState = com.borealis.tv.ui.common.LocalFavs.current
    // Taking a channel off the favourites: the remote goes to the next one (nothing starts playing)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var stillHeld by remember { mutableStateOf(false) }
    var nextId by remember { mutableStateOf<Int?>(null) }
    val nextRow = remember { FocusRequester() }
    val firstCategory = remember { FocusRequester() }
    val searchBox = remember { FocusRequester() }
    var onFirstLine by remember { mutableStateOf(false) }
    val selectedCategory = remember { FocusRequester() }
    var inChannels by remember { mutableStateOf(false) }
    // Back climbs one level at a time: channel (or search) -> categories -> start screen (the shell's Back)
    androidx.activity.compose.BackHandler(enabled = !covered && inChannels) {
        runCatching { selectedCategory.requestFocus() }.onFailure { runCatching { firstCategory.requestFocus() } }
    }
    val favoriteCount by produceState(0, accountId, favState?.live) { value = withContext(Dispatchers.IO) { catalog.favoriteChannels(accountId).size } }
    // Right from the categories lands in the channel list (on the channel being previewed if it is on screen), not on the search
    val entry = remember { FocusRequester() }
    val entryIndex by remember {
        androidx.compose.runtime.derivedStateOf {
            val shown = shownLines()
            val chosen = items.indexOfFirst { it.streamId == preview?.streamId }
            if (chosen in shown) chosen else firstShown()
        }
    }
    // Back from full screen: the playing channel takes the remote in the very frame the player leaves, so it is never
    // seen anywhere else. The list is brought to that channel beforehand, while still hidden under the player.
    LaunchedEffect(covered, preview) {
        if (!covered) return@LaunchedEffect
        val i = items.indexOfFirst { it.streamId == preview?.streamId }
        if (i >= 0 && i !in shownLines()) showLine((i - 2).coerceAtLeast(0))
    }
    var wasCovered by remember { mutableStateOf(false) }
    // Asked twice in a row, with no picture drawn between the two: the first request only brings the remote into the
    // section, which sends it to the spot it remembers (the categories); the second, from inside, lands on the channel
    fun toPlaying() = repeat(2) {
        // gone from the list (taken off the favourites in the player): the first channel on screen instead
        if (runCatching { previewRow.requestFocus() }.isFailure) runCatching { entry.requestFocus() }
    }
    DisposableEffect(covered) {
        if (covered) wasCovered = true else if (wasCovered) toPlaying() // in the very frame the player leaves
        onDispose {}
    }
    LaunchedEffect(covered) {
        if (covered || !wasCovered) return@LaunchedEffect
        wasCovered = false
        repeat(6) { if (!inChannels) toPlaying(); androidx.compose.runtime.withFrameNanos {} } // should the frame above not have taken
    }
    // Opening the section lands in the category list.
    LaunchedEffect(categories.isNotEmpty()) { if (categories.isNotEmpty()) runCatching { firstCategory.requestFocus() } }

    // New category or new query: start again from page 0 (search is debounced so typing does not hit the database per key).
    LaunchedEffect(selected, query, if (selected == FAV) favState?.live else null) {
        loaded = false; end = false
        val first = withContext(Dispatchers.IO) {
            if (query.isNotBlank()) catalog.searchChannels(accountId, query.trim(), 200)
            else if (selected == FAV) catalog.favoriteChannels(accountId)
            else if (selected == TOP) user.topChannels(accountId, 24)
            else selected?.let { catalog.channels(accountId, it, PAGE, 0) }.orEmpty()
        }
        items.clear(); items.addAll(first)
        end = query.isNotBlank() || selected == FAV || selected == TOP || first.size < PAGE
        loaded = true
    }
    LoadMoreWhenNearEnd({ shownLines().lastOrNull() ?: -1 }, items.size, end, loaded) {
        val cat = selected
        if (cat != null && cat != FAV && cat != TOP && query.isBlank()) {
            val more = withContext(Dispatchers.IO) { catalog.channels(accountId, cat, PAGE, items.size) }
            items.addAll(more)
            if (more.size < PAGE) end = true
        }
    }

    // one line of the list, or one card of the ribbon: same remote rules everywhere
    @Composable
    fun Entry(index: Int, c: Channel) {
        val chosen = c.streamId == preview?.streamId
        val modifier = (if (chosen) Modifier.focusRequester(previewRow) else Modifier).then(if (index == entryIndex) Modifier.focusRequester(entry) else Modifier)
            .then(if (c.streamId == nextId) Modifier.focusRequester(nextRow) else Modifier)
            .onFocusChanged { if (it.hasFocus) { onFirstLine = index == 0; here = index } }
        val favorite = favState?.has(Kind.LIVE, c.streamId) == true
        val hold = {
            if (selected == FAV && query.isBlank()) {
                stillHeld = true
                val next = items.getOrNull(index + 1) ?: items.getOrNull(index - 1)
                scope.launch {
                    if (next != null) {
                        nextId = next.streamId
                        androidx.compose.runtime.withFrameNanos {}
                        runCatching { nextRow.requestFocus() }
                    } else runCatching { selectedCategory.requestFocus() }
                    favState?.toggle(Kind.LIVE, c.streamId)
                }
            } else favState?.toggle(Kind.LIVE, c.streamId)
            Unit
        }
        val open = { if (chosen) onPlay(c, items.toList()) else preview = c }
        if (stage) com.borealis.tv.ui.common.RibbonCard(c, index + 1, modifier, favorite = favorite, previewing = chosen, onLongClick = hold, onClick = open)
        else ChannelTile(c, modifier, favorite = favorite, previewing = chosen, compact = true, onLongClick = hold, onClick = open)
    }

    // Left goes back to the category, Up from the first line to the search field
    val listKeys = Modifier.onPreviewKeyEvent { e ->
        val down = e.type == KeyEventType.KeyDown
        when {
            e.key == Key.DirectionUp && onFirstLine -> { if (down) runCatching { searchBox.requestFocus() }; true }
            e.key == Key.DirectionLeft -> { if (down && !banner) runCatching { selectedCategory.requestFocus() }.onFailure { runCatching { firstCategory.requestFocus() } }; true }
            e.key == Key.DirectionRight -> true
            else -> false
        }
    }
    val ribbonKeys = Modifier.onPreviewKeyEvent { e ->
        val down = e.type == KeyEventType.KeyDown
        when {
            e.key == Key.DirectionUp -> { if (down) runCatching { selectedCategory.requestFocus() }.onFailure { runCatching { searchBox.requestFocus() } }; true }
            e.key == Key.DirectionDown -> true
            e.key == Key.DirectionLeft && here == 0 -> true
            e.key == Key.DirectionRight && here >= items.lastIndex -> true
            else -> false
        }
    }

    @Composable
    fun Lines(modifier: Modifier) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides com.borealis.tv.ui.shell.wholeItemSteps(8.dp, 8.dp, 2)) {
            LazyColumn(
                modifier.testTag("channel_grid").fadeEdges().then(listKeys), state = list,
                contentPadding = PaddingValues(top = 8.dp, bottom = 40.dp, start = 6.dp, end = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                itemsIndexed(items, key = { _, c -> c.streamId }) { index, c -> Entry(index, c) }
            }
        }
    }

    val emptyText = if (query.isNotBlank()) "Aucun résultat" else if (selected == FAV) "Aucun favori : maintiens OK sur une chaîne pour en ajouter" else if (selected == TOP) "Aucune chaîne regardée pour l'instant" else "Aucune chaîne dans cette catégorie"

    @Composable
    fun Category(i: Int, c: Category, modifier: Modifier, centred: Boolean = false) {
        val shape = RoundedCornerShape(if (centred) 50.dp else 12.dp)
        BasicText(
            if (c.id == FAV && favoriteCount > 0) "${c.name}  ($favoriteCount)" else c.name, maxLines = if (centred) 1 else 2, overflow = TextOverflow.Ellipsis,
            style = tvStyle(color = if (c.id == selected && query.isBlank()) t.accent else t.text, fontSize = if (centred) 9.sp else 8.sp, fontWeight = if (c.id == selected) FontWeight.Bold else FontWeight.SemiBold),
            modifier = modifier.then(if (i == 0) Modifier.focusRequester(firstCategory) else Modifier).then(if (c.id == selected) Modifier.focusRequester(selectedCategory) else Modifier)
                .focusHighlight(shape, if (centred) 1.06f else 1.03f).then(if (c.id == selected && query.isBlank()) Modifier.glass(shape) else Modifier.clip(shape))
                .clickable { query = ""; selected = c.id }.padding(horizontal = if (centred) 13.dp else 10.dp, vertical = 7.dp),
        )
    }

    @Composable
    fun Middle(modifier: Modifier) {
        Column(modifier.onFocusChanged { inChannels = it.hasFocus }) {
            Box(Modifier.fillMaxWidth().height(HeaderHeight).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                TvTextField(query, { query = it }, modifier = Modifier.focusRequester(searchBox), hint = "Rechercher une chaîne", ime = ImeAction.Search)
            }
            if (loaded && items.isEmpty()) {
                BasicText(
                    emptyText,
                    style = tvStyle(color = t.textDim, fontSize = 9.sp), modifier = Modifier.padding(top = 24.dp),
                )
            }
            Lines(Modifier.fillMaxSize())
        }
    }

    if (stage) Column(Modifier.fillMaxSize().padding(start = 28.dp, top = 12.dp, end = 28.dp).onPreviewKeyEvent { e ->
        if (!stillHeld || (e.key != Key.DirectionCenter && e.key != Key.Enter && e.key != Key.NumPadEnter)) return@onPreviewKeyEvent false
        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) { stillHeld = false; false } else true
    }) {
        fun toRibbon() = runCatching { if (items.isEmpty()) Unit else entry.requestFocus() }
        val chips = rememberLazyListState()
        Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.lazy.LazyRow(
                state = chips, modifier = Modifier.weight(1f).fadeSides(chips, 40.dp).onPreviewKeyEvent { e ->
                    if (e.key == Key.DirectionDown) { if (e.type == KeyEventType.KeyDown) toRibbon(); true } else false
                },
                horizontalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 5.dp),
            ) {
                itemsIndexed(categories, key = { _, c -> c.id }) { i, c -> Category(i, c, Modifier, centred = true) }
            }
            Box(Modifier.width(230.dp).padding(start = 10.dp).onPreviewKeyEvent { e ->
                if (e.key == Key.DirectionDown) { if (e.type == KeyEventType.KeyDown) toRibbon(); true } else false
            }) {
                TvTextField(query, { query = it }, modifier = Modifier.focusRequester(searchBox), hint = "Rechercher", ime = ImeAction.Search)
            }
        }
        val at = items.indexOfFirst { it.streamId == preview?.streamId }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp).height(270.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            PreviewVideo(preview, source, engine, !covered, Modifier.width(480.dp))
            OnAir(preview, at + 1, favorite = preview?.let { favState?.has(Kind.LIVE, it.streamId) } == true, source = source, modifier = Modifier.weight(1f).fillMaxHeight())
        }
        Box(Modifier.fillMaxWidth().padding(top = 4.dp).onFocusChanged { inChannels = it.hasFocus }) {
            if (loaded && items.isEmpty()) BasicText(emptyText, style = tvStyle(color = t.textDim, fontSize = 11.sp), modifier = Modifier.padding(top = 24.dp, start = 6.dp))
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides com.borealis.tv.ui.shell.wholeItemSteps(48.dp, 48.dp, 1)) {
                androidx.compose.foundation.lazy.LazyRow(
                    Modifier.fillMaxWidth().fadeSides(list, 44.dp).testTag("channel_grid").then(ribbonKeys), state = list,
                    horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                ) {
                    itemsIndexed(items, key = { _, c -> c.streamId }) { index, c -> Entry(index, c) }
                }
            }
        }
    } else if (banner) Column(Modifier.fillMaxSize().padding(start = 28.dp, top = 14.dp, end = 20.dp).onPreviewKeyEvent { e ->
        // the OK still held after a long press must not act on whatever got the remote next
        if (!stillHeld || (e.key != Key.DirectionCenter && e.key != Key.Enter && e.key != Key.NumPadEnter)) return@onPreviewKeyEvent false
        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) { stillHeld = false; false } else true
    }) {
        // the categories across the top; Down goes into the channels
        androidx.compose.foundation.lazy.LazyRow(
            Modifier.fillMaxWidth().onPreviewKeyEvent { e ->
                if (e.key == Key.DirectionDown) { if (e.type == KeyEventType.KeyDown) runCatching { if (items.isEmpty()) searchBox.requestFocus() else entry.requestFocus() }; true } else false
            },
            horizontalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(vertical = 6.dp, horizontal = 6.dp),
        ) {
            itemsIndexed(categories, key = { _, c -> c.id }) { i, c -> Category(i, c, Modifier, centred = true) }
        }
        Row(Modifier.fillMaxSize()) {
            Middle(Modifier.width(520.dp).fillMaxHeight())
            PreviewPanel(
                preview, favorite = preview?.let { favState?.has(Kind.LIVE, it.streamId) } == true, source = source, engine = engine, playing = !covered,
                modifier = Modifier.weight(1f).padding(start = 18.dp), upcoming = 0,
            )
        }
    } else Row(Modifier.fillMaxSize().padding(start = 12.dp, top = 20.dp, end = 20.dp).onPreviewKeyEvent { e ->
        // the OK still held after a long press must not act on whatever got the remote next
        if (!stillHeld || (e.key != Key.DirectionCenter && e.key != Key.Enter && e.key != Key.NumPadEnter)) return@onPreviewKeyEvent false
        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) { stillHeld = false; false } else true
    }) {
        Column(Modifier.width(172.dp).fillMaxHeight()) {
            Box(Modifier.fillMaxWidth().height(HeaderHeight), contentAlignment = Alignment.CenterStart) {
                BasicText(com.borealis.tv.ui.common.shelfTitle("TV en direct"), maxLines = 1, style = tvStyle(color = t.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(start = 12.dp))
            }
            LazyColumn(
                Modifier.fillMaxSize().fadeEdges().onPreviewKeyEvent { e ->
                    if (e.key != Key.DirectionRight) return@onPreviewKeyEvent false
                    if (e.type == KeyEventType.KeyDown) runCatching { if (items.isEmpty()) searchBox.requestFocus() else entry.requestFocus() }
                    true
                },
                verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(top = 12.dp, bottom = 40.dp, start = 10.dp, end = 10.dp),
            ) {
                itemsIndexed(categories, key = { _, c -> c.id }) { i, c -> Category(i, c, Modifier.fillMaxWidth()) }
            }
        }
        Middle(Modifier.width(340.dp).fillMaxHeight().padding(start = 8.dp))
        PreviewPanel(
            preview, favorite = preview?.let { favState?.has(Kind.LIVE, it.streamId) } == true, source = source, engine = engine, playing = !covered,
            modifier = Modifier.weight(1f).padding(start = 12.dp),
        )
    }
}

/** Calls [load] once each time the user gets within 12 items of the end of what is loaded. */
@Composable
private fun LoadMoreWhenNearEnd(lastShown: () -> Int, size: Int, end: Boolean, loaded: Boolean, load: suspend () -> Unit) {
    LaunchedEffect(size, end, loaded) {
        if (end || !loaded) return@LaunchedEffect
        snapshotFlow { lastShown() }.collect { last ->
            if (last >= size - 12 && size > 0) { load(); return@collect }
        }
    }
}
