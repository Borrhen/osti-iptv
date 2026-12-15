@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.borealis.tv.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.togetherWith
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.focusable
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.borealis.tv.data.CatalogRepository
import com.borealis.tv.ui.shell.Section
import com.borealis.tv.ui.shell.drawSectionIcon
import com.borealis.tv.ui.shell.focusHighlight
import com.borealis.tv.ui.shell.label
import com.borealis.tv.ui.shell.wholeItemSteps
import com.borealis.tv.ui.theme.LocalTheme
import com.borealis.tv.ui.theme.glass
import com.borealis.tv.ui.theme.tvStyle
import com.borealis.tv.ui.vod.Poster
import com.borealis.tv.ui.vod.PosterCard
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun key(rail: Rail, card: Card) = rail.title + "|" + card.id

/** The focused title as a soft, dark, full-screen backdrop: a tiny decode stretched up is its own blur, and costs nothing. */
@Composable
private fun Backdrop(card: Card?, dim: Float = 0.78f) {
    val t = LocalTheme.current
    if (card == null) return
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current).data(card.image).size(48, 72).build(), contentDescription = null,
        contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(), alpha = 0.55f,
    )
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(t.bgDark.copy(alpha = dim * 0.7f), t.bgDark.copy(alpha = dim)))))
}

@Composable
private fun Kicker(card: Card) {
    val t = LocalTheme.current
    BasicText((if (card.series) "SÉRIE" else "FILM") + "  ·  " + card.band.uppercase(), style = tvStyle(color = t.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp))
}

/** Restores the focus on the tile that opened a page, once the style is back on screen. */
@Composable
private fun RestoreFocus(state: BillboardState, target: FocusRequester, before: suspend () -> Unit = {}) {
    LaunchedEffect(Unit) {
        if (state.lastKey == null) return@LaunchedEffect
        before(); delay(90); runCatching { target.requestFocus() }
        state.lastKey = null
    }
}

/**
 * "Galerie": one wide shelf of large posters in the middle of the screen, the focused one slightly raised, its own picture
 * softly filling the background behind. Title, kind and rating underneath.
 */
@Composable
fun Gallery(accountId: Long, catalog: CatalogRepository, state: BillboardState, onOpen: (Card) -> Unit) {
    val t = LocalTheme.current
    val rails = rememberRails(accountId, catalog, state)
    if (rails.isNullOrEmpty()) return
    val all = remember(rails) { rails.flatMap { r -> r.cards.map { r to it } }.distinctBy { it.second.id } }
    var focused by remember { mutableStateOf(all.first().second) }
    val list = rememberLazyListState()
    val back = remember { FocusRequester() }
    RestoreFocus(state, back) { val i = all.indexOfFirst { state.lastKey == key(it.first, it.second) }; if (i >= 0) list.scrollToItem(i) }
    Box(Modifier.fillMaxSize().testTag("gallery")) {
        Backdrop(focused)
        Column(Modifier.fillMaxSize().padding(top = 34.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            BasicText("À LA UNE", style = tvStyle(color = t.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp), modifier = Modifier.padding(start = 40.dp))
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides wholeItemSteps(24.dp, 40.dp, 1)) {
                    LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(24.dp), contentPadding = PaddingValues(horizontal = 40.dp, vertical = 24.dp)) {
                        items(all, key = { it.second.id }) { (rail, card) ->
                            Box(Modifier.width(176.dp)) {
                                PosterCard(
                                    Poster(card.id, card.title, card.image),
                                    Modifier.then(if (state.lastKey == key(rail, card)) Modifier.focusRequester(back) else Modifier).onFocusChanged { if (it.hasFocus) focused = card },
                                ) { state.lastKey = key(rail, card); onOpen(card) }
                            }
                        }
                    }
                }
            }
            Column(Modifier.padding(start = 40.dp, bottom = 34.dp, end = 40.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Kicker(focused)
                BasicText(focused.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = tvStyle(color = t.text, fontSize = 34.sp, fontWeight = FontWeight.Bold))
            }
        }
    }
}

/**
 * "Vitrine": the title under the remote large on the left (picture, name, kind), a grid of posters on the right to browse.
 */
