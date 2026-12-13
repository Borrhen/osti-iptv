// TN TV: stand-ins for the parts of IPVIO Stream the player refers to but TN TV does not have.
// - settings the player really reads/writes (SharedPreferences, apply() only);
// - the links to TN TV's database (favourites, resume, recently watched), set by com.borealis.tv.player.PlayerHost;
// - empty versions of the absent subsystems (live buffer/rewind, recording, TV guide, catch-up, sport, portals).
package com.ipvio.stream

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

// ---------------------------------------------------------------- Preferences

/** One cached SharedPreferences per name. [preload] must run off the main thread before the player is shown (StrictMode). */
object Profiles {
    private val cache = ConcurrentHashMap<String, SharedPreferences>()
    private val NAMES = listOf("ipvio_settings", "ipvio_tracks", "ipvio_catfavs", "ipvio_playerbtns", "ipvio_dual", "ipvio_sync", "ipvio_playback", "ipvio_dead", "ipvio_hist")

    fun sp(c: Context, name: String): SharedPreferences =
        cache.getOrPut(name) { c.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE) }

    /** Reads every preference file the player uses and initialises the objects that cache them. Blocking. */
    fun preload(c: Context) {
        NAMES.forEach { sp(c, it).all }
        AppSettings.init(c)
        PlaybackPrefs.init(c)
        DeviceCaps.init(c)
        DeadLinks.init(c)
        PlayerSync.init(c)
        PlayerButtonPrefs.init(c)
        DualPrefs.init(c)
        SoftAudio.available(c)
        PlayerLocale.locale = Lang.locale()
        General.sys24 = android.text.format.DateFormat.is24HourFormat(c)
    }
}

/** The members of IPVIO's AppSettings the player uses, with the same defaults and keys. */
object AppSettings {
    var subSize by mutableIntStateOf(1)
    var subColor by mutableIntStateOf(0)
    var subBg by mutableIntStateOf(1)
    var subEdge by mutableIntStateOf(2)
    var audioLang by mutableStateOf("")
    var audioLang2 by mutableStateOf("")
    var subLang by mutableStateOf("")
    var subMode by mutableIntStateOf(TrackLogic.SUB_OFF)
    var ccPref by mutableStateOf(false)
    var skipIntro by mutableStateOf(true)
    var showInfo by mutableStateOf(true)
    var seekStep by mutableIntStateOf(10)
    var autoNext by mutableStateOf(true)
    var hideSec by mutableIntStateOf(4)
    var showEndTime by mutableStateOf(true)
    var autoSkipIntro by mutableStateOf(false)
    var autoSkipOutro by mutableStateOf(false)
    var clockOn by mutableStateOf(false)
    var autoFps by mutableStateOf(true)
    var clockBg by mutableStateOf(true)
    var clockBgOpacity by mutableIntStateOf(40)
    var bufferMode by mutableIntStateOf(0)
    var bufferLearned by mutableIntStateOf(0)
    private var bufferClean = 0
    var clockPos by mutableIntStateOf(0)
    var clockOpacity by mutableIntStateOf(70)
    var clockSize by mutableIntStateOf(1)
    var aspect by mutableIntStateOf(0)
    @Volatile private var inited = false

    private fun prefs(c: Context) = Profiles.sp(c, "ipvio_settings")

