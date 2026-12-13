package com.borealis.tv.ui.home

import com.borealis.tv.ui.shell.focusHighlight

import androidx.compose.ui.geometry.Size

import androidx.compose.foundation.layout.size

import androidx.compose.foundation.Canvas

import androidx.compose.animation.core.animateFloatAsState

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.runtime.State
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import coil.size.Precision
import coil.size.Scale
import coil.transform.RoundedCornersTransformation
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import coil.imageLoader
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import com.borealis.tv.model.Kind
import com.borealis.tv.ui.theme.LocalTheme
import com.borealis.tv.ui.theme.Wordmark
import com.borealis.tv.ui.theme.glass
import com.borealis.tv.ui.theme.tvStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.random.Random

private val PosterWidth = 216.dp
private val PosterHeight = 324.dp
private const val PER_BAND = 8
private const val PER_BAND_MORE = 12  // after "Surprends-moi"
private const val WELL_RATED = 6.5f   // out of 10
private const val RECENT = 80        // the first draw is made among the most recently added titles of each band
private const val DEEPER = 300       // "Surprends-moi" draws among this many
private const val THRILLERS = "Thrillers bien notés"
private const val SERIES_BAND = "Séries à suspense"
private const val ARABIC_NEW = "Arabe · récents"
private const val HOLD_MS = 3_800L   // the poster in front rests this long, then the next one glides in
private const val STEPS = 45         // about 4 minutes without a press, then everything stays still
private const val AFTER_PRESS_MS = 6_000L
private const val POSTER_PX = 320      // width the posters are decoded at (216 dp on screen)
// Eases in and out without a long creeping tail (sub-pixel steps at the end of a glide read as stutter on a TV)
private val Glide = CubicBezierEasing(0.35f, 0f, 0.2f, 1f)

/** What the start screen keeps while a film page or the player covers it: the draw of this start and where the user is. */
class ShowcaseState {
    var cards: List<Card>? = null
    var index by mutableIntStateOf(0)
    var drawnFor = -1
    /** How many times "Surprends-moi" was pressed: each press draws a new, larger selection. */
    var round by mutableIntStateOf(0)
    var drawnRound = -1
    /** Set when the film page opened from here closes: the carousel takes the focus back. */
    var refocus = false
}

/**
 * Start screen, right of the banner: a 3D carousel of large posters from the user's own list, a new random selection at
 * each start. It glides by itself; Right from the banner takes control: Left / Right move, OK opens the film, Back returns to
 * the banner. The current poster lights the whole screen softly.
 */
@Composable
fun Showcase(accountId: Long, catalog: CatalogRepository, state: ShowcaseState, onOpen: (Card) -> Unit) {
    val version by catalog.catalogVersion.collectAsState()
    val cards by produceState(state.cards, accountId, version, state.round) {
        if (state.drawnFor == version && state.drawnRound == state.round && state.cards != null) return@produceState
        val surprise = state.round > 0
        value = withContext(Dispatchers.IO) {
            val films = catalog.categories(accountId, Kind.MOVIE)
            val random = Random(System.nanoTime())
            if (!surprise) {
                val bands = pickBands(films).map { it.title to catalog.latestPosters(accountId, it.categoryIds, RECENT) }
                pickCards(bands, PER_BAND, random)
            } else {
                // "Surprends-moi": well rated suspense, films and series, and the Arabic films just added
                val thrillers = catalog.ratedPosters(accountId, suspenseCategories(films), WELL_RATED, DEEPER)
                    .ifEmpty { catalog.latestPosters(accountId, suspenseCategories(films), DEEPER) }
                    .ifEmpty { catalog.ratedPosters(accountId, allowedCategories(films), 7.5f, DEEPER) }
                val seriesCats = catalog.categories(accountId, Kind.SERIES)
                val series = catalog.thrillerSeries(accountId, suspenseCategories(seriesCats), WELL_RATED, DEEPER)
                val arabic = catalog.latestPosters(accountId, arabicCategories(films), 40)
                pickCards(listOf(THRILLERS to thrillers, SERIES_BAND to series, ARABIC_NEW to arabic), PER_BAND_MORE, random, setOf(SERIES_BAND))
            }
        }
        state.cards = value; state.drawnFor = version; state.drawnRound = state.round; state.index = 0
    }
    Box(Modifier.fillMaxSize().testTag("showcase")) {
        val list = cards ?: return@Box
        if (list.size < 3) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Wordmark() }
            return@Box
        }
        Carousel(list, state, onOpen)
    }
}

