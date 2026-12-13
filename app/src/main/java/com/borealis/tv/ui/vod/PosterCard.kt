package com.borealis.tv.ui.vod

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.borealis.tv.ui.theme.tvStyle
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.borealis.tv.ui.theme.LocalTheme
import com.borealis.tv.ui.shell.focusGlass
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.drawWithContent

/** Share of the opened card taken by the picture. */
private const val IMAGE_SHARE = 0.72f

/** What a poster row needs to know about a movie or a series. */
/** [rating] out of 10 as the provider gives it (it usually comes from IMDb / TMDB), when it does. */
class Poster(val id: Int, val title: String, val image: String?, val rating: Float? = null)

/** How far the user got: [fraction] of the movie (or of the last episode), [label] = that episode for a series. */
class Mark(val fraction: Float, val watched: Boolean, val label: String? = null)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PosterCard(p: Poster, modifier: Modifier = Modifier, favorite: Boolean = false, mark: Mark? = null, titleInside: Boolean = false, showTitle: Boolean = true, width: Dp = 132.dp, forceFocused: Boolean = false, focusScale: Float = 0f, wideExtra: Dp = 0.dp, wideHeight: Dp = width * 1.5f, wideInfo: (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)? = null, onLongClick: (() -> Unit)? = null, onClick: (() -> Unit)? = null) {
    val t = LocalTheme.current
    val shape = RoundedCornerShape(14.dp)
    var focused by remember { mutableStateOf(false) }
    val cinema = com.borealis.tv.ui.theme.LocalSkin.current == com.borealis.tv.ui.theme.SKIN_CINEMA
    val ambient = com.borealis.tv.ui.theme.LocalAmbient.current
    val context = LocalContext.current
    androidx.compose.runtime.LaunchedEffect(focused, p.id) { if (cinema && focused) { kotlinx.coroutines.delay(280); ambient.image = p.image; ambient.tint = com.borealis.tv.ui.theme.dominantColor(context, p.image, p.id) } }
    val scale = animateFloatAsState(
        if (focused) (if (focusScale > 0f) focusScale else if (cinema) 1.08f else 1.09f) else 1f,
        if (focusScale > 0f) androidx.compose.animation.core.tween(140, 0, androidx.compose.animation.core.FastOutSlowInEasing) else androidx.compose.animation.core.spring(dampingRatio = 0.66f, stiffness = 420f), label = "posterScale",
    )
    // The whole card (poster + title) is the focus/click target; only the poster gets the glass edge and glow.
    Column(
        modifier.width(width + wideExtra).testTag("poster")
            .onFocusChanged { focused = it.isFocused }
            .then(if (onClick != null) Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick) else Modifier),
    ) {
        Box(
            Modifier.fillMaxWidth().then(if (wideExtra > 0.5.dp) Modifier.height(wideHeight) else Modifier.aspectRatio(2f / 3f)).graphicsLayer { scaleX = scale.value; scaleY = scale.value }.focusGlass(focused || forceFocused, shape).clip(shape)
                .background(Color(t.surfaceFocused.red + (p.id * 29 % 9) / 60f, t.surfaceFocused.green, t.surfaceFocused.blue + (p.id * 17 % 9) / 60f)),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(p.title.trim().firstOrNull()?.uppercase() ?: "?", style = tvStyle(color = t.text.copy(alpha = 0.5f), fontSize = 40.sp, fontWeight = FontWeight.Bold))
            // opened wide: the picture keeps to the left, framed on the face or the lettering
            if (p.image != null && wideExtra > 0.5.dp) {
                // the poster's own colours fill the whole card (a tiny decode stretched is its own blur, and costs nothing)…
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(p.image).size(24, 36).build(), contentDescription = null,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                )
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.30f), 0.55f to Color.Black.copy(alpha = 0.58f), 1f to Color.Black.copy(alpha = 0.66f))))
                // …and the sharp picture melts into them: no edge between the two
                SmartPoster(
                    p.image,
                    Modifier.align(Alignment.CenterStart).fillMaxWidth(IMAGE_SHARE).fillMaxHeight()
                        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                androidx.compose.ui.graphics.Brush.horizontalGradient(0f to Color.Black, 0.45f to Color.Black, 0.68f to Color.Black.copy(alpha = 0.6f), 0.85f to Color.Black.copy(alpha = 0.2f), 1f to Color.Transparent),
                                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                            )
                        },
                )
            }
            else if (p.image != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(p.image).size(264, 396).build(),
                    contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                )
            }
            if (wideInfo != null && wideExtra > 0.5.dp) {
                wideInfo()
            }
            if (p.rating != null && p.rating > 0.05f) {
                // a soft shade at the top so the rating reads on a white poster too
                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(46.dp).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent))))
                // The rating, always there, no background: IMDb in its yellow, the figure in white, a shadow for any picture
                val shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.95f), androidx.compose.ui.geometry.Offset(0f, 1.5f), 7f)
                androidx.compose.foundation.layout.Row(Modifier.align(Alignment.TopEnd).padding(7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(3.dp)) {
                    BasicText("★", style = tvStyle(color = Color(0xFFF5C518), fontSize = 9.sp, fontWeight = FontWeight.Bold).copy(shadow = shadow))
                    BasicText("%.1f".format(java.util.Locale.FRANCE, p.rating), style = tvStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold).copy(shadow = shadow))
                }
            }
            com.borealis.tv.ui.common.FavStar(Modifier.align(Alignment.TopStart).padding(7.dp), on = favorite)
            if (titleInside) {
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))))
                BasicText(p.title, maxLines = 3, overflow = TextOverflow.Ellipsis, style = tvStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold), modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
            }
            if (mark != null) WatchOverlay(mark)
        }
        if (!titleInside && showTitle) BasicText(
            p.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = tvStyle(color = t.text, fontSize = 10.sp, fontWeight = FontWeight.Bold), modifier = Modifier.padding(top = 10.dp, start = 2.dp, end = 2.dp),
        )
    }
}

/** Progress bar at the foot of the poster, a check once watched, the episode for a series. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.WatchOverlay(mark: Mark) {
    val t = LocalTheme.current
    val chip = RoundedCornerShape(8.dp)
    val text = listOfNotNull(if (mark.watched) "✓" else null, mark.label ?: if (mark.watched) "Vu" else "${(mark.fraction * 100).toInt().coerceAtLeast(1)} %").joinToString(" ")
    if (text.isNotEmpty()) {
        BasicText(
            text, style = tvStyle(color = if (mark.watched) t.onFill else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold),
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 14.dp).clip(chip)
                .background(if (mark.watched) t.fill else Color.Black.copy(alpha = 0.75f)).padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
    if (!mark.watched) {
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.7f)).padding(2.dp)) {
            Box(Modifier.fillMaxWidth(mark.fraction.coerceAtLeast(0.03f)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(t.accent))
        }
    }
}
