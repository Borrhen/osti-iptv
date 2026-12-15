@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.borealis.tv.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.borealis.tv.ui.theme.LocalTheme
import com.borealis.tv.ui.theme.appBackground
import com.borealis.tv.ui.theme.tvStyle
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Where a screen wants the remote to land when it is entered from the menu (the first poster, say), instead of the nearest button. */
class ContentEntry { var focus: FocusRequester? = null }

val LocalContentEntry = androidx.compose.runtime.staticCompositionLocalOf { ContentEntry() }

private val BarHeight = 60.dp
private val CinemaBar = 40.dp

/**
 * The editorial layout: the whole screen for the section, a text menu along the bottom (capitals, a dot on the open section, the
 * time on the right). The focus starts in the section; Back goes to the menu, Back again to the start screen.
 */
@Composable
internal fun EditorialShell(
    section: Section, onSection: (Section) -> Unit, backEnabled: Boolean, onHome: (() -> Unit)?, content: @Composable () -> Unit,
    cinema: Boolean = false,
) {
    val entry = remember { ContentEntry() }
    val side = cinema && com.borealis.tv.ui.theme.LocalMenuSide.current
    val ambient = com.borealis.tv.ui.theme.LocalAmbient.current
    LaunchedEffect(section, onHome == null) { ambient.tint = Color.Transparent; ambient.image = null }
    val requesters = remember { Section.entries.associateWith { FocusRequester() } }
    val focus = LocalFocusManager.current
    var barHasFocus by remember { mutableStateOf(false) }
    var toBody by remember { mutableStateOf(1) }
    val active by rememberUpdatedState(backEnabled)
    LaunchedEffect(Unit) { requesters.getValue(section).requestFocus() }
    LaunchedEffect(toBody) {
        if (toBody == 0) return@LaunchedEffect
        repeat(150) { // a section can take a moment to read its catalogue
            delay(60)
            if (!barHasFocus || !active) return@LaunchedEffect
            val target = entry.focus
            if (cinema && target != null) runCatching { target.requestFocus() } else focus.moveFocus(if (side) FocusDirection.Right else if (cinema) FocusDirection.Down else FocusDirection.Up)
        }
    }
    BackHandler(enabled = backEnabled && (onHome != null || !barHasFocus)) {
        if (!barHasFocus) requesters.getValue(section).requestFocus()
        else { onHome?.invoke(); toBody++ }
    }

    Box(Modifier.fillMaxSize()) {
        // the room behind, painted once into its own layer rather than again with every frame
        Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.appBackground())
        if (cinema) {
            androidx.compose.animation.Crossfade(ambient.image, Modifier.fillMaxSize(), animationSpec = androidx.compose.animation.core.tween(250), label = "backdrop") { u -> if (u != null) Backdrop(u) }
        }
        // Cinema: the menu runs along the top inside the TV safe area (27 dp above, 48 dp aside); the screens add the rest of the side margin
        Box(Modifier.fillMaxSize().then(if (cinema && side) Modifier.padding(top = 27.dp, start = 68.dp + 20.dp, end = 20.dp) else if (cinema) Modifier.padding(top = 27.dp + CinemaBar, start = 20.dp, end = 20.dp) else Modifier.padding(bottom = BarHeight)).focusRestorer()) {
            CompositionLocalProvider(LocalBringIntoViewSpec provides RemotePivotSpec, LocalContentEntry provides entry) { content() }
        }
        val t = LocalTheme.current
        if (cinema) {
            val onPick: (Section, Boolean) -> Unit = { s, on -> if (on && onHome != null) onHome() else onSection(s); toBody++ }
            if (com.borealis.tv.ui.theme.LocalMenuSide.current) SideRail(section, onHome, requesters, t, onBarFocus = { barHasFocus = it }, onPick = onPick)
            else CinemaBarRow(section, onHome, requesters, t, onBarFocus = { barHasFocus = it }, onPick = onPick)
            return@Box
        }
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().height(BarHeight).testTag("editorial_bar")
                .background(Brush.verticalGradient(listOf(Color.Transparent, t.bgDark)))
                .onFocusChanged { barHasFocus = it.hasFocus }
                .focusProperties { onEnter = { requesters.getValue(section).requestFocus() } }
                .focusGroup().padding(horizontal = 40.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Section.entries.forEach { s ->
                var focused by remember { mutableStateOf(false) }
                val on = s == section && onHome != null // on the start screen no section is open yet
                val shape = RoundedCornerShape(50)
                BasicText(
                    (if (on) "●  " else "") + s.label.uppercase(), maxLines = 1,
                    style = tvStyle(color = if (focused) t.bgDark else if (on) t.accent else t.textDim, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp),
                    modifier = Modifier.focusRequester(requesters.getValue(s)).onFocusChanged { focused = it.isFocused }
                        .clip(shape).background(if (focused) t.accent else Color.Transparent, shape)
                        .clickable { onSection(s); toBody++ }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
            Box(Modifier.weight(1f))
            var now by remember { mutableStateOf(System.currentTimeMillis()) }
            LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(15_000) } }
            BasicText(remember(now / 60_000) { SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(now)) }, style = tvStyle(color = t.textDim, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp))
        }
    }
}

