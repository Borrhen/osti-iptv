package com.borealis.tv.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import com.borealis.tv.ui.theme.glass
import com.borealis.tv.data.UserRepository
import com.borealis.tv.model.Kind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/** The favourites of the active list as Compose state: tiles read it, a long press on a tile toggles it (database write off the main thread). */
class FavState(private val user: UserRepository, private val accountId: Long, private val scope: CoroutineScope) {
    var live by mutableStateOf<Set<Int>>(emptySet()); private set
    var movies by mutableStateOf<Set<Int>>(emptySet()); private set
    var series by mutableStateOf<Set<Int>>(emptySet()); private set

    init { scope.launch(Dispatchers.IO) { reload(Kind.LIVE); reload(Kind.MOVIE); reload(Kind.SERIES) } }

    fun has(kind: Kind, id: Int) = id in when (kind) { Kind.LIVE -> live; Kind.MOVIE -> movies; Kind.SERIES -> series }

    /** Reads again after a change made elsewhere (the film or series page), so stars and shelves agree. */
    fun refresh(kind: Kind) {
        scope.launch(Dispatchers.IO) { reload(kind) }
    }

    fun toggle(kind: Kind, id: Int) {
        scope.launch(Dispatchers.IO) { user.toggleFavorite(accountId, kind, id); reload(kind) }
    }

    private fun reload(kind: Kind) {
        val s = user.favoriteIds(accountId, kind)
        when (kind) { Kind.LIVE -> live = s; Kind.MOVIE -> movies = s; Kind.SERIES -> series = s }
    }
}

val LocalFavs = staticCompositionLocalOf<FavState?> { null }


private fun starPath(c: Offset, outer: Float, inner: Float): Path = Path().apply {
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) outer else inner
        val a = -Math.PI / 2 + i * Math.PI / 5
        val x = c.x + (r * cos(a)).toFloat(); val y = c.y + (r * sin(a)).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/**
 * The favourite star, a small piece of champagne foil with no outline: the same gold as the buttons, a soft shadow under it to
 * read on a pale poster. Seen the first time it is simply there; when [on] changes it pops in with a spring overshoot, a
 * quarter turn, and shrinks away when removed.
 */
@Composable
fun FavStar(modifier: Modifier = Modifier, size: Dp = 16.dp, on: Boolean = true) {
    val pop = remember { Animatable(if (on) 1f else 0f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(on) {
        if (first) { first = false; return@LaunchedEffect }
        if (on) {
            pop.snapTo(0f)
            pop.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 330f))
        } else {
            pop.animateTo(0f, tween(170, easing = FastOutSlowInEasing))
        }
    }
    Canvas(modifier.size(size)) {
        val k = pop.value
        if (k <= 0.01f) return@Canvas
        val m = this.size.minDimension
        val c = Offset(this.size.width / 2, this.size.height / 2 + m * 0.03f)
        val outer = m * 0.5f; val inner = outer * 0.43f
        if (k > 0.01f) {
            rotate(degrees = (1f - k.coerceIn(0f, 1f)) * -70f, pivot = c) {
                scale(k.coerceAtLeast(0f), pivot = c) {
                    // two faint offset copies make a soft shadow, without ever drawing a line round the star
                    drawPath(starPath(Offset(c.x, c.y + m * 0.07f), outer, inner), Color.Black.copy(alpha = 0.28f))
                    drawPath(starPath(Offset(c.x, c.y + m * 0.04f), outer * 1.06f, inner * 1.06f), Color.Black.copy(alpha = 0.14f))
                    drawPath(starPath(c, outer, inner), Brush.linearGradient(listOf(Color(0xFFFFF1CF), Color(0xFFE3BD6E), Color(0xFFB98F3E)), Offset(c.x - outer, c.y - outer), Offset(c.x + outer, c.y + outer)))
                }
            }
        }
    }
}

/** The favourite mark of a channel line: the star on a glass disc, which appears with it. */
@Composable
fun FavBadge(modifier: Modifier = Modifier, size: Dp = 20.dp, on: Boolean = true) {
    androidx.compose.foundation.layout.Box(
        modifier.size(size).then(if (on) Modifier.glass(androidx.compose.foundation.shape.CircleShape, strong = true).testTag("fav_badge") else Modifier),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) { FavStar(size = size * 0.62f, on = on) }
}
