package com.borealis.tv.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** Tiny app settings. Loaded once off the main thread by [load]; writes use apply() (never commit()). */
class Settings(private val app: Context) {
    private var prefs: SharedPreferences? = null

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded
    private val _theme = MutableStateFlow("nuit")
    val themeId: StateFlow<String> = _theme
    private val _font = MutableStateFlow("moderne")
    val fontId: StateFlow<String> = _font
    private val _home = MutableStateFlow("projection")
    /** The start screen: "carousel" (3D posters) or "billboard" (large picture and rails). */
    val homeStyle: StateFlow<String> = _home
    private val _skin = MutableStateFlow("cinema")
    /** The look of the whole app: "cinema", "editorial" or "glass". */
    val skin: StateFlow<String> = _skin
    private val _tiles = MutableStateFlow("wide")
    /** How the row of posters of the start screen is composed: "wide" (the chosen one opens into a card), "arc" (a curved row) or "plain". */
    val tileStyle: StateFlow<String> = _tiles
    private val _live = MutableStateFlow("stage")
    val liveStyle: StateFlow<String> = _live
    fun setLiveStyle(id: String) {
        _live.value = id
        prefs?.edit()?.putString("direct", id)?.apply()
    }
    private val _menu = MutableStateFlow("top")
    /** Where the menu of the cinema look sits: "top" or "side". */
    val menuStyle: StateFlow<String> = _menu
    private val _refresh = MutableStateFlow("weekly")
    /** When the playlist is read again by itself: "manual", "open", "daily" or "weekly". */
    val refreshMode: StateFlow<String> = _refresh
    private val _active = MutableStateFlow<Long?>(null)
    val activeAccountId: StateFlow<Long?> = _active

    suspend fun load() = withContext(Dispatchers.IO) {
        val p = app.getSharedPreferences("borealis_settings", Context.MODE_PRIVATE)
        prefs = p
        _theme.value = p.getString("theme", "nuit") ?: "nuit"
        _font.value = p.getString("font", "moderne") ?: "moderne"
        _home.value = p.getString("home", "projection") ?: "projection"
        _skin.value = p.getString("skin", "cinema") ?: "cinema"
        // The first start with the cinema look brings its design, font and start screen along (later changes are the user's)
        if (!p.contains("skin_v4")) {
            _skin.value = "cinema"; _theme.value = "or"; _font.value = "moderne"; _home.value = "projection"
            p.edit().putString("skin", "cinema").putString("theme", "or").putString("font", "moderne").putString("home", "projection").putBoolean("skin_v4", true).apply()
        }
        // the Netflix row was asked for: chosen once, the other rows stay a choice in Réglages
        if (!p.getBoolean("rank_row", false)) p.edit().putString("tiles", "netflix").putBoolean("rank_row", true).apply()
        _tiles.value = p.getString("tiles", "netflix") ?: "netflix"
        _live.value = p.getString("direct", "stage") ?: "stage"
        _menu.value = p.getString("menu", "top") ?: "top"
        _refresh.value = p.getString("refresh", "weekly") ?: "weekly"
        _active.value = p.getLong("active", -1L).takeIf { it >= 0 }
        _loaded.value = true
    }

    fun setTheme(id: String) {
        _theme.value = id
        prefs?.edit()?.putString("theme", id)?.apply()
    }

    fun setFont(id: String) {
        _font.value = id
        prefs?.edit()?.putString("font", id)?.apply()
    }

    fun setHomeStyle(id: String) {
        _home.value = id
        prefs?.edit()?.putString("home", id)?.apply()
    }

    fun setSkin(id: String) {
        _skin.value = id
        prefs?.edit()?.putString("skin", id)?.apply()
        when (id) {
            "cinema" -> { setTheme("or"); setFont("moderne"); setHomeStyle("projection") }
            "editorial" -> { setTheme("acide"); setFont("moderne"); setHomeStyle("editorial") }
            else -> { setTheme("nuit"); setFont("moderne"); setHomeStyle("carousel") }
        }
    }

    fun setTileStyle(id: String) {
        _tiles.value = id
        prefs?.edit()?.putString("tiles", id)?.apply()
    }

    fun setMenuStyle(id: String) {
        _menu.value = id
        prefs?.edit()?.putString("menu", id)?.apply()
    }

    fun setRefreshMode(id: String) {
        _refresh.value = id
        prefs?.edit()?.putString("refresh", id)?.apply()
    }

    fun setActive(id: Long?) {
        _active.value = id
        prefs?.edit()?.putLong("active", id ?: -1L)?.apply()
    }
}
