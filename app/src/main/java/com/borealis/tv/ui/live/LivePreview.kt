package com.borealis.tv.ui.live

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.media3.ui.AspectRatioFrameLayout
import kotlin.math.roundToInt
import androidx.compose.runtime.key
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.borealis.tv.model.Channel
import com.borealis.tv.model.Programme
import com.borealis.tv.ui.common.FavBadge
import com.borealis.tv.ui.theme.LocalTheme
import com.borealis.tv.ui.theme.glass
import com.borealis.tv.ui.theme.tvStyle
import com.ipvio.stream.KeepScreenOn
import com.ipvio.stream.newTvPlayer
import com.ipvio.stream.isPermanentHttp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The right side of TV en direct: the chosen channel playing small, its name, and the TV guide under it.
 * Nothing here can take the focus: no buttons, no controls; OK a second time on the channel opens it full screen.
 */
@Composable
fun PreviewPanel(channel: Channel?, favorite: Boolean, source: LiveSource?, engine: LiveEngine, playing: Boolean, modifier: Modifier = Modifier, upcoming: Int = 3) {
    val t = LocalTheme.current
    Column(modifier.testTag("preview_panel"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().height(HeaderHeight), contentAlignment = Alignment.CenterEnd) { Today() }
        PreviewVideo(channel, source, engine, playing, Modifier.fillMaxWidth())
        if (channel == null) return@Column
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BasicText(
                channel.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).testTag("preview_name"),
                style = tvStyle(color = t.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
            )
            FavBadge(on = favorite)
        }
        if (source != null) Guide(channel.streamId, source, upcoming)
    }
}

/** The preview's frame and its video. */
@Composable
internal fun PreviewVideo(channel: Channel?, source: LiveSource?, engine: LiveEngine, playing: Boolean, modifier: Modifier) {
    val t = LocalTheme.current
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier.aspectRatio(16f / 9f).background(frameColour(), shape).border(1.dp, Color.White.copy(alpha = 0.22f), shape)
            .padding(PictureInset).clip(RoundedCornerShape(PictureCorner)).background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        if (channel == null) {
            BasicText("OK : aperçu · OK encore : plein écran", style = tvStyle(color = t.textDim, fontSize = 8.sp))
        } else {
            // The picture itself is drawn by LiveVideoLayer, above this frame, at this very place
            if (playing && source != null) MiniPlayer(channel.streamId, source, engine)
            if (engine.failed) BasicText("Chaîne indisponible pour l'instant", style = tvStyle(color = t.textDim, fontSize = 14.sp))
            Box(Modifier.fillMaxSize().onGloballyPositioned { engine.slot = it.boundsInRoot() })
            DisposableEffect(engine) { onDispose { engine.slot = null } }
        }
    }
}

/** What is on, written large beside the picture: the channel, the programme with how far it is, then what follows. */
@Composable
internal fun OnAir(channel: Channel?, number: Int, favorite: Boolean, source: LiveSource?, modifier: Modifier = Modifier) {
    val t = LocalTheme.current
    val gold = Color(0xFFF1D9A0)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (channel == null) {
            BasicText("Choisis une chaîne", style = tvStyle(color = t.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold))
            BasicText("OK la montre ici, OK encore en plein écran. Maintiens OK pour la mettre en favori.", style = tvStyle(color = t.textDim, fontSize = 10.sp))
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(Color(0xFFFF4D5E)))
            BasicText("En direct", style = tvStyle(color = t.text, fontSize = 10.sp, fontWeight = FontWeight.Bold))
            if (number > 0) BasicText("chaîne $number", style = tvStyle(color = t.textDim, fontSize = 10.sp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicText(channel.name, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).testTag("preview_name"), style = tvStyle(color = t.text, fontSize = 20.sp, fontWeight = FontWeight.Bold))
            FavBadge(on = favorite)
        }
        if (source == null) return@Column
        val all by produceState<List<Programme>?>(null, channel.streamId) { value = null; delay(350); value = source.guide(channel.streamId) }
        val now by produceState(System.currentTimeMillis()) { while (true) { delay(30_000); value = System.currentTimeMillis() } }
        val hour = remember { SimpleDateFormat("HH:mm", Locale.FRANCE) }
        val list = all ?: return@Column
        val ahead = list.filter { it.endMs > now }
        if (ahead.isEmpty()) {
            BasicText("Pas de guide TV pour cette chaîne", style = tvStyle(color = t.textDim, fontSize = 11.sp))
            return@Column
        }
        val current = ahead.first().takeIf { it.startMs <= now }
        if (current != null) {
            BasicText(current.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = tvStyle(color = gold, fontSize = 14.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(top = 4.dp))
            val done = ((now - current.startMs).toFloat() / (current.endMs - current.startMs)).coerceIn(0.02f, 1f)
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.14f))) {
                Box(Modifier.fillMaxWidth(done).fillMaxHeight().background(t.accent))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                BasicText("${hour.format(Date(current.startMs))} – ${hour.format(Date(current.endMs))}", style = tvStyle(color = t.textDim, fontSize = 9.sp))
                BasicText("encore ${((current.endMs - now) / 60_000).coerceAtLeast(1)} min", style = tvStyle(color = t.textDim, fontSize = 9.sp))
            }
            if (current.description.isNotEmpty()) BasicText(current.description, maxLines = 2, overflow = TextOverflow.Ellipsis, style = tvStyle(color = t.textDim, fontSize = 9.sp))
        }
        val next = ahead.drop(if (current != null) 1 else 0).take(2)
        if (next.isNotEmpty()) BasicText("À suivre", style = tvStyle(color = t.text, fontSize = 10.sp, fontWeight = FontWeight.Bold), modifier = Modifier.padding(top = 4.dp))
        next.forEach { p ->
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                BasicText(hour.format(Date(p.startMs)), style = tvStyle(color = t.accent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold))
                BasicText(p.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = tvStyle(color = t.text, fontSize = 10.sp))
            }
        }
    }
}