    @Synchronized
    fun init(c: Context) {
        if (inited) return
        inited = true
        val p = prefs(c)
        subSize = p.getInt("sub_size", 1).coerceIn(0, SubStyle.SIZES.lastIndex)
        subColor = p.getInt("sub_color", 0).coerceIn(0, SubStyle.COLORS.lastIndex)
        subBg = p.getInt("sub_bg", 1).coerceIn(0, SubStyle.BGS.lastIndex)
        subEdge = p.getInt("sub_edge", 2).coerceIn(0, SubStyle.EDGES.lastIndex)
        audioLang = p.getString("audio_lang", "") ?: ""
        audioLang2 = p.getString("audio_lang2", "") ?: ""
        subLang = p.getString("sub_lang", "") ?: ""
        subMode = p.getInt("sub_mode", TrackLogic.SUB_OFF).coerceIn(0, 2)
        ccPref = p.getBoolean("cc_pref", false)
        skipIntro = p.getBoolean("skip_intro", true)
        showInfo = p.getBoolean("show_info", true)
        seekStep = p.getInt("seek_step", 10).coerceIn(5, 120)
        autoNext = p.getBoolean("auto_next", true)
        hideSec = p.getInt("hide_sec", 4).coerceIn(3, 15)
        showEndTime = p.getBoolean("show_end", true)
        autoSkipIntro = p.getBoolean("auto_skip", false)
        autoSkipOutro = p.getBoolean("auto_outro", false)
        clockOn = p.getBoolean("clock_on", false)
        autoFps = p.getBoolean("auto_fps", true)
        clockBg = p.getBoolean("clock_bg", true)
        clockBgOpacity = p.getInt("clock_bg_op", 40).coerceIn(10, 100)
        bufferMode = p.getInt("buf_mode", 0).coerceIn(0, 3)
        bufferLearned = p.getInt("buf_learned", 0).coerceIn(0, 2)
        bufferClean = p.getInt("buf_clean", 0).coerceAtLeast(0)
        clockPos = p.getInt("clock_pos", 0).coerceIn(0, 3)
        clockOpacity = p.getInt("clock_opacity", 70).coerceIn(20, 100)
        clockSize = p.getInt("clock_size", 1).coerceIn(0, 2)
        aspect = p.getInt("aspect", General.defaultAspect).coerceIn(0, General.ASPECT_NAMES.lastIndex)
    }

    /** TN TV: the picture format chosen in the player is kept. */
    fun saveAspect(c: Context, v: Int) {
        aspect = v
        prefs(c).edit().putInt("aspect", v).apply()
    }

    fun subLangEffective(): String = subLang.ifEmpty { Lang.code() }

    fun setSub(c: Context, size: Int, color: Int, bg: Int, edge: Int) {
        subSize = size; subColor = color; subBg = bg; subEdge = edge
        prefs(c).edit().putInt("sub_size", size).putInt("sub_color", color).putInt("sub_bg", bg).putInt("sub_edge", edge).apply()
    }

    fun setClock(c: Context, on: Boolean, pos: Int, opacity: Int, size: Int) {
        clockOn = on; clockPos = pos; clockOpacity = opacity; clockSize = size
        prefs(c).edit().putBoolean("clock_on", on).putInt("clock_pos", pos).putInt("clock_opacity", opacity).putInt("clock_size", size).apply()
    }

    fun setClockBg(c: Context, on: Boolean, opacity: Int) {
        clockBg = on; clockBgOpacity = opacity.coerceIn(10, 100)
        prefs(c).edit().putBoolean("clock_bg", on).putInt("clock_bg_op", clockBgOpacity).apply()
    }

    fun setPlayer(c: Context, skip: Boolean, info: Boolean, step: Int) {
        skipIntro = skip; showInfo = info; seekStep = step
        prefs(c).edit().putBoolean("skip_intro", skip).putBoolean("show_info", info).putInt("seek_step", step).apply()
    }

    fun setPlayerExtra(c: Context, autoNext: Boolean, hideSec: Int, endTime: Boolean, autoSkip: Boolean) {
        this.autoNext = autoNext
        this.hideSec = hideSec.coerceIn(3, 15)
        showEndTime = endTime
        autoSkipIntro = autoSkip
        prefs(c).edit().putBoolean("auto_next", autoNext).putInt("hide_sec", this.hideSec)
            .putBoolean("show_end", endTime).putBoolean("auto_skip", autoSkip).apply()
    }

    fun setAutoOutro(c: Context, on: Boolean) {
        autoSkipOutro = on
        prefs(c).edit().putBoolean("auto_outro", on).apply()
    }

