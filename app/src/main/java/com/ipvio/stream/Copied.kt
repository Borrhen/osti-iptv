package com.ipvio.stream

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// Small pieces copied unchanged from larger IPVIO Stream files (Store.kt, LiveTab.kt, DetailScreen.kt, Dropdown.kt, LiveLogic.kt, Round17Logic.kt)
object SubStyle {
    val SIZES = listOf("Klein" to 0.7f, "Normal" to 1f, "Groß" to 1.3f, "Sehr groß" to 1.7f, "Riesig" to 2.1f)
    val COLORS = listOf("Weiß" to 0xFFFFFFFFL, "Gelb" to 0xFFFFEB3BL, "Grün" to 0xFF69F0AEL, "Cyan" to 0xFF18FFFFL, "Pink" to 0xFFFF80ABL)
    val BGS = listOf("Keiner" to 0x00000000L, "Halbtransparent" to 0x99000000L, "Schwarz" to 0xFF000000L)
    val EDGES = listOf("Kein", "Schatten", "Kontur")
}

/** Key of the favorites in the category selection (Live TV and player). */
const val FAV_CAT = "#FAV"

/** Own channel list: name and channels in own order (channel IDs as with the favorites). */
data class ChList(val id: Int, val name: String, val ids: List<String>)

/** Create, fill and sort own channel lists (without Android, testable). */
object ChannelListLogic {
    const val MAX_NAME = 40
    /** Key of a list in the category selection (next to favorites and "ALL"). */
    const val PREFIX = "L:"

    fun key(l: ChList) = PREFIX + l.id
    fun idOfKey(k: String): Int? = if (k.startsWith(PREFIX)) k.removePrefix(PREFIX).toIntOrNull() else null

    fun cleanName(n: String): String = n.replace(Regex("[\\t\\n\\r]"), " ").trim().take(MAX_NAME)

    /** New list; empty name → "Senderliste N". */
    fun create(lists: List<ChList>, name: String, first: String? = null): List<ChList> {
        val id = (lists.maxOfOrNull { it.id } ?: 0) + 1
        val n = cleanName(name).ifEmpty { "Senderliste $id" }
        return lists + ChList(id, n, listOfNotNull(first))
    }

    fun rename(lists: List<ChList>, id: Int, name: String): List<ChList> {
        val n = cleanName(name)
        if (n.isEmpty()) return lists
        return lists.map { if (it.id == id) it.copy(name = n) else it }
    }

    fun delete(lists: List<ChList>, id: Int): List<ChList> = lists.filter { it.id != id }

    /** Append a channel at the end (no duplicate). */
    fun add(lists: List<ChList>, id: Int, ch: String): List<ChList> =
        lists.map { if (it.id == id && ch !in it.ids) it.copy(ids = it.ids + ch) else it }

    fun remove(lists: List<ChList>, id: Int, ch: String): List<ChList> =
        lists.map { if (it.id == id) it.copy(ids = it.ids - ch) else it }

    /** Move a channel by [delta] places (−1 = up). */
    fun move(lists: List<ChList>, id: Int, ch: String, delta: Int): List<ChList> = lists.map { l ->
        if (l.id != id) l else {
            val i = l.ids.indexOf(ch)
            val j = i + delta
            if (i < 0 || j !in l.ids.indices) l else l.copy(ids = l.ids.toMutableList().also { m -> m.removeAt(i); m.add(j, ch) })
        }
    }

    /** Channels of the list in its order; ones that no longer exist are skipped. */
    fun <T> resolve(l: ChList, byId: Map<String, T>): List<T> = l.ids.mapNotNull { byId[it] }

    /** Text form: one line per list "id TAB name TAB channel,channel,…". */
    fun encode(lists: List<ChList>): String = lists.joinToString("\n") { "${it.id}\t${cleanName(it.name)}\t${it.ids.joinToString(",")}" }

    fun decode(s: String?): List<ChList> {
        if (s.isNullOrBlank()) return emptyList()
        return s.split('\n').mapNotNull { line ->
            val p = line.split('\t')
            if (p.size != 3) return@mapNotNull null
            val id = p[0].toIntOrNull() ?: return@mapNotNull null
            ChList(id, p[1], p[2].split(',').filter { it.isNotBlank() })
        }
    }
}

/** Held Up/Down key in the channel list: time of the last repeat event (plain field, not state, so writing it never recomposes). */
object LiveHold {
    @Volatile var lastRepeat = 0L
    /** True while the key is held (a repeat arrived within the last 300 ms). */
    fun active(): Boolean = android.os.SystemClock.uptimeMillis() - lastRepeat < 300
    /** Time of the last repeat that was let through to the list (key-repeat throttle). */
    @Volatile var lastStep = 0L
}

/**
 * While Up/Down is held, the list jumps to the focused row at once instead of animating every step: the scroll animation of
 * one step takes longer than the pause between two held steps, so the list was animating without a break while new rows
 * were built. Single key presses keep the soft scrolling. Does nothing when the row is already fully visible.
 */
internal suspend fun holdJump(state: LazyListState, index: Int) {
    if (!LiveHold.active()) return
    val info = state.layoutInfo
    val row = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    val peek = 90   // same margin as the app-wide soft scrolling
    if (row.offset < info.viewportStartOffset) state.scrollToItem(index, -peek)
    else if (row.offset + row.size > info.viewportEndOffset) state.scrollToItem(index, -(info.viewportEndOffset - peek - row.size).coerceAtLeast(0))
}

