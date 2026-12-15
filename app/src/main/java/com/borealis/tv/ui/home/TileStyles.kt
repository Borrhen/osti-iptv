package com.borealis.tv.ui.home

import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.borealis.tv.ui.shell.focusGlass
import com.borealis.tv.ui.theme.LocalTheme
import com.borealis.tv.ui.theme.tvStyle
import com.borealis.tv.ui.vod.SmartPoster
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min

/** The tile styles that are driven like a carousel: one line, the remote on the line as a whole. */
internal val CAROUSEL_STYLES = setOf("wide", "expand", "elastic", "hand", "netflix")

private val ROW = 200.dp
private val Gold = Color(0xFFF1D9A0)
private fun soft() = Shadow(Color.Black, androidx.compose.ui.geometry.Offset(0f, 1f), 6f)

@Composable
private fun picture(url: String, modifier: Modifier, filter: ColorFilter? = null) {
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current).data(url).size(360, 540).build(), contentDescription = null,
        contentScale = ContentScale.Crop, colorFilter = filter, modifier = modifier,
    )
}

@Composable
private fun BoxScope.Rating(rating: Float?) {
    if (rating == null || rating <= 0.05f) return
    BasicText(
        "★ " + "%.1f".format(java.util.Locale.FRANCE, rating), style = tvStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold).copy(shadow = soft()),
        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
    )
}

/**
 * A line of narrow strips with one opened wide. Everything follows one position, so the strip that opens and the one that
 * closes move together. [lead] strips stay visible before the opened one.
 */
@Composable
private fun Strips(
    cards: List<Card>, index: Int, strip: Dp, wide: Dp, lead: Int, damping: Float,
    card: @Composable BoxScope.(Card, Float) -> Unit,
) {
    val pos by animateFloatAsState(index.toFloat(), spring(damping, 300f, 0.002f), label = "strips")
    val gap = 8.dp
    val step = strip + gap
    val base = floor(pos).toInt()
    val part = pos - base
    val anchor = 34.dp + step * min(pos, lead.toFloat()).coerceAtLeast(0f)
    Box(Modifier.fillMaxSize()) {
        for (i in (base - lead - 1).coerceAtLeast(0)..(base + 14).coerceAtMost(cards.lastIndex)) {
            val c = cards[i]
            androidx.compose.runtime.key(c.series, c.id) {
                val open = (1f - abs(i - pos)).coerceIn(0f, 1f)
                // what the opened strips standing before this one add to its place
                val before = if (i > base + 1) 1f else if (i == base + 1) 1f - part else 0f
                val x = anchor + step * (i - pos) + (wide - strip) * before
                // strips that leave by the left fade away rather than being cut by the edge of the screen
                val leaving = (pos - i - lead).coerceIn(0f, 1f)
                if (leaving < 1f) Box(Modifier.offset(x = x).width(strip + (wide - strip) * open).height(ROW).graphicsLayer { alpha = 1f - leaving }) { card(c, open) }
            }
        }
    }
}

/** 1 · Expanding cards: quiet grey strips with their name running up; the chosen one opens in colour with its details. */
@Composable
internal fun ExpandReel(cards: List<Card>, index: Int, hasFocus: Boolean, detail: String) {
    val t = LocalTheme.current
    val shape = RoundedCornerShape(14.dp)
    Strips(cards, index, strip = 56.dp, wide = 340.dp, lead = 2, damping = 0.95f) { c, open ->
        Box(Modifier.fillMaxSize().focusGlass(hasFocus && open > 0.5f, shape).clip(shape).background(Color(0xFF17130D))) {
            picture(c.image, Modifier.fillMaxSize(), ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(open) }))
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f * (1f - open))))
            if (open > 0.02f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = open }) {
                SmartPoster(c.image, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.92f))))
                Column(Modifier.align(Alignment.BottomStart).width(330.dp).padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    BasicText(displayTitle(c.title), maxLines = 2, overflow = TextOverflow.Ellipsis, style = tvStyle(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold).copy(shadow = soft()))
                    BasicText(listOf(if (c.series) "Série" else "Film", if (open > 0.98f) detail else "").filter { it.isNotBlank() }.joinToString("   "), maxLines = 1, style = tvStyle(color = Gold, fontSize = 10.sp).copy(shadow = soft()))
                }
                Rating(c.rating)
            }
            // the name of a closed strip, read from the bottom up
            if (open < 0.6f) BasicText(
                displayTitle(c.title), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = tvStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold).copy(shadow = soft()),
                modifier = Modifier.align(Alignment.Center).layout { m, _ ->
                    val p = m.measure(Constraints(maxWidth = (ROW - 24.dp).roundToPx()))
                    layout(p.height, p.width) { p.placeWithLayer((p.height - p.width) / 2, (p.width - p.height) / 2) { rotationZ = -90f } }
                }.graphicsLayer { alpha = 1f - open / 0.6f },
            )
        }
    }
}