    fun learnBuffer(c: Context) {
        bufferLearned = BufferLogic.bump(bufferMode, bufferLearned); bufferClean = 0
        prefs(c).edit().putInt("buf_learned", bufferLearned).putInt("buf_clean", 0).apply()
    }

    fun bufferPlayback(c: Context, clean: Boolean) {
        val r = BufferLogic.afterPlayback(bufferMode, bufferLearned, bufferClean, clean)
        if (r[0] == bufferLearned && r[1] == bufferClean) return
        bufferLearned = r[0]; bufferClean = r[1]
        prefs(c).edit().putInt("buf_learned", r[0]).putInt("buf_clean", r[1]).apply()
    }
}

// ---------------------------------------------------------------- General look and language

object General {
    /** French, like the rest of TN TV. */
    const val lang = "fr"
    var sys24 = true
    const val defaultAspect = 0
    val ASPECT_NAMES = listOf("Einpassen", "Zuschneiden", "Strecken", "Zoom 115 %", "Zoom 133 %", "4:3")

    /** The app's own font, like every other screen. */
    fun fontFamily(): FontFamily? = com.borealis.tv.ui.theme.Fonts.regular
}

/** The player's colours: IPVIO's own (green on navy) unless the app's cinema look lends it its own. Read while drawing, so a change shows at once. */
object Look {
    var bg by mutableStateOf(Color(0xFF0B0F19))
    var surf by mutableStateOf(Color(0xFF151B2A))
    var surf2 by mutableStateOf(Color(0xFF1F2739))
    var accent1 by mutableStateOf(Color(0xFF4ADE80))
    var accent2 by mutableStateOf(Color(0xFF86EFAC))
    var onAccent by mutableStateOf(Color(0xFF0B0F19))
    /** True with the cinema look: panels turn obsidian. */
    var cinema by mutableStateOf(false)
    const val motion = 2

    fun original() { bg = Color(0xFF0B0F19); surf = Color(0xFF151B2A); surf2 = Color(0xFF1F2739); accent1 = Color(0xFF4ADE80); accent2 = Color(0xFF86EFAC); onAccent = Color(0xFF0B0F19); cinema = false }
    fun lend(bg: Color, surf: Color, surf2: Color, accent1: Color, accent2: Color, onAccent: Color) {
        this.bg = bg; this.surf = surf; this.surf2 = surf2; this.accent1 = accent1; this.accent2 = accent2; this.onAccent = onAccent; cinema = true
    }
}

fun focusScale(target: Float): Float = target

object DevicePerf { const val reduceVisuals = false }

object LiveSettings { const val upIsNext = false }

// ---------------------------------------------------------------- Links to TN TV (set by PlayerHost)

/** What the app does for the player. Calls come from the main thread; the app writes to its database in the background. */
interface PlayerBridge {
    fun toggleFavorite(id: String)
    fun saveProgress(e: Entry)
    fun addWatchSeconds(id: String, seconds: Long)
    /** The live channel on screen (it changes when zapping with Up/Down). */
    fun nowPlaying(id: String) {}
}

object TnBridge { var current: PlayerBridge? = null }

/** Favourite live channels (ids as in [Item.id]); the app keeps this list in step with its database. */
object Library {
    val favs = mutableStateListOf<String>()
    fun isFav(id: String): Boolean = id in favs
    fun toggleFav(c: Context, id: String) {
        if (!favs.remove(id)) favs.add(0, id)
        TnBridge.current?.toggleFavorite(id)
    }
}

/** Recently watched live channels, newest first. */
object History {
    val ids = mutableStateListOf<String>()
    private var key = "ids"

    /** [account] keeps the lists of two playlists apart. */
    fun load(c: Context, account: Long) {
        key = "ids$account"
        val l = (Profiles.sp(c, "ipvio_hist").getString(key, "") ?: "").split("\n").filter { it.isNotBlank() }
        ids.clear(); ids.addAll(l)
    }

    private fun save(c: Context) = Profiles.sp(c, "ipvio_hist").edit().putString(key, ids.joinToString("\n")).apply()