@Composable
fun Showpiece(accountId: Long, catalog: CatalogRepository, state: BillboardState, onOpen: (Card) -> Unit) {
    val t = LocalTheme.current
    val rails = rememberRails(accountId, catalog, state)
    if (rails.isNullOrEmpty()) return
    val all = remember(rails) { rails.flatMap { r -> r.cards.map { r to it } }.distinctBy { it.second.id } }
    var focused by remember { mutableStateOf(all.first().second) }
    val grid = rememberLazyGridState()
    val back = remember { FocusRequester() }
    RestoreFocus(state, back) { val i = all.indexOfFirst { state.lastKey == key(it.first, it.second) }; if (i >= 0) grid.scrollToItem(i) }
    Row(Modifier.fillMaxSize().padding(start = 28.dp, top = 28.dp, bottom = 28.dp).testTag("showpiece"), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        val shape = RoundedCornerShape(26.dp)
        Box(Modifier.weight(0.9f).fillMaxHeight().clip(shape).background(t.surface)) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(focused.image).size(560, 840).build(), contentDescription = null,
                contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.88f))))
            Column(Modifier.align(Alignment.BottomStart).padding(22.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Kicker(focused)
                BasicText(focused.title, maxLines = 3, overflow = TextOverflow.Ellipsis, style = tvStyle(color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold))
            }
        }
        LazyVerticalGrid(
            GridCells.Fixed(4), Modifier.weight(1.6f).fillMaxHeight(), state = grid,
            contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp, end = 28.dp, start = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(all, key = { it.second.id }) { (rail, card) ->
                PosterCard(
                    Poster(card.id, card.title, card.image),
                    Modifier.then(if (state.lastKey == key(rail, card)) Modifier.focusRequester(back) else Modifier).onFocusChanged { if (it.hasFocus) focused = card },
                ) { state.lastKey = key(rail, card); onOpen(card) }
            }
        }
    }
}

/**
 * "Salon": the time and the date large, three big glass doors to Live TV, Films and Séries, and one shelf of picks underneath.
 * Calm, with the first thing the eye reads being the clock.
 */
@Composable
fun Lounge(accountId: Long, catalog: CatalogRepository, state: BillboardState, onGo: (Section) -> Unit, onOpen: (Card) -> Unit) {
    val t = LocalTheme.current
    val rails = rememberRails(accountId, catalog, state)
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(15_000) } }
    val hour = remember(now / 60_000) { SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(now)) }
    val date = remember(now / 3_600_000) { SimpleDateFormat("EEEE d MMMM", Locale.FRANCE).format(Date(now)).replaceFirstChar { it.uppercase() } }
    val greeting = remember(now / 3_600_000) { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY).let { if (it < 5) "Bonne nuit" else if (it < 12) "Bonjour" else if (it < 18) "Bon après-midi" else "Bonsoir" } }
    val picks = rails?.flatMap { r -> r.cards.map { r to it } }?.distinctBy { it.second.id }.orEmpty()
    val first = remember { FocusRequester() }
    val back = remember { FocusRequester() }
    RestoreFocus(state, back)
    Column(Modifier.fillMaxSize().padding(start = 40.dp, top = 30.dp).testTag("lounge"), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column {
            BasicText(hour, style = tvStyle(brush = Brush.horizontalGradient(listOf(t.text, t.accent)), fontSize = 76.sp))
            BasicText("$greeting  ·  $date", style = tvStyle(color = t.textDim, fontSize = 18.sp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            listOf(Section.LIVE, Section.MOVIES, Section.SERIES).forEachIndexed { i, s ->
                val shape = RoundedCornerShape(22.dp)
                Column(
                    Modifier.width(190.dp).then(if (i == 0) Modifier.focusRequester(first) else Modifier).focusHighlight(shape, 1.05f).glass(shape, strong = true)
                        .clickable { onGo(s) }.padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Canvas(Modifier.size(38.dp)) { drawSectionIcon(s, t.accent) }
                    BasicText(s.label, style = tvStyle(color = t.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold))
                }
            }
        }
        if (picks.isNotEmpty()) {
            BasicText("Pour ce soir", style = tvStyle(color = t.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(top = 4.dp))
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides wholeItemSteps(14.dp, 6.dp, 1)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)) {
                    items(picks, key = { it.second.id }) { (rail, card) ->
                        PosterCard(Poster(card.id, card.title, card.image), Modifier.then(if (state.lastKey == key(rail, card)) Modifier.focusRequester(back) else Modifier)) { state.lastKey = key(rail, card); onOpen(card) }
                    }
                }
            }
        }
    }
}