fun openExternal(ctx: Context, url: String, title: String) {
    val i = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), "video/*").putExtra("title", title)
    try {
        ctx.startActivity(Intent.createChooser(i, "Externer Player").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION))
    } catch (e: Exception) {
        Toast.makeText(ctx, Lang.tr("Kein externer Player installiert (z. B. VLC)"), Toast.LENGTH_LONG).show()
    }
}

@Composable
fun FilterPill(text: String, active: Boolean, modifier: Modifier = Modifier, caret: Boolean = false, aicon: AIcon? = null, raw: Boolean = false, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    val s by animateFloatAsState(if (f) focusScale(1.06f) else 1f, label = "fp")
    val shape = RoundedCornerShape(50)
    // Consistent with the buttons of the detail page (round 15): slightly transparent with a fine border, selection filled light
    val c = ButtonColors(
        if (f) DS.FocusFill else if (active) Color(0x4DFFFFFF) else Color(0x33FFFFFF),
        if (f) DS.FocusInk else Color.White
    )
    Box(
        modifier.graphicsLayer { scaleX = s; scaleY = s }
            .height(dpx(42))
            .clip(shape)
            .background(c.bg)
            .border(1.dp, if (f) DS.FocusFill else if (active) Color(0xB3FFFFFF) else Color(0x40FFFFFF), shape)
            .onFocusChanged { f = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = dpx(18)),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (aicon != null) AppIcon(aicon, c.text, size = 17.dp)
            if (text.isNotEmpty()) Text(text, color = c.text, fontSize = spx(14.3f), fontWeight = FontWeight.SemiBold, maxLines = 1, raw = raw)
            if (caret) AppIcon(AIcon.Caret, c.text, size = 16.dp)
        }
    }
}

/** Pure formatting of the technical info (tested). */
object TechText {
    fun kbps(bps: Int): String = if (bps <= 0) "?" else if (bps >= 1_000_000) "%.1f Mbit/s".format(bps / 1_000_000.0) else "${bps / 1000} kbit/s"
    fun fps(f: Float): String = if (f <= 0f) "?" else if (Math.abs(f - Math.round(f)) < 0.01f) "${Math.round(f)}" else "%.3f".format(f)
    fun secs(ms: Long): String = "%.1f s".format(ms.coerceAtLeast(0L) / 1000.0)
}

/** Buffer levels for slow internet (addendum 18). Level 0 = Normal, 1 = Large, 2 = Very large. */
object BufferLogic {
    /** Effective level: mode 0 (Automatic) uses the learned level, 1 Normal, 2 Large, 3 Very large. */
    fun level(mode: Int, learned: Int): Int = when (mode) { 0 -> learned.coerceIn(0, 2); 1 -> 0; 2 -> 1; else -> 2 }

    /** Only the automatic mode learns; one level per call, at most 2. */
    fun bump(mode: Int, learned: Int): Int = if (mode == 0) (learned + 1).coerceAtMost(2) else learned

    /** T-069e: clean playbacks in a row after which the automatic mode steps one level down again. */
    const val RELAX_AFTER = 5

    /** T-069e: a playback counts as clean when it ran at least this long without the stutter that raises the level. */
    const val CLEAN_MS = 120_000L

    /**
     * T-069e: (learned level, clean count) after a playback ended. Before, the learned level only grew, so after one bad evening
     * every start kept waiting 2 or 4 s longer. Now [RELAX_AFTER] clean playbacks in a row lower it by one level. Short
     * playbacks (zapping) are not counted and do not reset the count; stutter resets it ([bump] is called then).
     */
    fun afterPlayback(mode: Int, learned: Int, cleanCount: Int, clean: Boolean): IntArray {
        if (mode != 0 || learned <= 0) return intArrayOf(learned.coerceAtLeast(0), 0)
        if (!clean) return intArrayOf(learned, cleanCount)
        val n = cleanCount + 1
        return if (n >= RELAX_AFTER) intArrayOf(learned - 1, 0) else intArrayOf(learned, n)
    }

    /** T-069e: whether a playback was clean: ready at [readyAtMs] (0 = never ready), no stutter, ran at least [CLEAN_MS]. */
    fun isClean(readyAtMs: Long, endMs: Long, stutter: Boolean): Boolean = readyAtMs > 0 && !stutter && endMs - readyAtMs >= CLEAN_MS

    /**
     * Byte limit of the buffer. The time targets (20-60 s) only work if the byte limit leaves room for them: a 4K movie
     * with 40 Mbit/s is 5 MB per second, so 14 MB hold barely 3 s and the player stalls on every small network hiccup.
     * So the limit grows with the Java heap (12 %, at most 64 MB) but never drops below the planned value. -1 = no limit of our own.
     */
    fun byteLimit(planned: Int, maxHeapBytes: Long): Int {
        if (planned <= 0) return planned
        val share = minOf(maxHeapBytes / 100 * 12, 64L * 1024 * 1024)
        return maxOf(planned.toLong(), share).toInt()
    }

    /** [base] = (min ms, max ms, start ms, rebuffer ms, byte limit or -1). */
    fun scale(base: IntArray, level: Int): IntArray {
        if (level <= 0) return base
        val m = level + 1
        val bytes = if (base[4] > 0) minOf(base[4].toLong() * m, 64L * 1024 * 1024).toInt() else base[4]
        return intArrayOf(base[0] * m, base[1] * m, base[2] + 2000 * level, base[3] + 4000 * level, bytes)
    }
}