/** 2 · Elastic gallery: wider strips kept in colour but dark; the chosen one stretches with a little give and shouts its name. */
@Composable
internal fun ElasticReel(cards: List<Card>, index: Int, hasFocus: Boolean, detail: String) {
    val t = LocalTheme.current
    val shape = RoundedCornerShape(20.dp)
    Strips(cards, index, strip = 92.dp, wide = 380.dp, lead = 1, damping = 0.74f) { c, open ->
        Box(Modifier.fillMaxSize().focusGlass(hasFocus && open > 0.5f, shape).clip(shape).background(Color(0xFF17130D))) {
            picture(c.image, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f * (1f - open))))
            if (open > 0.02f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = open }) {
                SmartPoster(c.image, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.30f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.94f))))
                Column(Modifier.align(Alignment.BottomStart).width(370.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    val tag = if (open > 0.98f && detail.isNotBlank()) detail else if (c.series) "Série" else "Film"
                    BasicText(
                        tag, maxLines = 1, style = tvStyle(color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                    BasicText(displayTitle(c.title).uppercase(), maxLines = 2, overflow = TextOverflow.Ellipsis, style = tvStyle(color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold).copy(shadow = soft()))
                    BasicText("OK pour ouvrir  ↗", style = tvStyle(color = Gold, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp))
                }
                Rating(c.rating)
            }
        }
    }
}