/**
 * "Éditorial": the title of the picked film or series written huge in outline across the top, its poster tilted on the right,
 * a strip of what comes next, and a ribbon of the shelves scrolling along the bottom. Left / Right pick the next title, Up / Down
 * jump from shelf to shelf, OK opens the page. Left on the first title goes on to the banner.
 */
@Composable
fun Editorial(accountId: Long, catalog: CatalogRepository, state: BillboardState, onOpen: (Card) -> Unit) {
    val t = LocalTheme.current
    val rails = rememberRails(accountId, catalog, state)
    if (rails.isNullOrEmpty()) return
    val all = remember(rails) { rails.flatMap { r -> r.cards.map { r to it } }.distinctBy { it.second.id } }
    var index by remember(all) { mutableStateOf(state.lastKey?.let { k -> all.indexOfFirst { key(it.first, it.second) == k }.takeIf { it >= 0 } } ?: 0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(all) {
        if (state.lastKey == null) return@LaunchedEffect
        delay(250); runCatching { focus.requestFocus() }; state.lastKey = null
    }
    val (rail, card) = all[index.coerceIn(0, all.lastIndex)]
    val ink = t.bgDark

    fun railStart(r: Rail) = all.indexOfFirst { it.first === r }
    Box(
        Modifier.fillMaxSize().testTag("editorial").focusRequester(focus)
            .onKeyEvent { e ->
                val k = e.key
                if (k == androidx.compose.ui.input.key.Key.DirectionCenter || k == androidx.compose.ui.input.key.Key.Enter) {
                    if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyUp) { state.lastKey = key(rail, card); onOpen(card) }
                    return@onKeyEvent true
                }
                if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onKeyEvent false
                when (k) {
                    androidx.compose.ui.input.key.Key.DirectionRight -> { if (index < all.lastIndex) { index++; true } else true }
                    androidx.compose.ui.input.key.Key.DirectionLeft -> if (index > 0) { index--; true } else false
                    androidx.compose.ui.input.key.Key.DirectionDown -> { val next = rails.indexOf(rail) + 1; if (next < rails.size) { index = railStart(rails[next]); true } else false }
                    androidx.compose.ui.input.key.Key.DirectionUp -> { val i = rails.indexOf(rail); val start = railStart(rail); index = if (index > start) start else if (i > 0) railStart(rails[i - 1]) else 0; true }
                    else -> false
                }
            }
            .focusable(),
    ) {
        // The title, huge, as ghost lettering, as wide as the screen allows
        androidx.compose.animation.Crossfade(card.title, Modifier.fillMaxWidth().padding(start = 22.dp, top = 8.dp), animationSpec = androidx.compose.animation.core.tween(220), label = "title") { title ->
            val size = (1250f / title.length.coerceAtLeast(7)).coerceIn(54f, 170f)
            BasicText(
                title.uppercase(), maxLines = 1, softWrap = false, overflow = TextOverflow.Clip,
                style = tvStyle(fontSize = size.sp).copy(
                    fontFamily = com.borealis.tv.ui.theme.Fonts.now.strong,
                    // ghost lettering: a stroked outline shows the overlaps of variable fonts, a fading fill does not
                    brush = Brush.verticalGradient(listOf(t.accent.copy(alpha = 0.60f), t.accent.copy(alpha = 0.07f))), letterSpacing = (-3).sp, lineHeight = (size * 1.0f).sp,
                ),
            )
        }
        // The poster, tilted, with a glow the colour of the accent
        Box(Modifier.align(Alignment.CenterEnd).padding(end = 56.dp, top = 40.dp).size(width = 260.dp, height = 390.dp)) {
            Box(Modifier.fillMaxSize().drawBehind { drawCircle(Brush.radialGradient(listOf(t.accent.copy(alpha = 0.32f), Color.Transparent)), radius = size.maxDimension * 0.85f) })
            androidx.compose.animation.Crossfade(card.image, Modifier.fillMaxSize().graphicsLayer { rotationZ = 4f }, animationSpec = androidx.compose.animation.core.tween(220), label = "poster") { url ->
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(url).size(520, 780).build(), contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)).background(t.surface),
                )
            }
        }
        // The words
        Column(Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 118.dp).width(420.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BasicText((if (card.series) "SÉRIE" else "FILM") + "  ·  " + rail.title.uppercase(), style = tvStyle(color = t.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp))
            BasicText(card.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = tvStyle(color = t.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold))
            BasicText("${index + 1} sur ${all.size}  ·  ◀ ▶ titres  ·  ▲ ▼ rayons", style = tvStyle(color = t.textDim, fontSize = 13.sp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                BasicText("▶  OUVRIR", style = tvStyle(color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold), modifier = Modifier.clip(RoundedCornerShape(50)).background(t.accent).padding(horizontal = 22.dp, vertical = 10.dp))
                BasicText("OK", style = tvStyle(color = t.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold), modifier = Modifier.border(2.dp, t.accent, RoundedCornerShape(50)).padding(horizontal = 18.dp, vertical = 8.dp))
            }
        }
        // What comes next
        Row(Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = 68.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in index until minOf(all.size, index + 8)) {
                val c = all[i].second
                Box(Modifier.size(width = 46.dp, height = 69.dp).clip(RoundedCornerShape(10.dp)).background(t.surface).then(if (i == index) Modifier.border(2.dp, t.accent, RoundedCornerShape(10.dp)) else Modifier.graphicsLayer { alpha = 0.62f })) {
                    AsyncImage(model = ImageRequest.Builder(LocalContext.current).data(c.image).size(92, 138).build(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
        }
        // The ribbon of the shelves, scrolling slowly
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val ribbonStyle = tvStyle(color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        val one = remember(rails) { rails.joinToString("  ✦  ") { it.title.uppercase() } + "  ✦  " }
        val oneWidth = remember(one, ribbonStyle) { measurer.measure(one, ribbonStyle, maxLines = 1, softWrap = false).size.width.toFloat() }
        val ribbonClock = androidx.compose.animation.core.rememberInfiniteTransition(label = "ribbon")
        val turn by ribbonClock.animateFloat(
            0f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(38_000, easing = androidx.compose.animation.core.LinearEasing)), label = "turn",
        )
        Box(Modifier.align(Alignment.BottomStart).padding(bottom = 20.dp).fillMaxWidth().height(36.dp).background(t.accent).clip(RoundedCornerShape(0.dp))) {
            BasicText(
                one.repeat(4), maxLines = 1, softWrap = false, style = ribbonStyle,
                modifier = Modifier.align(Alignment.CenterStart).wrapContentWidth(align = Alignment.Start, unbounded = true).graphicsLayer { translationX = -turn * oneWidth },
            )
        }
    }
}

/**
 * "Projection": the home of the cinema look, as designed. The shelf of the title under the remote, its name large, rating / year /
 * length / genre, two lines of synopsis, Lecture and Ma liste; one single row of posters below (the title on the poster); and the
 * colour of the poster as a light on the wall behind. Up / Down move between the row and the buttons.
 */
@Composable
fun Projection(accountId: Long, catalog: CatalogRepository, vod: com.borealis.tv.ui.vod.VodServices, state: BillboardState, tileStyle: String = "wide", onOpen: (Card) -> Unit) {
    val t = LocalTheme.current
    val rails = rememberRails(accountId, catalog, state)
    if (rails.isNullOrEmpty()) {
        // only the very first time: a word rather than a black screen
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { if (rails == null) BasicText("Préparation de l'accueil…", style = tvStyle(color = t.textDim, fontSize = 13.sp)) }
        return
    }
    val appear = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, androidx.compose.animation.core.tween(240)) }
    // the two charts, films then series: one row on screen at a time, Down and Up change it
    val charts = remember(rails) { rails.filter { it.title == TOP_FILMS || it.title == TOP_SERIES } }
    if (charts.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            BasicText("Aucun titre de cette liste ne correspond à l'accueil : français ou anglais, thriller, mystère, crime ou drame.", style = tvStyle(color = t.textDim, fontSize = 12.sp))
        }
        return
    }
    val chips = remember { listOf(FocusRequester(), FocusRequester()) } // the Films / Séries switch
    var row by remember { mutableStateOf(charts.indexOfFirst { r -> r.cards.any { state.lastKey == key(r, it) } }.coerceAtLeast(0)) }
    val shownRow = row.coerceIn(0, charts.lastIndex)
    val kept = remember { IntArray(2) } // kept when fresher cards arrive: the remote stays where it was
    // each row keeps its place
    val all = remember(charts, shownRow) { charts[shownRow].let { r -> r.cards.distinctBy { it.series to it.id }.map { r to it } } }
    var idx by remember(shownRow, all.size) { mutableStateOf(all.indexOfFirst { state.lastKey == key(it.first, it.second) }.takeIf { it >= 0 } ?: kept[shownRow.coerceAtMost(1)].coerceIn(0, all.lastIndex)) }
    val (rail, card) = all[idx.coerceIn(0, all.lastIndex)]
    val list = rememberLazyListState()
    val back = remember { FocusRequester() }   // where the focus lands: the poster just left, or the first one
    var onRow by remember { mutableStateOf(false) } // the remote is on the posters
    val ambient = com.borealis.tv.ui.theme.LocalAmbient.current
    val context = LocalContext.current
    RestoreFocus(state, back) { val i = all.indexOfFirst { state.lastKey == key(it.first, it.second) }; if (i >= 0) { list.scrollToItem(i); idx = i } }
    LaunchedEffect(card.series, card.id) {
        delay(350) // nothing is redrawn behind while the remote is running along the row
        if (tileStyle in CAROUSEL_STYLES) ambient.image = card.image
        ambient.tint = com.borealis.tv.ui.theme.dominantColor(context, card.image, card.id)
    }

    // Year, kind and genre come with the card: written the instant the remote moves, never loaded after
    val detail = listOfNotNull(card.year.takeIf { it > 0 }?.toString(), card.genre).joinToString("  ")

    // From the menu the remote goes to the row of posters, not to the buttons
    val entry = com.borealis.tv.ui.shell.LocalContentEntry.current
    androidx.compose.runtime.DisposableEffect(back) { entry.focus = back; onDispose { if (entry.focus === back) entry.focus = null } }
    Column(Modifier.fillMaxSize().graphicsLayer { alpha = appear.value }.testTag("projection")) {
        // the zone above the row: its own height, so a long title can never push the buttons under the tiles
        Column(Modifier.weight(1f).padding(start = 28.dp, top = 12.dp).width(560.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // one size, one line, in a box of fixed height: whatever the title (or its alphabet), nothing below ever moves
            Box(Modifier.height(44.dp), contentAlignment = Alignment.CenterStart) {
                BasicText(
                    displayTitle(card.title), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = tvStyle(color = t.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        .copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.65f), androidx.compose.ui.geometry.Offset(0f, 2f), 12f)),
                )
            }
            // one line says what the title is, the same for every tile style
            BasicText(
                listOfNotNull(card.year.takeIf { it > 0 }?.toString(), card.genre).joinToString("   "),
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = tvStyle(color = t.textDim, fontSize = 12.sp),
            )
        }
        // the switch sits on the row it commands: Up and Down move one level, Left and Right choose the chart
        Box(Modifier.padding(start = 28.dp, bottom = 2.dp)) {
            if (charts.size > 1) ChartSwitch(charts.map { if (it.title == TOP_SERIES) "Séries" else "Films" }, shownRow, chips, down = back, onRow = { onRow }) { row = it }
            else TopLine(if (rail.title == TOP_SERIES) "Séries en ${MONTH.lowercase()}" else "Films en ${MONTH.lowercase()}")
        }
        Box(Modifier.onFocusChanged { onRow = it.hasFocus }) {
        if (tileStyle in CAROUSEL_STYLES) BigCarousel(
            style = tileStyle,
            rows = remember(charts) { charts.map { r -> r.cards.distinctBy { it.series to it.id } } },
            names = remember(charts) { charts.map { r -> when (r.title) { TOP_FILMS -> "Films en ${MONTH.lowercase()}"; TOP_SERIES -> "Séries en ${MONTH.lowercase()}"; else -> r.title } } },
            row = shownRow, indexOf = { r -> if (r == shownRow) idx else kept[r.coerceAtMost(1)] }, back = back, up = if (charts.size > 1) chips[shownRow] else FocusRequester.Default,
            detail = detail,
            onIndex = { i -> idx = i; kept[shownRow.coerceAtMost(1)] = i },
            onOpen = { i -> state.lastKey = key(all[i].first, all[i].second); onOpen(all[i].second) },
        ) else
        Column(Modifier.fillMaxWidth()) {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides wholeItemSteps(26.dp, 22.dp, 1)) {
                val focusedIndex = all.indexOfFirst { it.second.id == card.id && it.second.series == card.series }
                LazyRow(
                    state = list, horizontalArrangement = Arrangement.spacedBy(if (tileStyle == "arc") 14.dp else 26.dp),
                    contentPadding = PaddingValues(start = 34.dp, end = 30.dp, top = if (tileStyle == "wide") 30.dp else 14.dp, bottom = if (tileStyle == "wide") 40.dp else 34.dp),
                ) {
                    itemsIndexed(all, key = { _, e -> e.second.series.toString() + e.second.id }) { index, (r, c) ->
                        val here = index == focusedIndex
                        val big = tileStyle == "wide"
                        val alpha by androidx.compose.animation.core.animateFloatAsState(if (here) 1f else if (tileStyle == "arc") 0.75f else 0.62f, androidx.compose.animation.core.tween(160), label = "dim")
                        val d = index - focusedIndex
                        val arc = if (tileStyle == "arc") Modifier.graphicsLayer {
                            val a = kotlin.math.abs(d).coerceAtMost(3)
                            val sc = 1f - 0.09f * a
                            scaleX = sc; scaleY = sc; rotationY = (-d * 13f).coerceIn(-39f, 39f); cameraDistance = 14f * density
                            translationY = a * 7.dp.toPx()
                        } else Modifier
                        // "big": nothing moves in the row, the chosen poster is simply the same picture, larger (drawn over the gap, above its neighbours)
                        Box(Modifier.width(if (big) 112.dp else 122.dp).zIndex(if (here) 1f else 0f).then(arc).graphicsLayer { this.alpha = alpha }) {
                            PosterCard(
                                Poster(c.id, c.title, c.image, c.rating), width = if (big) 112.dp else 122.dp, focusScale = if (big) 1.3f else 0f,
                                showTitle = tileStyle == "plain" || (tileStyle == "arc" && here),
                                modifier = Modifier.then(if (state.lastKey == key(r, c) || (state.lastKey == null && r === all.first().first && c.id == all.first().second.id)) Modifier.focusRequester(back) else Modifier).onFocusChanged { if (it.hasFocus) idx = index },
                            ) { state.lastKey = key(r, c); onOpen(c) }
                        }
                    }
                }
            }
        }
        }
    }
}