@Composable
private fun Carousel(cards: List<Card>, state: ShowcaseState, onOpen: (Card) -> Unit) {
    val t = LocalTheme.current
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val surprise = remember { FocusRequester() }
    // A fresh draw spins into place
    val position = remember(cards) { Animatable(if (state.round > 0 && state.index == 0) -5f else state.index.toFloat()) }
    var byRemote by remember { mutableStateOf(false) }
    // Every poster is fetched and decoded ahead, so no decoding happens in the middle of a glide
    LaunchedEffect(cards) { cards.forEach { context.imageLoader.enqueue(posterRequest(context, it.image, 192, 288)) } } // the ambient pictures
    // It glides by itself, also while the user holds it: after a press it waits a little longer, then goes on
    var autoSteps by remember(cards) { mutableIntStateOf(0) }
    LaunchedEffect(cards, state.index) {
        if (autoSteps >= STEPS) return@LaunchedEffect
        delay(if (byRemote) AFTER_PRESS_MS else HOLD_MS)
        byRemote = false
        autoSteps++
        state.index++
    }
    // Same curve in both cases; quicker under the remote so it answers at once
    LaunchedEffect(cards, state.index) { position.animateTo(state.index.toFloat(), tween(if (byRemote) 420 else 850, easing = Glide)) }
    LaunchedEffect(Unit) { if (state.refocus) { state.refocus = false; delay(120); runCatching { focus.requestFocus() } } }
    // Only the ambient picture and the caption are recomposed when the front poster changes. The posters are composed once:
    // gliding just moves their layers, which a modest TV processor does without redrawing anything.
    val front = remember(cards) { derivedStateOf { position.value.roundToInt() } }
    fun card(i: Int) = cards[Math.floorMod(i, cards.size)]
    Ambient { card(state.index).image }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(t.bgDark.copy(alpha = 0.55f), t.bgDark.copy(alpha = 0.25f), t.bgDark.copy(alpha = 0.92f)))))

    // The open banner covers the left of this area: the stage is centred on what stays visible
    Column(
        Modifier.fillMaxSize().testTag("carousel").padding(start = 150.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.fillMaxWidth().height(PosterHeight + 20.dp).testTag("stage")
                .focusRequester(focus).onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { e ->
                    val down = e.type == KeyEventType.KeyDown
                    when (e.key) {
                        Key.DirectionRight -> { if (down) { byRemote = true; autoSteps = 0; state.index++ }; true }
                        // Both ways without end (the draw loops); Back goes to the banner
                        Key.DirectionLeft -> { if (down) { byRemote = true; autoSteps = 0; state.index-- }; true }
                        Key.DirectionUp -> true
                        Key.DirectionDown -> { if (down) runCatching { surprise.requestFocus() }; true }
                        else -> false
                    }
                }
                .clickable(remember { MutableInteractionSource() }, indication = null) { state.refocus = true; onOpen(card(state.index)) },
            contentAlignment = Alignment.Center,
        ) {
            // One still shadow and halo where the front poster sits
            Box(
                Modifier.fillMaxSize().drawWithCache {
                    val ground = Offset(size.width / 2, size.height - 6.dp.toPx())
                    val w = PosterWidth.toPx() * 1.5f
                    val shadow = Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent), ground, w / 2)
                    val centre = Offset(size.width / 2, size.height / 2)
                    val halo = Brush.radialGradient(listOf(t.accent.copy(alpha = 0.20f), Color.Transparent), centre, PosterHeight.toPx() * 0.72f)
                    onDrawBehind {
                        drawCircle(halo, PosterHeight.toPx() * 0.72f, centre)
                        scale(1f, 0.16f, pivot = ground) { drawCircle(shadow, w / 2, ground) }
                    }
                },
            )
            Stage(cards, position, front, selected = { if (focused) Math.floorMod(state.index, cards.size) else -1 })
        }
        Caption(front, ::card, focused, byRemote)
        SurpriseButton(
            count = cards.size, round = state.round,
            modifier = Modifier.padding(top = 12.dp).focusRequester(surprise).onPreviewKeyEvent { e ->
                if (e.key != Key.DirectionUp && e.key != Key.DirectionDown) return@onPreviewKeyEvent false
                if (e.key == Key.DirectionUp && e.type == KeyEventType.KeyDown) runCatching { focus.requestFocus() }
                true
            },
        ) { autoSteps = 0; byRemote = false; state.round++ }
    }
}