/** The cinema menu, as designed: the name in gold, Accueil, Direct, Films, Séries, Recherche in plain sentence case (the open one on a pane, the one under the remote in gold), the time and a gear for Réglages. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.CinemaBarRow(
    section: Section, onHome: (() -> Unit)?, requesters: Map<Section, FocusRequester>, t: com.borealis.tv.ui.theme.BorealisTheme,
    onBarFocus: (Boolean) -> Unit, onPick: (Section, Boolean) -> Unit,
) {
    val homeReq = remember { FocusRequester() }
    val atStart = onHome == null
    Row(
        Modifier.align(Alignment.TopStart).fillMaxWidth().padding(start = 48.dp, end = 48.dp, top = 27.dp).height(CinemaBar).testTag("cinema_bar")
            .onFocusChanged { onBarFocus(it.hasFocus) }
            .focusProperties { onEnter = { (if (atStart) homeReq else requesters.getValue(section)).requestFocus() } }
            .focusGroup(),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // The name, large and heavy, with a band of light passing over the gold every few seconds
        val shine = remember { androidx.compose.animation.core.Animatable(0f) }
        LaunchedEffect(Unit) { delay(600); shine.animateTo(1f, androidx.compose.animation.core.tween(1500, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
        val sweep = shine.value
        val intro = remember { androidx.compose.animation.core.Animatable(0f) }
        LaunchedEffect(Unit) { intro.animateTo(1f, androidx.compose.animation.core.spring(0.55f, 220f)) }
        val band = Brush.horizontalGradient(
            listOf(t.accent, Color(0xFFFFF6DC), t.accent), startX = -260f + sweep * 900f, endX = 40f + sweep * 900f,
        )
        // The name large and heavy, centred on the line of the menu words like them. Under it, "Borhen" in the same heavy face, centred between two
        // fine gold rules that stop at the width of the name; it hangs below and never moves the name off the line
        Box(
            Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max).padding(end = 18.dp).offset(y = (-4.2).dp) // optical centring on the line of the menu words
                .graphicsLayer { val k = 0.86f + 0.14f * intro.value; scaleX = k; scaleY = k; alpha = intro.value.coerceIn(0f, 1f); transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) },
        ) {
            BasicText("Osti", maxLines = 1, softWrap = false, overflow = TextOverflow.Visible, style = tvStyle(brush = band, fontSize = 32.sp, heavy = true).copy(letterSpacing = 0.sp, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified, shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.55f), androidx.compose.ui.geometry.Offset(0f, 2f), 6f)))
            // The signature: "Borhen" in an italic pen face, leaning a little, resting on the lower right corner of the name; a gold flourish runs
            // underneath, well below the letters, so no line ever crosses the word
            val pen = remember { androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(com.borealis.tv.R.font.playfair, androidx.compose.ui.text.font.FontWeight.Medium)) }
            // same gold as the name (the same sweeping band), outlined by a very fine black edge so it stays crisp on any backdrop
            val sign = androidx.compose.ui.text.TextStyle(fontSize = 9.sp, fontFamily = pen, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, fontWeight = FontWeight.Medium)
            // "Borhen" is anchored to the foot of the name itself, whatever the font makes of its height: a zero-height strip glued to the bottom edge of
            // "Osti", its content hanging below. It can therefore never sit over the name, and it follows the name when the font changes.
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(0.dp).wrapContentHeight(Alignment.Top, unbounded = true)) {
                Column(Modifier.fillMaxWidth().offset(y = (-4).dp), horizontalAlignment = Alignment.End) {
                    // The flourish runs through the word, behind it: gold before the B, almost gone under the letters, back after the n
                    Box(
                        Modifier.offset(x = 4.dp, y = 4.dp).graphicsLayer { rotationZ = -4f }.drawBehind {
                            val from = -50.dp.toPx(); val to = size.width + 16.dp.toPx(); val span = to - from
                            fun at(x: Float) = ((x - from) / span).coerceIn(0f, 1f)
                            val y = size.height * 0.64f
                            val path = androidx.compose.ui.graphics.Path().apply {
                                moveTo(from, y + 3.dp.toPx()); cubicTo(from + span * 0.3f, y - 2.dp.toPx(), from + span * 0.65f, y - 0.5f.dp.toPx(), to, y - 1.5f.dp.toPx())
                            }
                            val gold = Color(0xFFF1D9A0)
                            val line = Brush.horizontalGradient(
                                0f to Color.Transparent, at(-22.dp.toPx()) to t.accent, at(-5.dp.toPx()) to gold,
                                at(3.dp.toPx()) to gold.copy(alpha = 0.12f), at(size.width - 3.dp.toPx()) to gold.copy(alpha = 0.12f),
                                at(size.width + 4.dp.toPx()) to gold, 1f to Color.Transparent,
                                startX = from, endX = to,
                            )
                            drawPath(path, line, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
                        },
                    ) {
                        BasicText("Borhen", maxLines = 1, softWrap = false, overflow = TextOverflow.Visible, style = sign.copy(color = androidx.compose.ui.graphics.lerp(t.accent, Color.White, 0.3f), shadow = androidx.compose.ui.graphics.Shadow(Color.Black, androidx.compose.ui.geometry.Offset(0f, 0f), 3.5f)))
                    }
                }
            }
        }
        @Composable
        fun Tab(label: String, on: Boolean, req: FocusRequester, onClick: () -> Unit) {
            var focused by remember { mutableStateOf(false) }
            val shape = RoundedCornerShape(50)
            BasicText(
                label, maxLines = 1,
                style = tvStyle(color = if (focused) t.onFill else if (on) t.text else t.textDim, fontSize = 12.sp, fontWeight = if (on || focused) FontWeight.Bold else FontWeight.Normal),
                modifier = Modifier.focusRequester(req).onFocusChanged { focused = it.isFocused }
                    .clip(shape).background(if (focused) Brush.linearGradient(listOf(t.accent, t.fill)) else if (on) Brush.linearGradient(listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.06f))) else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)), shape)
                    .clickable(onClick = onClick)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
        Tab("Accueil", atStart, homeReq) { if (onHome != null) onPick(section, true) }
        listOf(Section.LIVE to "Direct", Section.MOVIES to "Films", Section.SERIES to "Séries", Section.SEARCH to "Recherche").forEach { (s, label) ->
            Tab(label, s == section && !atStart, requesters.getValue(s)) { onPick(s, false) }
        }
        Box(Modifier.weight(1f))
        var now by remember { mutableStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(15_000) } }
        BasicText(remember(now / 60_000) { SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(now)) }, style = tvStyle(color = t.textDim, fontSize = 12.sp), modifier = Modifier.padding(end = 4.dp))
        var gearFocus by remember { mutableStateOf(false) }
        val gear = requesters.getValue(Section.SETTINGS)
        androidx.compose.foundation.Canvas(
            Modifier.size(32.dp).focusRequester(gear).onFocusChanged { gearFocus = it.isFocused }.clip(RoundedCornerShape(50))
                .background(if (gearFocus) Brush.linearGradient(listOf(t.accent, t.fill)) else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                .clickable { onPick(Section.SETTINGS, false) }.padding(7.dp),
        ) { drawSectionIcon(Section.SETTINGS, if (gearFocus) t.onFill else if (section == Section.SETTINGS && !atStart) t.text else t.textDim) }
    }
}

/**
 * The side menu of the cinema look: icons only at rest, a smoked-glass panel with the names when the remote is on it (the screen
 * behind darkens, it is not pushed). The open section is a brushed-gold pill; the profile sits on top.
 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.SideRail(
    section: Section, onHome: (() -> Unit)?, requesters: Map<Section, FocusRequester>, t: com.borealis.tv.ui.theme.BorealisTheme,
    onBarFocus: (Boolean) -> Unit, onPick: (Section, Boolean) -> Unit,
) {
    val homeReq = remember { FocusRequester() }
    val atStart = onHome == null
    var open by remember { mutableStateOf(false) }
    val width by androidx.compose.animation.core.animateDpAsState(if (open) 236.dp else 68.dp, androidx.compose.animation.core.spring(0.85f, 500f), label = "sideWidth")
    val scrim by androidx.compose.animation.core.animateFloatAsState(if (open) 0.5f else 0f, androidx.compose.animation.core.tween(200), label = "scrim")
    if (scrim > 0.01f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = scrim)))
    Column(
        Modifier.align(Alignment.CenterStart).fillMaxHeight().width(width).testTag("side_rail")
            .background(Brush.horizontalGradient(listOf(t.bgDark.copy(alpha = if (open) 0.96f else 0.55f), t.surface.copy(alpha = if (open) 0.9f else 0.0f))))
            .onFocusChanged { open = it.hasFocus; onBarFocus(it.hasFocus) }
            .focusProperties { onEnter = { (if (atStart) homeReq else requesters.getValue(section)).requestFocus() } }
            .focusGroup().padding(horizontal = 12.dp, vertical = 27.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        @Composable
        fun Item(label: String, on: Boolean, req: FocusRequester, draw: androidx.compose.ui.graphics.drawscope.DrawScope.(Color) -> Unit, onClick: () -> Unit) {
            var focused by remember { mutableStateOf(false) }
            val shape = RoundedCornerShape(14.dp)
            val ink = if (on) Color(0xFF1B1308) else if (focused) t.accent else t.textDim
            Row(
                Modifier.fillMaxWidth().height(44.dp).focusRequester(req).onFocusChanged { focused = it.isFocused }.clip(shape)
                    .background(if (on) com.borealis.tv.ui.common.GoldBrushed else Brush.linearGradient(listOf(if (focused) Color.White.copy(alpha = 0.10f) else Color.Transparent, if (focused) Color.White.copy(alpha = 0.04f) else Color.Transparent)), shape)
                    .then(if (focused) Modifier.border(2.dp, t.accent, shape) else Modifier)
                    .clickable(onClick = onClick).padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                androidx.compose.foundation.Canvas(Modifier.size(22.dp)) { draw(ink) }
                BasicText(label, maxLines = 1, style = tvStyle(color = ink, fontSize = 14.sp, fontWeight = if (on || focused) FontWeight.Bold else FontWeight.Normal), modifier = Modifier.graphicsLayer { alpha = if (open) 1f else 0f })
            }
        }
        // the profile
        Row(Modifier.fillMaxWidth().padding(bottom = 14.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(com.borealis.tv.ui.common.GoldBrushed), contentAlignment = Alignment.Center) { BasicText("B", style = tvStyle(color = Color(0xFF1B1308), fontSize = 14.sp, fontWeight = FontWeight.Bold)) }
            BasicText("Mon profil", maxLines = 1, style = tvStyle(color = t.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.graphicsLayer { alpha = if (open) 1f else 0f })
        }
        Item("Accueil", atStart, homeReq, { c -> drawHomeGlyph(c) }) { if (onHome != null) onPick(section, true) }
        listOf(Section.LIVE to "Direct", Section.MOVIES to "Films", Section.SERIES to "Séries", Section.SEARCH to "Recherche", Section.SETTINGS to "Réglages").forEach { (s, label) ->
            Item(label, s == section && !atStart, requesters.getValue(s), { c -> drawSectionIcon(s, c) }) { onPick(s, false) }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHomeGlyph(c: Color) {
    val u = size.minDimension / 24f
    val line = androidx.compose.ui.graphics.drawscope.Stroke(1.7f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
    val p = androidx.compose.ui.graphics.Path().apply { moveTo(3f * u, 11f * u); lineTo(12f * u, 3.5f * u); lineTo(21f * u, 11f * u); moveTo(5.5f * u, 9.5f * u); lineTo(5.5f * u, 20f * u); lineTo(18.5f * u, 20f * u); lineTo(18.5f * u, 9.5f * u) }
    drawPath(p, c, style = line)
    drawRoundRect(c, androidx.compose.ui.geometry.Offset(9.5f * u, 13.5f * u), androidx.compose.ui.geometry.Size(5f * u, 6.5f * u), androidx.compose.ui.geometry.CornerRadius(1.5f * u), style = line)
}


/**
 * The poster behind the screen, composed rather than stretched. A portrait poster is shown whole, as tall as the free space allows, on the
 * right (where the screen is empty), its left edge and its foot melting into the room; the same picture decoded tiny and spread over the
 * whole screen carries its colours across the rest. A wide picture takes the whole screen and fades to the left, where the text is.
 */