/**
 * "Top 20": the two charts side by side, just above their row. Left / Right change chart at once, OK too; Down goes
 * into the row, Up to the menu. The open one carries the gold badge.
 */
@Composable
private fun ChartSwitch(names: List<String>, open: Int, chips: List<FocusRequester>, down: FocusRequester, onRow: () -> Boolean, onPick: (Int) -> Unit) {
    val t = LocalTheme.current
    // the switch is reached from the posters only: coming down from the menu goes straight to them
    var here by remember { mutableStateOf(false) }
    Row(Modifier.onFocusChanged { here = it.hasFocus }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        names.forEachIndexed { i, name -> androidx.compose.runtime.key(i) { // its own identity, so coming back lands on the same chip
            var focused by remember { mutableStateOf(false) }
            val on = i == open
            val shape = RoundedCornerShape(10.dp)
            Row(
                Modifier.focusRequester(chips[i]).focusProperties { canFocus = onRow() || here }.onFocusChanged { focused = it.isFocused }.testTag("chart_$i")
                    .onPreviewKeyEvent { e ->
                        val press = e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown
                        val to = when (e.key) {
                            androidx.compose.ui.input.key.Key.DirectionLeft -> i - 1
                            androidx.compose.ui.input.key.Key.DirectionRight -> i + 1
                            androidx.compose.ui.input.key.Key.DirectionDown -> { if (press) runCatching { down.requestFocus() }; return@onPreviewKeyEvent true }
                            else -> return@onPreviewKeyEvent false
                        }
                        // choosing a chart puts the remote straight on its posters: no extra step down
                        if (press && to in names.indices) { onPick(to); runCatching { down.requestFocus() } }
                        true
                    }
                    .clip(shape).background(if (focused) Color.White.copy(alpha = 0.16f) else if (on) Color.White.copy(alpha = 0.08f) else Color.Transparent)
                    .border(if (focused) 2.dp else 1.dp, if (focused) t.accent else if (on) Color.White.copy(alpha = 0.18f) else Color.Transparent, shape)
                    .clickable { onPick(i); runCatching { down.requestFocus() } }.padding(horizontal = 9.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BasicText(
                    "TOP 20", maxLines = 1, style = tvStyle(color = if (on) Color(0xFF1B1308) else t.textDim, fontSize = 8.sp, fontWeight = FontWeight.Bold),
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(if (on) Color(0xFFDDB86A) else Color.White.copy(alpha = 0.10f)).padding(horizontal = 5.dp, vertical = 2.dp),
                )
                BasicText(java.util.Calendar.getInstance().get(java.util.Calendar.YEAR).let { y -> if (name == "Séries") "$name 2023-$y" else "$name $y" }, maxLines = 1, style = tvStyle(color = if (on || focused) t.text else t.textDim, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal))
            }
        } }
    }
}

/** A square "Top 20" badge and what it ranks. */
@Composable
private fun TopLine(label: String) {
    val t = LocalTheme.current
    val ink = Color(0xFF1B1308)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Column(
            Modifier.clip(RoundedCornerShape(4.dp)).background(Brush.verticalGradient(listOf(Color(0xFFF7E6B6), Color(0xFFC29A4B)))).padding(horizontal = 5.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText("TOP", maxLines = 1, style = tvStyle(color = ink, fontSize = 6.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp))
            BasicText("20", maxLines = 1, style = tvStyle(color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold))
        }
        BasicText(label, maxLines = 1, style = tvStyle(color = t.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
    }
}

/** The vertical move between two charts: the new one rises (or drops) into place while the old one steps back and fades. */
private fun <S> androidx.compose.animation.AnimatedContentTransitionScope<S>.rowChange(direction: Int): androidx.compose.animation.ContentTransform {
    val ease = androidx.compose.animation.core.FastOutSlowInEasing
    fun <T> move() = androidx.compose.animation.core.tween<T>(420, easing = ease)
    val enter = androidx.compose.animation.slideInVertically(move()) { h -> direction * h / 2 } +
        androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(300, delayMillis = 60)) + androidx.compose.animation.scaleIn(move(), initialScale = 0.94f)
    val exit = androidx.compose.animation.slideOutVertically(move()) { h -> -direction * h / 3 } +
        androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(170)) + androidx.compose.animation.scaleOut(move(), targetScale = 0.94f)
    return (enter togetherWith exit).using(androidx.compose.animation.SizeTransform(clip = false))
}

/**
 * The carousel of the start screen. One line takes the focus as a whole: Left / Right change the title, Down and Up change
 * the chart. The chart above is named over the line, the one below waits underneath with the tops of its posters.
 */
@Composable
private fun BigCarousel(
    style: String, rows: List<List<Card>>, names: List<String>, row: Int, indexOf: (Int) -> Int, back: FocusRequester, up: FocusRequester, detail: String,
    onIndex: (Int) -> Unit, onOpen: (Int) -> Unit,
) {
    val t = LocalTheme.current
    var hasFocus by remember { mutableStateOf(false) }
    val cards = rows[row]
    val last = cards.lastIndex
    val index = indexOf(row).coerceIn(0, last)
    val context = LocalContext.current
    LaunchedEffect(index, cards) { listOf(index + 1, index - 1, index + 2).forEach { i -> cards.getOrNull(i)?.let { com.borealis.tv.ui.vod.prepareSmartPoster(context, it.image) } } }
    val small = 112.dp; val bigH = when (style) { "hand" -> 344.dp; "netflix" -> 310.dp; else -> 200.dp }
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().height(bigH).testTag("carousel")
                .focusRequester(back).onFocusChanged { hasFocus = it.hasFocus }.focusProperties { this.up = up }.focusable()
                .onKeyEvent { e ->
                    val down = e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown
                    when (e.key) {
                        androidx.compose.ui.input.key.Key.DirectionRight -> { if (down && index < last) onIndex(index + 1); true }
                        androidx.compose.ui.input.key.Key.DirectionLeft -> { if (down && index > 0) onIndex(index - 1); true }
                        androidx.compose.ui.input.key.Key.DirectionDown -> true // the bottom of the screen
                        androidx.compose.ui.input.key.Key.DirectionCenter, androidx.compose.ui.input.key.Key.Enter, androidx.compose.ui.input.key.Key.NumPadEnter -> {
                            if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyUp) onOpen(index); true
                        }
                        else -> false
                    }
                },
        ) {
            androidx.compose.animation.AnimatedContent(row, Modifier.fillMaxSize(), transitionSpec = { rowChange(1) }, label = "charts") { r ->
                val list = rows.getOrNull(r) ?: return@AnimatedContent
                val at = indexOf(r).coerceIn(0, list.lastIndex)
                val words = if (r == row) detail else ""
                when (style) {
                    "expand" -> ExpandReel(list, at, hasFocus, words)
                    "elastic" -> ElasticReel(list, at, hasFocus, words)
                    "hand" -> HandReel(list, at, hasFocus, words)
                    "netflix" -> RankReel(list, at, hasFocus)
                    else -> Reel(list, at, hasFocus, words)
                }
            }
        }
        Box(Modifier.height(if (style == "hand" || style == "netflix") 6.dp else 22.dp))
    }
}