/** 6 · Card hand: the posters held like a hand of cards, the chosen one lifted in the middle; its place and name beside it. */
@Composable
internal fun HandReel(cards: List<Card>, index: Int, hasFocus: Boolean, detail: String) {
    val t = LocalTheme.current
    val pos by animateFloatAsState(index.toFloat(), spring(0.86f, 260f, 0.002f), label = "hand")
    val shape = RoundedCornerShape(12.dp)
    val width = 170.dp; val height = 255.dp
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val middle = maxWidth / 2
        val base = floor(pos).toInt()
        for (i in (base - 3).coerceAtLeast(0)..(base + 4).coerceAtMost(cards.lastIndex)) {
            val c = cards[i]
            androidx.compose.runtime.key(c.series, c.id) {
                val d = i - pos
                val far = abs(d)
                // three cards each side: a wider fan reached under the name and the note
                if (far < 3.99f) Box(
                    Modifier.offset(x = middle - width / 2, y = maxHeight - height - 50.dp).width(width).height(height).zIndex(10f - far)
                        .graphicsLayer {
                            translationX = (d * 80.dp.toPx()) + (if (d > 0) 1f else -1f) * min(far, 1f) * 32.dp.toPx()
                            translationY = d * d * 2.4f.dp.toPx()
                            rotationZ = d * 6f
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            val s = 1f + 0.12f * (1f - far).coerceIn(0f, 1f)
                            scaleX = s; scaleY = s
                            alpha = (4f - far).coerceIn(0f, 1f)
                        }
                        .focusGlass(hasFocus && far < 0.5f, shape).clip(shape).background(Color(0xFF17130D)).border(1.dp, Color.White.copy(alpha = 0.18f), shape),
                ) {
                    picture(c.image, Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = (far * 0.16f).coerceAtMost(0.5f))))
                    // the note, small, in the corner the next poster does not cover
                    c.rating?.takeIf { it > 0.05f }?.let { note ->
                        BasicText(
                            "★ " + "%.1f".format(java.util.Locale.FRANCE, note), style = tvStyle(color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold),
                            modifier = Modifier.align(if (d < -0.5f) Alignment.TopStart else Alignment.TopEnd).padding(6.dp)
                                .background(Color.Black.copy(alpha = 0.66f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

/** 7 · Netflix: each poster stands beside its place in the chart, written huge; the chosen one stays at the left. */
@Composable
internal fun RankReel(cards: List<Card>, index: Int, hasFocus: Boolean) {
    val width = 162.dp; val height = 243.dp; val gap = 16.dp
    fun room(i: Int) = if (i < 9) 92.dp else 150.dp // two figures need more
    fun left(i: Int): Dp { var x = 0.dp; for (j in 0 until i) x += room(j) + width + gap; return x }
    val scroll by animateDpAsState(left(index), spring(0.9f, 320f, 1.dp), label = "rank")
    val shape = RoundedCornerShape(10.dp)
    val context = LocalContext.current
    val face = remember { androidx.core.content.res.ResourcesCompat.getFont(context, com.borealis.tv.R.font.outfit) }
    val paint = remember(face) { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textAlign = android.graphics.Paint.Align.RIGHT; fontVariationSettings = "'wght' 900"; strokeJoin = android.graphics.Paint.Join.ROUND } }
    // the figures are drawn as outlines, not as text: huge text comes out of the glyph cache blown up and jagged
    val figures = remember(face) { HashMap<Int, android.graphics.Path>() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        for (i in (index - 1).coerceAtLeast(0)..(index + 5).coerceAtMost(cards.lastIndex)) {
            val c = cards[i]
            androidx.compose.runtime.key(c.series, c.id) {
                val here = i == index
                Box(Modifier.offset(x = 30.dp + left(i) - scroll, y = maxHeight - height - 24.dp).width(room(i) + width).height(height).zIndex(if (here) 1f else 0f)) {
                    Box(Modifier.fillMaxSize().drawBehind {
                        val figure = figures.getOrPut(i + 1) {
                            paint.textSize = 218.dp.toPx(); paint.textScaleX = if (i < 9) 1f else 0.74f
                            android.graphics.Path().also { path ->
                                paint.getTextPath("${i + 1}", 0, "${i + 1}".length, 0f, 0f, path)
                                path.op(android.graphics.Path(), android.graphics.Path.Op.UNION) // one clean contour
                            }
                        }
                        val x = room(i).toPx() + 10.dp.toPx(); val y = size.height - 4.dp.toPx() // the poster covers its right edge
                        drawIntoCanvas { canvas ->
                            canvas.nativeCanvas.save(); canvas.nativeCanvas.translate(x, y)
                            // champagne metal on the chosen one, quiet ivory on the others; the dark body covers half of the edge
                            paint.style = android.graphics.Paint.Style.STROKE; paint.strokeWidth = 5.dp.toPx()
                            paint.shader = android.graphics.LinearGradient(0f, -160.dp.toPx(), 0f, 0f,
                                if (here) intArrayOf(0xFFF7E6B6.toInt(), 0xFFDDB86A.toInt(), 0xFFA9803A.toInt()) else intArrayOf(0xFFCFC8BB.toInt(), 0xFF8C857A.toInt(), 0xFF5F594F.toInt()),
                                null, android.graphics.Shader.TileMode.CLAMP)
                            canvas.nativeCanvas.drawPath(figure, paint)
                            paint.shader = null; paint.style = android.graphics.Paint.Style.FILL; paint.color = 0xFF0B0A09.toInt()
                            canvas.nativeCanvas.drawPath(figure, paint)
                            canvas.nativeCanvas.restore()
                        }
                    })
                    val grow by animateFloatAsState(if (here) 1.08f else 1f, spring(0.85f, 500f), label = "grow")
                    Box(
                        Modifier.align(Alignment.BottomEnd).width(width).height(height)
                            .graphicsLayer { scaleX = grow; scaleY = grow; transformOrigin = TransformOrigin(0.5f, 1f) }
                            .focusGlass(hasFocus && here, shape).clip(shape).background(Color(0xFF17130D)),
                    ) {
                        picture(c.image, Modifier.fillMaxSize())
                        c.rating?.let { note ->
                            BasicText(
                                "★ " + "%.1f".format(java.util.Locale.FRANCE, note), style = tvStyle(color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).background(Color.Black.copy(alpha = 0.66f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
