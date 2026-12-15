package com.borealis.tv

import com.borealis.tv.ui.theme.tvStyle



import com.borealis.tv.ui.common.Prompt

import com.borealis.tv.data.refreshDue

import com.borealis.tv.data.RefreshResult



import androidx.compose.ui.unit.sp

import androidx.compose.ui.unit.dp

import androidx.compose.ui.Alignment

import androidx.compose.foundation.layout.padding




import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.withFrameNanos
import com.borealis.tv.ui.vod.LocalPlaybackCount
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.saveable.rememberSaveable
import com.borealis.tv.model.Channel
import com.borealis.tv.model.Kind
import com.borealis.tv.player.PlayRequest
import com.borealis.tv.player.PlayerEnv
import com.borealis.tv.player.PlayerHost
import com.ipvio.stream.ScreenAwake
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.borealis.tv.ui.live.AllChannels
import com.borealis.tv.ui.home.Showcase
import com.borealis.tv.ui.home.ShowcaseState
import com.borealis.tv.ui.vod.MovieDetail
import com.borealis.tv.ui.vod.SeriesDetail
import com.borealis.tv.ui.login.LoginScreen
import com.borealis.tv.ui.settings.SettingsScreen
import com.borealis.tv.ui.shell.Section
import com.borealis.tv.ui.shell.Shell
import com.borealis.tv.ui.vod.MoviesScreen
import com.borealis.tv.ui.vod.VodServices
import com.borealis.tv.ui.vod.SeriesScreen
import com.borealis.tv.ui.theme.LocalTheme
import com.borealis.tv.ui.theme.Themes

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ScreenAwake.attach(this) // the player keeps the screen on while it plays
        val container = (application as BorealisApp).container
        setContent { CompositionLocalProvider(LocalContainer provides container) { Root(container) } }
    }

    override fun onDestroy() {
        ScreenAwake.detach(this)
        super.onDestroy()
    }
}

@Composable
private fun Root(c: AppContainer) {
    LaunchedEffect(Unit) { c.settings.load() }
    val loaded by c.settings.loaded.collectAsState()
    val fontId by c.settings.fontId.collectAsState()
    LaunchedEffect(fontId, loaded) { if (loaded) com.borealis.tv.ui.theme.Fonts.use(fontId) }
    val themeId by c.settings.themeId.collectAsState()
    val active by c.settings.activeAccountId.collectAsState()
    val theme = Themes.byId(themeId)
    val skin by c.settings.skin.collectAsState()
    val menuStyle by c.settings.menuStyle.collectAsState()
    val ambient = remember { com.borealis.tv.ui.theme.Ambient() }
    // The cinema look draws larger and lends the player its colours; the others keep the player as it was
    androidx.compose.runtime.SideEffect {
        val cinema = skin == com.borealis.tv.ui.theme.SKIN_CINEMA
        com.borealis.tv.ui.theme.Fonts.boost = if (cinema) 1.3f else 1f
        com.ipvio.stream.Look.original() // the player keeps its own look, whatever look the app has
    }
    CompositionLocalProvider(androidx.compose.foundation.LocalIndication provides com.borealis.tv.ui.shell.NoShade, LocalTheme provides theme, com.borealis.tv.ui.theme.LocalSkin provides skin, com.borealis.tv.ui.theme.LocalAmbient provides ambient, com.borealis.tv.ui.theme.LocalMenuSide provides (menuStyle == "side")) {
        Box(Modifier.fillMaxSize().background(theme.bgDark)) {
            when {
                !loaded -> Unit // settings are read off the main thread; plain dark background meanwhile
                active == null -> LoginScreen(onDone = { /* active account is set by the login flow */ })
                else -> AppRoot(c, active!!)
            }
        }
    }
}