/** One chart's line: the opened card fixed at the left and the posters sliding past it, all driven by one position. */
@Composable
private fun Reel(cards: List<Card>, index: Int, hasFocus: Boolean, detail: String) {
    val t = LocalTheme.current
    val pos by androidx.compose.animation.core.animateFloatAsState(index.toFloat(), androidx.compose.animation.core.spring(1f, 330f, 0.002f), label = "carouselPos")
    val slotX = 34.dp; val small = 112.dp; val gap = 22.dp; val bigExtra = 208.dp; val bigW = 122.dp + bigExtra; val bigH = 200.dp
    val step = small + gap
    val last = cards.lastIndex
    val firstShown = (kotlin.math.floor(pos).toInt() - 2).coerceAtLeast(0)
    val lastShown = (kotlin.math.floor(pos).toInt() + 9).coerceAtMost(last)
    Box(Modifier.fillMaxSize()) {
        for (i in firstShown..lastShown) {
            val c = cards[i]
            androidx.compose.runtime.key(c.series, c.id) {
                val r = i - pos
                val x = when {
                    r <= 0f -> slotX + step * r
                    r < 1f -> slotX + (bigW + gap) * r
                    else -> slotX + bigW + gap + step * (r - 1f)
                }
                Box(
                    Modifier.width(small).offset(x = x, y = (bigH - small * 1.5f) / 2)
                        .graphicsLayer { alpha = if (r < 0f) (1f + r * 1.9f).coerceIn(0f, 1f) else 1f },
                ) { PosterCard(Poster(c.id, c.title, c.image, c.rating), width = small, showTitle = false) }
            }
        }
        // the large card: fixed, its content melts into the next one
        androidx.compose.animation.Crossfade(targetState = index, animationSpec = androidx.compose.animation.core.tween(160), modifier = Modifier.offset(x = slotX).zIndex(1f), label = "bigCard") { i ->
            val c = cards[i.coerceIn(0, last)]
            PosterCard(
                Poster(c.id, c.title, c.image, c.rating), width = 122.dp, wideExtra = bigExtra, wideHeight = bigH, forceFocused = hasFocus, showTitle = false,
                wideInfo = {
                    Column(
                        Modifier.align(Alignment.CenterStart).absoluteOffset(x = 208.dp).width(112.dp).height(bigH).padding(top = 30.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        BasicText(displayTitle(c.title), maxLines = 4, overflow = TextOverflow.Ellipsis, style = tvStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold).copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, androidx.compose.ui.geometry.Offset(0f, 1f), 6f)))
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            if (i == index && detail.isNotBlank()) BasicText(detail, maxLines = 2, overflow = TextOverflow.Ellipsis, style = tvStyle(color = Color(0xFFF1D9A0), fontSize = 10.sp).copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, androidx.compose.ui.geometry.Offset(0f, 1f), 5f)))
                            BasicText(if (c.series) "Série" else "Film", style = tvStyle(color = t.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold))
                        }
                    }
                },
            ) {}
        }
    }
}