    fun add(c: Context, id: String) {
        if (id.firstOrNull()?.isDigit() != true) return   // only live channels have plain numeric ids
        ids.remove(id)
        ids.add(0, id)
        while (ids.size > 80) ids.removeAt(ids.lastIndex)
        save(c)
    }

    fun remove(c: Context, id: String) { if (ids.remove(id)) save(c) }
}

internal fun removeRecent(ctx: Context, item: Item) {
    History.remove(ctx, item.id)
    android.widget.Toast.makeText(ctx, Lang.tr("Aus „Zuletzt gesehen“ entfernt"), android.widget.Toast.LENGTH_SHORT).show()
}

data class Entry(
    val itemId: String, val title: String, val url: String, val pos: Long, val dur: Long, val ts: Long,
    val season: Int = 0, val ep: Int = 0, val next: Boolean = false
)

object WatchStore {
    /** [next] (IPVIO's "continue watching" row) is not used: TN TV keeps the position per episode. */
    fun save(c: Context, e: Entry, next: Entry? = null) { TnBridge.current?.saveProgress(e) }
}

/** Covered by [WatchStore] in TN TV. */
object EpProgress { fun put(c: Context, id: String, season: Int, ep: Int, pos: Long, dur: Long) {} }

object DetailReturn { fun set(id: String, season: Int, episode: Int) {} }

// ---------------------------------------------------------------- Own channel lists: not in TN TV

object ChannelLists {
    val lists = mutableStateListOf<ChList>()
    fun byKey(key: String): ChList? = null
}

/** Without own lists the menu of a channel is only "favourite on/off". */
@Composable
fun ChannelMenu(item: Item, list: ChList?, extra: Any?, onClose: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(item.id) { Library.toggleFav(ctx, item.id); onClose() }
}

object ZapContext { var key: String? = null }

// ---------------------------------------------------------------- Variants, quality memory, intro times: single source in TN TV

object VariantPref { fun get(c: Context, id: String) = Triple<String?, String?, String?>(null, null, null) }
object QualityStore {
    fun get(id: String): String? = null
    fun put(c: Context, id: String, q: String) {}
}
object LiveQuality { fun put(c: Context, id: String, quality: String, fps: Int) {} }

data class Seg(val label: String, val start: Long, val end: Long)
object IntroDb { suspend fun get(tmdbId: Int, season: Int, episode: Int, durMs: Long): List<Seg> = emptyList() }
class EpMeta(val num: Int, val name: String)
object MetaRepo { suspend fun season(tmdbId: Int, season: Int, lang: String?): List<EpMeta> = emptyList() }

object EpisodeLogic {
    const val LONG = 60
    const val BLOCK = 30
}

object LangTagLogic {
    const val UNKNOWN = "?"
    fun stripDashTag(name: String): String = name
}

// ---------------------------------------------------------------- Network and diagnostics

object TlsFallback {
    fun isHostMismatch(e: Throwable?): Boolean {
        var t = e
        var depth = 0
        while (t != null && depth < 8) {
            if (t is javax.net.ssl.SSLPeerUnverifiedException) return true
            t = t.cause
            depth++
        }
        return false
    }
}

object Diag { fun report(text: String) { Log.w("TnPlayer", text) } }

/** Playlist-host failover, downloads and the live buffer wrap the data source in IPVIO; here it passes through. */
object HostFailover {
    object DataSourceWrapper { fun Factory(f: DataSource.Factory): DataSource.Factory = f }
}
object DownloadStore { fun playbackFactory(c: Context, f: DataSource.Factory): DataSource.Factory = f }
object TapAwareDataSource { fun Factory(f: DataSource.Factory): DataSource.Factory = f }

object StalkerLogic { fun isItem(url: String) = false }
object StalkerApi {
    const val lastDetail = ""
    suspend fun resolve(c: Context, url: String): String? = url
}

// ---------------------------------------------------------------- Absent: live buffer (rewind) and recording