@Composable
private fun AppRoot(c: AppContainer, accountId: Long) {
    var section by rememberSaveable { mutableStateOf(Section.LIVE) }
    var atStart by rememberSaveable { mutableStateOf(true) } // poster showcase until a section is chosen
    var featured by rememberSaveable { mutableStateOf<Int?>(null) } // film page opened from the showcase
    var featuredSeries by rememberSaveable { mutableStateOf(false) } // …or a series page
    val showcase = remember(accountId) { ShowcaseState() }
    val billboard = remember(accountId) { com.borealis.tv.ui.home.BillboardState() }
    val homeStyle by c.settings.homeStyle.collectAsState()
    val tileStyle by c.settings.tileStyle.collectAsState()
    val liveStyle by c.settings.liveStyle.collectAsState()
    val vod = remember(c) { VodServices(c.user, c.catalog, c.client) { id -> c.vault.get(id) } }
    var playbackCount by remember { mutableStateOf(0) } // bumped when the player closes so "most watched" refreshes
    var playing by remember { mutableStateOf<Pair<PlayRequest, PlayerEnv>?>(null) }
    var adding by remember { mutableStateOf(false) }
    var again by remember { mutableStateOf(0) } // the open tab pressed again: its section starts over
    var ready by remember { mutableStateOf<com.borealis.tv.player.PreparedPlayer?>(null) }
    var opening by remember { mutableStateOf(false) }
    var placedByDirect by remember { mutableStateOf(false) } // Direct has already put the remote on the channel
    var lastLive by remember { mutableStateOf<Int?>(null) } // channel the full-screen player was on
    var beforeLive by remember { mutableStateOf<Int?>(null) } // …and the one before it
    var quitAsked by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    val liveEngine = remember(accountId) { com.borealis.tv.ui.live.LiveEngine() }
    val liveSource = remember(accountId) { com.borealis.tv.ui.live.LiveSource(c, accountId) }
    val scope = rememberCoroutineScope()
    // The player takes the focus; when it closes it goes back to the tile or button that started it (not to the banner).
    val sections = remember { FocusRequester() }
    LaunchedEffect(playing == null) {
        if (playing == null && placedByDirect) { placedByDirect = false; return@LaunchedEffect }
        if (playing == null && playbackCount > 0) {
            withFrameNanos {}
            runCatching { sections.restoreFocusedChild() }
        }
    }
    val favs = remember(accountId) { com.borealis.tv.ui.common.FavState(c.user, accountId, c.appScope) }

    val playerContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    fun playLive(ch: Channel, list: List<Channel>) {
        if (opening) return
        opening = true
        scope.launch {
          try {
            val creds = withContext(Dispatchers.IO) {
                val a = c.user.account(accountId); val p = c.vault.get(accountId)
                if (a != null && p != null) a to p else null
            } ?: return@launch
            val (a, p) = creds
            val previous = lastLive?.takeIf { it != ch.streamId } ?: beforeLive
            val env = PlayerEnv(
                accountId, c.user, c.catalog, favs, c.appScope, urlOf = { x -> c.client.streamUrl(a, p, Kind.LIVE, x.streamId, "ts") },
                onLive = { if (it != lastLive) { beforeLive = lastLive; lastLive = it }; liveEngine.channelId = it },
                shared = liveEngine.player, sharedView = liveEngine.view, previous = previous,
            )
            sections.saveFocusedChild()
            val request = PlayRequest(Kind.LIVE, ch.streamId.toString(), ch.name, liveEngine.playingUrl(ch.streamId) ?: env.urlOf(ch), list, 0)
            ready = com.borealis.tv.player.preparePlayer(playerContext, request, env)
            playing = request to env
          } finally { opening = false }
        }
    }
    fun playVod(req: PlayRequest) {
        sections.saveFocusedChild()
        ready = null
        playing = req to PlayerEnv(accountId, c.user, c.catalog, favs, c.appScope)
    }

    // Direct is open: get the full-screen player's channel list ready before it is asked for
    val playlist by c.catalog.catalogVersion.collectAsState()
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    LaunchedEffect(accountId, section, atStart, playlist) {
        if (atStart || section != Section.LIVE) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val a = c.user.account(accountId); val p = c.vault.get(accountId)
            if (a != null && p != null) com.borealis.tv.player.warmLivePlayer(appContext, c.catalog, accountId) { x -> c.client.streamUrl(a, p, Kind.LIVE, x.streamId, "ts") }
        }
    }

    // The playlist reads itself again when it is due, a little after the start and never during playback
    LaunchedEffect(accountId) {
        kotlinx.coroutines.delay(12_000)
        while (playing != null) kotlinx.coroutines.delay(15_000)
        val done = withContext(Dispatchers.IO) {
            val a = c.user.account(accountId)
            val p = c.vault.get(accountId)
            if (a == null || p == null || !(c.catalog.needsYears(accountId) || refreshDue(c.settings.refreshMode.value, c.user.lastRefresh(accountId), System.currentTimeMillis()))) false
            else c.catalog.refresh(a, p) is RefreshResult.Done
        }
        if (done) { notice = "Liste actualisée"; kotlinx.coroutines.delay(5_000); notice = null }
    }

    // The sections stay composed under the player, so Back returns to exactly where the user was (detail page, scroll, focus).
    androidx.compose.runtime.CompositionLocalProvider(com.borealis.tv.ui.common.LocalFavs provides favs, LocalPlaybackCount provides playbackCount) {
    Box(Modifier.fillMaxSize()) {
        // Back on the start screen asks before leaving (anything above handles Back first)
        BackHandler(enabled = atStart && featured == null && playing == null && !adding) { quitAsked = true }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (playing != null || adding) 0f else 1f }.focusRequester(sections).focusGroup()) {
        val home: (() -> Unit)? = if (atStart) null else ({ atStart = true; featured = null })
        Shell(section, { if (it == section && !atStart) again++; section = it; atStart = false; featured = null }, backEnabled = playing == null && !adding, onHome = home) {
            val film = featured
            if (atStart && film != null) {
                BackHandler(enabled = playing == null) { featured = null }
                if (featuredSeries) SeriesDetail(accountId, film, vod, ::playVod) { featured = it } else MovieDetail(accountId, film, vod, ::playVod) { featured = it }
            } else if (atStart && homeStyle == "billboard") com.borealis.tv.ui.home.Billboard(accountId, c.catalog, billboard) { featuredSeries = it.series; featured = it.id }
            else if (atStart && homeStyle == "projection") com.borealis.tv.ui.home.Projection(accountId, c.catalog, vod, billboard, tileStyle) { featuredSeries = it.series; featured = it.id }
            else if (atStart && homeStyle == "editorial") com.borealis.tv.ui.home.Editorial(accountId, c.catalog, billboard) { featuredSeries = it.series; featured = it.id }
            else if (atStart && homeStyle == "gallery") com.borealis.tv.ui.home.Gallery(accountId, c.catalog, billboard) { featuredSeries = it.series; featured = it.id }
            else if (atStart && homeStyle == "showpiece") com.borealis.tv.ui.home.Showpiece(accountId, c.catalog, billboard) { featuredSeries = it.series; featured = it.id }
            else if (atStart && homeStyle == "lounge") com.borealis.tv.ui.home.Lounge(accountId, c.catalog, billboard, onGo = { section = it; atStart = false; featured = null }) { featuredSeries = it.series; featured = it.id }
            else if (atStart) Showcase(accountId, c.catalog, showcase) { featuredSeries = it.series; featured = it.id } else androidx.compose.runtime.key(again) { when (section) {
                Section.LIVE -> AllChannels(accountId, c.user, c.catalog, ::playLive, liveSource, covered = playing != null || adding, lastLive = lastLive, engine = liveEngine, style = liveStyle)
                Section.MOVIES -> MoviesScreen(accountId, vod, ::playVod)
                Section.SERIES -> SeriesScreen(accountId, vod, ::playVod)
                Section.SEARCH -> com.borealis.tv.ui.search.SearchScreen(accountId, c, vod, liveEngine, covered = playing != null, onPlayLive = ::playLive, onPlayVod = ::playVod)
                Section.SETTINGS -> SettingsScreen(accountId, c) { adding = true }
            } }
        }
        }
        // The live picture: one surface, on the preview frame or full screen, under the player's controls
        com.borealis.tv.ui.live.LiveVideoLayer(
            liveEngine, full = playing?.first?.kind == Kind.LIVE,
            hidden = adding || (playing != null && playing?.first?.kind != Kind.LIVE),
        )
        if (adding) {
            BackHandler { adding = false }
            LoginScreen(onDone = { adding = false; playbackCount++ }, onCancel = { adding = false })
        }
        playing?.let { (req, env) ->
            PlayerHost(req, env, ready) {
                // Direct puts the remote back on the channel itself
                if (req.kind == Kind.LIVE && !atStart && section == Section.LIVE) placedByDirect = true
                playing = null; ready = null; playbackCount++
            }
        }
        notice?.let { Notice(it) }
        if (quitAsked) {
            Prompt("Osti IPTV", "Quitter l'application ?", "", "Oui, quitter", "Non, rester",
                onPrimary = { quitAsked = false; activity?.finishAndRemoveTask() }, onSecondary = { quitAsked = false })
        }
    }
    }
}

/** A short line at the top of the screen. Never takes the focus. */
@Composable
private fun Notice(text: String) {
    val t = LocalTheme.current
    Box(Modifier.fillMaxSize().padding(top = 18.dp), contentAlignment = Alignment.TopCenter) {
        androidx.compose.foundation.text.BasicText(
            text, style = tvStyle(color = t.text, fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
            modifier = Modifier.background(t.surfaceFocused, androidx.compose.foundation.shape.RoundedCornerShape(50)).padding(horizontal = 20.dp, vertical = 9.dp),
        )
    }
}