/** All the posters, placed around the front one. Position is read while placing, so a glide re-places layers and nothing else. */
@Composable
private fun Stage(cards: List<Card>, position: Animatable<Float, AnimationVector1D>, front: State<Int>, selected: () -> Int) {
    val t = LocalTheme.current
    Layout(
        content = {
            cards.forEachIndexed { index, c ->
                key(index) {
                    Box(
                        Modifier.drawWithCache {
                            val corner = CornerRadius(18.dp.toPx())
                            val edge = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.08f)))
                            val line = Stroke(1.dp.toPx())
                            val ring = Stroke(2.5.dp.toPx())
                            onDrawWithContent {
                                val chosen = selected() == index
                                drawRoundRect(Color(0xFF151B2B), cornerRadius = corner)
                                drawContent()
                                if (chosen) drawRoundRect(t.accent, cornerRadius = corner, style = ring)
                                else drawRoundRect(edge, cornerRadius = corner, style = line)
                            }
                        },
                    ) {
                        Poster(c.image, POSTER_PX, POSTER_PX * 3 / 2, Modifier.fillMaxSize(), rounded = true)
                    }
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val w = PosterWidth.roundToPx()
        val h = PosterHeight.roundToPx()
        val posters = measurables.map { it.measure(Constraints.fixed(w, h)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            // Placing again only when the front poster changes (draw order); each frame only the layers move
            val centre = front.value
            val n = posters.size
            val x = (constraints.maxWidth - w) / 2
            val y = (constraints.maxHeight - h) / 2
            // Shortest way round the loop from the front place
            fun around(from: Float): Float {
                var d = from % n
                if (d > n / 2f) d -= n
                if (d < -n / 2f) d += n
                return d
            }
            posters.forEachIndexed { index, poster ->
                val rank = abs(around((index - centre).toFloat()))
                if (rank > 3f) return@forEachIndexed // off stage: not drawn at all
                poster.placeWithLayer(x, y, zIndex = -rank) {
                    val d = around(index - position.value)
                    val far = abs(d)
                    // Neighbours step aside by a wide first step, then stack more tightly
                    translationX = sign(d) * (min(far, 1f) * 172.dp.toPx() + (far - 1f).coerceAtLeast(0f) * 92.dp.toPx())
                    val s = 1f - 0.22f * min(far, 1f) - 0.09f * (far - 1f).coerceAtLeast(0f)
                    scaleX = s; scaleY = s
                    rotationY = -d.coerceIn(-1f, 1f) * 34f
                    cameraDistance = 14f * density
                    // Further back = fainter against the dark ground
                    alpha = if (far > 2.4f) 0f else (1f - 0.35f * min(far, 1f) - 0.3f * (far - 1f).coerceAtLeast(0f)).coerceIn(0f, 1f)
                    compositingStrategy = CompositingStrategy.ModulateAlpha // no off-screen copy of each poster per frame
                }
            }
        }
    }
}

/** The front poster, very faint, behind everything. It changes once the glide is over, so the two never load the TV together. */
@Composable
private fun Ambient(image: () -> String) {
    val wanted = image()
    var shown by remember { mutableStateOf(wanted) }
    var before by remember { mutableStateOf<String?>(null) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(wanted) {
        if (wanted != shown) {
            delay(900)
            before = shown; shown = wanted; fade.snapTo(0f); fade.animateTo(1f, tween(500))
        }
        before = null
    }
    before?.let { Poster(it, 192, 288, Modifier.fillMaxSize(), alpha = 0.22f) }
    Poster(shown, 192, 288, Modifier.fillMaxSize().graphicsLayer { alpha = fade.value; compositingStrategy = CompositingStrategy.ModulateAlpha }, alpha = 0.22f)
}

@Composable
private fun Caption(front: State<Int>, card: (Int) -> Card, focused: Boolean, byRemote: Boolean) {
    val t = LocalTheme.current
    val c = card(front.value)
    Row(
        Modifier.padding(top = 18.dp).glass(RoundedCornerShape(50), strong = focused).padding(horizontal = 22.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(c.band.uppercase(), style = tvStyle(color = t.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp))
        BasicText(c.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 380.dp), style = tvStyle(color = t.text, fontSize = 17.sp))
        if (focused) BasicText("OK : voir", style = tvStyle(color = t.textDim, fontSize = 13.sp))
    }
}

/** "Surprends-moi": a die that rolls at each press, and the selection is drawn again, larger. */
@Composable
private fun SurpriseButton(count: Int, round: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val t = LocalTheme.current
    val shape = RoundedCornerShape(50)
    val turn by animateFloatAsState(round * 360f, tween(700, easing = Glide), label = "die")
    Row(
        modifier.testTag("surprise").focusHighlight(shape, 1.08f).glass(shape).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(18.dp).graphicsLayer { rotationZ = turn }) {
            val u = size.minDimension / 18f
            drawRoundRect(t.accent, Offset(1.2f * u, 1.2f * u), Size(15.6f * u, 15.6f * u), CornerRadius(4.5f * u), style = Stroke(1.6f * u))
            listOf(5.4f to 5.4f, 12.6f to 5.4f, 9f to 9f, 5.4f to 12.6f, 12.6f to 12.6f).forEach { (x, y) -> drawCircle(t.accent, 1.35f * u, Offset(x * u, y * u)) }
        }
        BasicText("Surprends-moi", style = tvStyle(color = t.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
        BasicText("$count titres", style = tvStyle(color = t.textDim, fontSize = 12.sp))
    }
}

private fun posterRequest(context: Context, url: String, widthPx: Int, heightPx: Int, rounded: Boolean = false) =
    ImageRequest.Builder(context).data(url).size(widthPx, heightPx).scale(Scale.FILL).precision(Precision.EXACT)
        // Corners cut once into the picture: no clipping to redo at every frame
        .apply { if (rounded) transformations(RoundedCornersTransformation(widthPx / 12f)) }
        .build()

@Composable
private fun Poster(url: String, widthPx: Int, heightPx: Int, modifier: Modifier, alpha: Float = 1f, rounded: Boolean = false) {
    val context = LocalContext.current
    AsyncImage(
        model = remember(url) { posterRequest(context, url, widthPx, heightPx, rounded) },
        contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier, alpha = alpha,
    )
}