class LiveTap(val url: String)

object LiveTimeshift {
    const val active = false
    val tap: LiveTap? = null
    fun wanted(url: String) = false
    fun start(c: Context, player: ExoPlayer, url: String) = false
    fun stop() {}
    fun seekBy(player: ExoPlayer, ms: Long) {}
    fun goLive(player: ExoPlayer) {}
    fun behindMs(player: ExoPlayer) = 0L
    fun reconnect(player: ExoPlayer) { player.seekToDefaultPosition(); player.prepare() }
}

object TapLogic { fun tappable(url: String) = false }

class Recording(val running: Boolean, val channelId: String)

object Recorder {
    val active: List<Recording> = emptyList()
    fun isRecording(id: String) = false
    fun stopFor(c: Context, id: String) {}
    fun start(c: Context, ch: Item, e: EpgEntry?, tap: LiveTap): Recording? = null
}

// ---------------------------------------------------------------- Absent: TV guide and catch-up

data class EpgEntry(val title: String, val desc: String, val start: Long, val end: Long)

object Epg {
    fun current(list: List<EpgEntry>): EpgEntry? = null
    fun peek(item: Item): List<EpgEntry>? = emptyList()
    suspend fun now(item: Item): List<EpgEntry> = emptyList()
    fun supported(item: Item) = false
}

object EpgFull {
    fun peek(item: Item): List<EpgEntry>? = emptyList()
    suspend fun get(item: Item): List<EpgEntry> = emptyList()
}

data class ArchiveRef(val chId: String, val chTitle: String, val prog: EpgEntry)

object Catchup {
    const val version = 0
    fun has(item: Item?) = false
    fun canPlay(item: Item?, e: EpgEntry, nowSec: Long) = false
    fun urlFor(item: Item, e: EpgEntry): String? = null
}

object CatchupLogic { fun neighbour(list: List<EpgEntry>, start: Long, dir: Int): EpgEntry? = null }

class ArchivePick(val show: EpgEntry, val offsetSec: Long)

object CatchupSeekLogic {
    fun target(nowSec: Long, stepSec: Long) = nowSec - stepSec
    fun pick(list: List<EpgEntry>, targetSec: Long): ArchivePick? = null
}

object GuideBack { val handler: (() -> Unit)? = null }

@Composable
fun Guide(
    channels: List<Item>, curId: String, focus: FocusRequester, onClose: () -> Unit, onArchive: (Item, EpgEntry) -> Unit,
    all: List<Item>, onPickIn: (Item, List<Item>) -> Unit, onPick: (Item) -> Unit
) {}

@Composable
fun ArchivePanel(current: Item?, channels: List<Item>, start: Long?, focus: FocusRequester, onClose: () -> Unit, onPick: (Item, EpgEntry) -> Unit) {}

private fun timeFormat(pattern: String) = SimpleDateFormat(pattern, PlayerLocale.locale)

/** Clock time in the device's 12/24-hour format. */
fun hhmm(sec: Long): String = timeFormat(if (General.sys24) "HH:mm" else "h:mm a").format(Date(sec * 1000))
fun dayLabel(sec: Long): String = timeFormat("EE dd.MM.").format(Date(sec * 1000))

// ---------------------------------------------------------------- Absent: simple mode, sport alerts, remote control, subtitle search

object Boomer { const val enabled = false }

@Composable
fun androidx.compose.foundation.layout.BoxScope.BoomerPlayerOverlay(title: String, tick: Int, failed: Boolean, onBack: () -> Unit) {}

object SportAlerts {
    const val miniOn = false
    val pinned: List<String> = emptyList()
}

@Composable
fun ScoreOverlayDialog(onClose: () -> Unit) {}

object RemoteHub {
    var nowTitle = ""
    var nowLive = false
    var player: ExoPlayer? = null
}

object AppNav {
    var openGuide = false
    var playing = false
}

// Online subtitles (OpenSubtitles, Arabic and French): see SubSearch.kt