@Composable
private fun Backdrop(url: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var aspect by remember(url) { mutableStateOf(2f / 3f) }
    fun request(w: Int, h: Int) = coil.request.ImageRequest.Builder(context).data(url).size(w, h).build()
    Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }) {
        coil.compose.AsyncImage(
            model = request(48, 72), contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, alpha = 0.30f,
            modifier = Modifier.fillMaxSize(),
        )
        if (aspect < 1.15f) {
            coil.compose.AsyncImage(
                model = request(640, 960), contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Fit, alpha = 0.82f,
                onSuccess = { st -> val sz = st.painter.intrinsicSize; if (sz.width > 0f && sz.height > 0f) aspect = sz.width / sz.height },
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 32.dp).fillMaxHeight(0.80f).aspectRatio(aspect.coerceIn(0.45f, 1.15f))
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        // every side melts into the room: no edge and no corner of the picture ever shows
                        drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.45f to Color.Black, 0.70f to Color.Black, 0.88f to Color.Black.copy(alpha = 0.45f), 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                        drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.12f to Color.Black.copy(alpha = 0.45f), 0.30f to Color.Black, 0.62f to Color.Black, 0.84f to Color.Black.copy(alpha = 0.40f), 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                    },
            )
        } else {
            coil.compose.AsyncImage(
                model = request(960, 540), contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, alpha = 0.5f,
                onSuccess = { st -> val sz = st.painter.intrinsicSize; if (sz.width > 0f && sz.height > 0f) aspect = sz.width / sz.height },
                modifier = Modifier.fillMaxSize()
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.55f to Color.Black.copy(alpha = 0.7f), 1f to Color.Black), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                        drawRect(Brush.verticalGradient(0.6f to Color.Black, 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                    },
            )
        }
        // Whatever the picture is (a white poster too), the clock and the menu on top, and the titles at the foot, stay readable: a dark veil at both ends
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.66f), 0.16f to Color.Black.copy(alpha = 0.42f), 0.34f to Color.Transparent, 0.68f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.62f)),
            ),
        )
    }
}
