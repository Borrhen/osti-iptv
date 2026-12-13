package com.borealis.tv.player

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.borealis.tv.model.Channel
import com.borealis.tv.data.CatalogRepository
import com.borealis.tv.model.Kind
import com.ipvio.stream.Entry
import com.ipvio.stream.History
import com.ipvio.stream.Item
import com.ipvio.stream.Library
import com.ipvio.stream.PlayReq
import com.ipvio.stream.PlayerBridge
import com.ipvio.stream.PlayerScreen
import com.ipvio.stream.Profiles
import com.ipvio.stream.TnBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.ipvio.stream.Episode as PEpisode
import com.ipvio.stream.Kind as PKind

/** Everything the IPVIO player needs, built off the main thread. */
internal class Session(val req: PlayReq, val zap: List<Item>, val all: List<Item>, val series: Item?, val bridge: PlayerBridge)

/** Starts the player (ported from IPVIO Stream) for a TN TV request: live channel, movie or episode. */
@Composable
fun PlayerHost(request: PlayRequest, env: PlayerEnv, ready: PreparedPlayer? = null, onBack: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val loaded by produceState<Session?>(null, request) { if (ready == null) value = withContext(Dispatchers.IO) { prepare(ctx, request, env) } }
    val s = ready?.session ?: loaded
    if (s == null) {
        val focus = remember { FocusRequester() }
        androidx.activity.compose.BackHandler { onBack() }
        // With a preview taken over, the picture is already full screen behind: this layer stays clear
        Box(Modifier.fillMaxSize().background(if (env.sharedView != null) Color.Transparent else Color.Black).focusRequester(focus).focusable())
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        return
    }
    // The favourites of the database are the truth: the player's list follows them (also after a toggle in the player).
    val favIds = env.favs.live
    LaunchedEffect(favIds) {
        val now = favIds.map { it.toString() }
        Library.favs.retainAll(now.toSet())
        now.forEach { if (it !in Library.favs) Library.favs.add(it) }
    }
    DisposableEffect(s) {
        TnBridge.current = s.bridge
        // The bridge stays set after leaving: the player saves its last position while it is being disposed
        onDispose {}
    }
    Box(Modifier.fillMaxSize().testTag("player")) {
        TnBridge.current = s.bridge
        PlayerScreen(s.req, s.zap, s.all, s.series, env.shared, env.sharedView, env.previous?.toString(), onBack)
    }
}

/** A player built before it is shown. */
class PreparedPlayer internal constructor(internal val session: Session)

suspend fun preparePlayer(ctx: Context, request: PlayRequest, env: PlayerEnv): PreparedPlayer =
    withContext(Dispatchers.IO) { PreparedPlayer(prepare(ctx.applicationContext, request, env)) }

/** Blocking: preferences, channel list, bridge. */
private fun prepare(ctx: Context, r: PlayRequest, env: PlayerEnv): Session {
    Profiles.preload(ctx)
    History.load(ctx, env.accountId)
    val episodeIds = r.episodes.associate { (it.season to it.number) to it.id }
    val bridge = Bridge(env, r, episodeIds)
    if (r.kind == Kind.LIVE) {
        val (names, all) = LiveList.get(env.catalog, env.accountId, env.urlOf)
        val byId = all.associateBy { it.id }
        val zap = r.zapList.orEmpty().map { byId[it.streamId.toString()] ?: item(it, names, env.urlOf) }
        History.add(ctx, r.id)
        return Session(PlayReq(r.title, r.url, r.id, true, 0L), zap, all, null, bridge)
    }
    if (r.kind == Kind.MOVIE) {
        // "m" / "s": movie and series ids must not collide with live channel ids in the player's memory
        return Session(PlayReq(r.title, r.url, "m${r.id}", false, r.startMs), emptyList(), emptyList(), null, bridge)
    }
    val id = "s${r.seriesId}"
    val episodes = r.episodes.map { PEpisode(it.season, it.number, it.title, it.url) }
    val series = Item(id, PKind.SERIES, r.seriesTitle, null, "", null, "", episodes)
    val me = r.episodes.firstOrNull { it.id == r.id }
    val season = me?.season ?: 0
    val number = me?.number ?: 0
    val req = PlayReq("${r.seriesTitle} S${season}E$number", r.url, id, false, r.startMs, season = season, episode = number)
    return Session(req, emptyList(), emptyList(), series, bridge)
}

private fun item(c: Channel, names: Map<String, String>, urlOf: (Channel) -> String) =
    Item(c.streamId.toString(), PKind.LIVE, c.name, null, urlOf(c), c.logo, names[c.categoryId] ?: "")

/** The whole channel list as the player wants it: seconds to build with a large playlist, so it is built once and kept. */
private object LiveList {
    private var key: List<Any>? = null
    private var value: Pair<Map<String, String>, List<Item>> = emptyMap<String, String>() to emptyList()

    @Synchronized
    fun get(catalog: CatalogRepository, accountId: Long, urlOf: (Channel) -> String): Pair<Map<String, String>, List<Item>> {
        // the sample address changes with the server, the user or the password
        val wanted = listOf(catalog, accountId, catalog.catalogVersion.value, urlOf(Channel(0, "", null, "")))
        if (wanted != key) {
            val names = catalog.categories(accountId, Kind.LIVE).associate { it.id to it.name }
            value = names to catalog.firstChannels(accountId, Int.MAX_VALUE).map { item(it, names, urlOf) }
            key = wanted
        }
        return value
    }
}

/** Blocking. Called when Direct opens, so that going full screen shows the controls at once. */
fun warmLivePlayer(ctx: Context, catalog: CatalogRepository, accountId: Long, urlOf: (Channel) -> String) {
    Profiles.preload(ctx)
    LiveList.get(catalog, accountId, urlOf)
}

/** The player's writes, done in the background in TN TV's database. */
private class Bridge(private val env: PlayerEnv, private val request: PlayRequest, private val episodeIds: Map<Pair<Int, Int>, String>) : PlayerBridge {
    override fun toggleFavorite(id: String) {
        id.toIntOrNull()?.let { env.favs.toggle(Kind.LIVE, it) }
    }

    override fun nowPlaying(id: String) { id.toIntOrNull()?.let(env.onLive) }

    override fun addWatchSeconds(id: String, seconds: Long) {
        val stream = id.toIntOrNull() ?: return
        env.io.launch(Dispatchers.IO) { env.user.addWatchSeconds(env.accountId, stream, seconds) }
    }

    override fun saveProgress(e: Entry) {
        val kind = request.kind
        val itemId = when (kind) {
            Kind.MOVIE -> request.id
            Kind.SERIES -> episodeIds[e.season to e.ep] ?: return
            Kind.LIVE -> return
        }
        env.io.launch(Dispatchers.IO) {
            // A few seconds is not worth remembering. A finished title is kept: its tile shows "watched".
            if (e.pos > 5_000) env.user.saveResume(
                env.accountId, kind, itemId, e.pos, e.dur,
                if (kind == Kind.SERIES) request.seriesId else 0, e.season, e.ep,
            )
        }
    }
}