/** The date, top right: "07 décembre 2026". Follows midnight while the screen stays open. */
@Composable
private fun Today(modifier: Modifier = Modifier) {
    val t = LocalTheme.current
    val format = remember { SimpleDateFormat("dd MMMM yyyy", Locale.FRANCE) }
    val today by produceState(format.format(Date())) { while (true) { delay(30_000); value = format.format(Date()) } }
    BasicText(
        today, style = tvStyle(color = t.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp),
        modifier = modifier.testTag("today").glass(RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 5.dp),
    )
}

// The frame is wide enough to hold the picture's square corners inside its own rounded ones (inset >= 0.3 x radius):
// they can then be painted over without anything sticking out
private val PictureInset = 6.dp
private val PictureCorner = 12.dp

/** A solid colour for the preview's frame: the video corners are covered with exactly this to round them. */
@Composable
private fun frameColour(): Color = lerp(LocalTheme.current.bgDark, Color.White, 0.14f)

/** Height of the line above the three columns of TV en direct (title, search, date). */
val HeaderHeight = 40.dp

/**
 * The one live player of the section and its one video surface. The preview shows it small, the full screen is the same
 * surface made bigger: the picture is never cut and the stream never reopened. Released when the section is left.
 */
class LiveEngine {
    var player: ExoPlayer? = null
        private set
    var view by mutableStateOf<PlayerView?>(null)
        private set
    /** Where the preview frame is on screen. */
    var slot by mutableStateOf<Rect?>(null)
    var failed by mutableStateOf(false)
    /** The channel the player holds. */
    var channelId: Int? = null

    fun player(context: android.content.Context): ExoPlayer = player ?: newTvPlayer(context).also { p ->
        player = p
        // Live starts without subtitles, from the start (the full screen's subtitle button turns them on)
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        view = PlayerView(context).apply {
            useController = false
            isFocusable = false
            isFocusableInTouchMode = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
            setKeepContentOnPlayerReset(false)
            this.player = p
        }
    }

    /** The address being played for [streamId], so the full screen asks for exactly the same one. */
    fun playingUrl(streamId: Int): String? =
        player?.takeIf { channelId == streamId && it.playbackState != Player.STATE_IDLE }?.currentMediaItem?.localConfiguration?.uri?.toString()

    fun release() {
        view?.player = null
        view = null
        player?.release()
        player = null
        channelId = null
        slot = null
        failed = false
    }
}

/**
 * The video surface, above the screens and under the player's controls: the same one for the preview and full screen, given
 * the exact pixels of the preview frame or of the screen (scaling it instead puts the picture a few pixels off on the TV).
 */
@Composable
fun LiveVideoLayer(engine: LiveEngine, full: Boolean, hidden: Boolean) {
    val view = engine.view ?: return
    val slot = engine.slot
    if (hidden || (!full && (slot == null || engine.failed))) return
    val frame = frameColour()
    Box(Modifier.fillMaxSize().then(if (full) Modifier.background(Color.Black) else Modifier)) {
        key(view) {
            AndroidView(
                factory = { (view.parent as? ViewGroup)?.removeView(view); view },
                update = {
                    // The small picture fills its frame edge to edge; the full screen applies the viewer's own choice again
                    if (!full) { it.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL; it.tag = null }
                    else if (it.tag == null) it.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    // No subtitles in the small preview; the full screen shows them
                    it.subtitleView?.visibility = if (full) android.view.View.VISIBLE else android.view.View.GONE
                },
                modifier = Modifier.layout { measurable, constraints ->
                    val small = if (full) null else slot
                    val left = small?.left?.roundToInt() ?: 0
                    val top = small?.top?.roundToInt() ?: 0
                    val width = small?.let { r -> r.right.roundToInt() - left } ?: constraints.maxWidth
                    val height = small?.let { r -> r.bottom.roundToInt() - top } ?: constraints.maxHeight
                    val picture = measurable.measure(Constraints.fixed(width, height))
                    layout(constraints.maxWidth, constraints.maxHeight) { picture.place(left, top) }
                },
            )
        }
        // A video surface is always square: its four corners are painted over with the frame's colour
        if (!full && slot != null) {
            Canvas(Modifier.fillMaxSize()) {
                val picture = Rect(slot.left.roundToInt().toFloat(), slot.top.roundToInt().toFloat(), slot.right.roundToInt().toFloat(), slot.bottom.roundToInt().toFloat())
                val corner = CornerRadius(PictureCorner.toPx())
                val corners = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(picture.inflate(1f))
                    addRoundRect(RoundRect(picture, corner))
                }
                drawPath(corners, frame)
                drawRoundRect(Color.White.copy(alpha = 0.18f), picture.topLeft, picture.size, corner, style = Stroke(1.dp.toPx()))
            }
        }
    }
}

/** Starts the chosen channel on the section's player and keeps it running: a live stream that drops is reconnected quietly. */
@Composable
private fun MiniPlayer(streamId: Int, source: LiveSource, engine: LiveEngine) {
    val ctx = LocalContext.current
    val player = remember(engine) { engine.player(ctx) }
    LaunchedEffect(streamId) {
        engine.failed = false
        // Coming back from full screen the player already has this channel: leave it alone
        val keep = engine.channelId == streamId && player.playbackState != Player.STATE_IDLE
        if (!keep) {
            player.stop()
            delay(250) // moving quickly from one channel to the next opens only the last one
        }
        val urls = source.urls(streamId)
        var format = 0
        var played = keep
        var tries = 0
        var again: String? = null // why the stream must be reconnected
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) { played = true; tries = 0 }
                if (state == Player.STATE_ENDED) again = "stream ended by the server"
            }
            override fun onPlayerError(error: PlaybackException) {
                // A channel that was playing is reconnected as it is; one that never started tries the other format
                val status = (error.cause as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode ?: 0
                // A clear refusal by the server is not asked again and again
                if (played && tries < 6 && !isPermanentHttp(status)) { tries++; again = error.errorCodeName; return }
                val url = urls.getOrNull(++format)
                if (url == null) engine.failed = true else { player.setMediaItem(MediaItem.fromUri(url)); player.prepare() }
            }
        }
        player.addListener(listener)
        try {
            if (keep) {
                player.playWhenReady = true
            } else {
                val first = urls.firstOrNull()
                if (first == null) engine.failed = true else {
                    engine.channelId = streamId
                    player.setMediaItem(MediaItem.fromUri(first)); player.prepare(); player.playWhenReady = true
                }
            }
            var stalled = 0
            while (true) {
                delay(1_000)
                stalled = if (player.playbackState == Player.STATE_BUFFERING && player.playWhenReady) stalled + 1 else 0
                if (stalled >= 15) { stalled = 0; again = "stalled" }
                again?.let { why ->
                    again = null
                    android.util.Log.i("OstiLive", "preview reconnect: $why")
                    player.seekToDefaultPosition(); player.prepare()
                }
            }
        } finally {
            player.removeListener(listener)
        }
    }
    // Home button or another app in front: stop the stream; come back: start it again at the live edge
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, player) {
        val observer = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) player.stop()
            if (e == Lifecycle.Event.ON_START && player.mediaItemCount > 0 && player.playbackState == Player.STATE_IDLE) { player.seekToDefaultPosition(); player.prepare() }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    // On while a channel is chosen, also while it loads or reconnects: a pause of a second there would start the screensaver
    KeepScreenOn("preview", !engine.failed)
}

/** What is on now (with how far it is) and what comes next. */
@Composable
private fun Guide(streamId: Int, source: LiveSource, upcoming: Int) {
    val t = LocalTheme.current
    val all by produceState<List<Programme>?>(null, streamId) { value = null; delay(350); value = source.guide(streamId) }
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(30_000); value = System.currentTimeMillis() } }
    val hour = remember { SimpleDateFormat("HH:mm", Locale.FRANCE) }
    fun at(ms: Long) = hour.format(Date(ms))
    val list = all ?: return
    val ahead = list.filter { it.endMs > now }
    if (ahead.isEmpty()) {
        BasicText("Pas de guide TV pour cette chaîne", style = tvStyle(color = t.textDim, fontSize = 14.sp))
        return
    }
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().testTag("guide").glass(shape).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val current = ahead.first().takeIf { it.startMs <= now }
        if (current != null) {
            BasicText("${at(current.startMs)} – ${at(current.endMs)}", style = tvStyle(color = t.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold))
            BasicText(current.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = tvStyle(color = t.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.14f))) {
                val done = ((now - current.startMs).toFloat() / (current.endMs - current.startMs)).coerceIn(0.02f, 1f)
                Box(Modifier.fillMaxWidth(done).fillMaxHeight().background(t.accent))
            }
            if (current.description.isNotEmpty()) {
                BasicText(current.description, maxLines = 2, overflow = TextOverflow.Ellipsis, style = tvStyle(color = t.textDim, fontSize = 12.sp))
            }
        }
        ahead.drop(if (current != null) 1 else 0).take(upcoming).forEach { p ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BasicText(at(p.startMs), style = tvStyle(color = t.textDim, fontSize = 13.sp))
                BasicText(p.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = tvStyle(color = t.text, fontSize = 13.sp))
            }
        }
    }
}
