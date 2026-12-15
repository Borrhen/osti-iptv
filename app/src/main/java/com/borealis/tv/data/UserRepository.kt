package com.borealis.tv.data

import android.content.ContentValues
import com.borealis.tv.model.Account
import com.borealis.tv.model.Channel
import com.borealis.tv.model.Kind

data class Resume(val positionMs: Long, val durationMs: Long) {
    val watched: Boolean get() = durationMs > 0 && positionMs > durationMs * 0.95
    val fraction: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    /** Where "play" starts: a watched title starts over. */
    val startMs: Long get() = if (watched) 0L else positionMs
}

/** [seriesId], [season] and [number] are only set for episodes. */
data class ResumeEntry(val itemId: String, val resume: Resume, val seriesId: Int = 0, val season: Int = 0, val number: Int = 0)

object WatchMarks {
    /** Per series, the episode played last. [newestFirst] as returned by resumeEntries. */
    fun series(newestFirst: List<ResumeEntry>): Map<Int, ResumeEntry> =
        newestFirst.filter { it.seriesId != 0 }.distinctBy { it.seriesId }.associateBy { it.seriesId }

    /** The episode to land on when a series is opened: the last played one, or the next once it is watched. */
    fun episodeToOpen(episodeIds: List<String>, newestFirst: List<ResumeEntry>): String? {
        val last = newestFirst.firstOrNull { it.itemId in episodeIds } ?: return null
        val i = episodeIds.indexOf(last.itemId)
        return if (last.resume.watched) episodeIds.getOrElse(i + 1) { last.itemId } else last.itemId
    }
}
data class TrackPref(val audioLang: String?, val textLang: String?)

/** Everything the user decided or generated. A catalogue refresh never touches these tables. Blocking: call off the main thread. */
class UserRepository(private val db: Db) {

    // ---- accounts ----
    fun addAccount(name: String, server: String, user: String): Account {
        val id = db.writableDatabase.insertOrThrow("account", null, ContentValues().apply {
            put("name", name); put("server", server); put("user", user)
        })
        return Account(id, name, server, user)
    }

    fun accounts(): List<Account> = db.readableDatabase.rawQuery("SELECT id,name,server,user FROM account ORDER BY id", null).use { c ->
        buildList { while (c.moveToNext()) add(Account(c.getLong(0), c.getString(1), c.getString(2), c.getString(3))) }
    }

    fun account(id: Long): Account? = accounts().firstOrNull { it.id == id }

    fun removeAccount(id: Long) {
        val w = db.writableDatabase
        w.beginTransaction()
        try {
            val a = arrayOf(id.toString())
            listOf("account" to "id", "category" to "account_id", "channel" to "account_id", "movie" to "account_id", "series" to "account_id",
                "favorite" to "account_id", "watch_stat" to "account_id", "resume" to "account_id",
                "category_filter" to "account_id", "track_pref" to "account_id", "dismissed" to "account_id", "release" to "account_id")
                .forEach { (t, col) -> w.delete(t, "$col=?", a) }
            w.setTransactionSuccessful()
        } finally { w.endTransaction() }
    }

    fun lastRefresh(accountId: Long): Long = db.readableDatabase.rawQuery("SELECT last_refresh FROM account WHERE id=?", arrayOf(accountId.toString())).use {
        if (it.moveToFirst()) it.getLong(0) else 0L
    }

    fun setLastRefresh(accountId: Long, at: Long) {
        db.writableDatabase.execSQL("UPDATE account SET last_refresh=? WHERE id=?", arrayOf(at, accountId))
    }

    // ---- favourites ----
    fun favoriteIds(accountId: Long, kind: Kind): Set<Int> = db.readableDatabase.rawQuery(
        "SELECT item_id FROM favorite WHERE account_id=? AND kind=?", arrayOf(accountId.toString(), kind.ordinal.toString())
    ).use { c -> buildSet { while (c.moveToNext()) add(c.getInt(0)) } }

    /** Returns the new state (true = now a favourite). */
    fun toggleFavorite(accountId: Long, kind: Kind, itemId: Int): Boolean {
        val w = db.writableDatabase
        val args = arrayOf(accountId.toString(), kind.ordinal.toString(), itemId.toString())
        val deleted = w.delete("favorite", "account_id=? AND kind=? AND item_id=?", args)
        if (deleted > 0) return false
        w.insertOrThrow("favorite", null, ContentValues().apply { put("account_id", accountId); put("kind", kind.ordinal); put("item_id", itemId) })
        return true
    }

    // ---- watch statistics (live TV "most watched") ----
    fun addWatchSeconds(accountId: Long, streamId: Int, seconds: Long) {
        if (seconds <= 0) return
        val w = db.writableDatabase
        w.beginTransaction()
        try {
            // No UPSERT before SQLite 3.24 (minSdk 26 ships 3.18): insert-or-ignore then add.
            w.execSQL("INSERT OR IGNORE INTO watch_stat(account_id,stream_id,seconds) VALUES(?,?,0)", arrayOf(accountId, streamId))
            w.execSQL("UPDATE watch_stat SET seconds=seconds+? WHERE account_id=? AND stream_id=?", arrayOf(seconds, accountId, streamId))
            w.setTransactionSuccessful()
        } finally { w.endTransaction() }
    }

    fun watchStats(accountId: Long): Map<Int, Long> = db.readableDatabase.rawQuery(
        "SELECT stream_id, seconds FROM watch_stat WHERE account_id=?", arrayOf(accountId.toString())
    ).use { c -> buildMap { while (c.moveToNext()) put(c.getInt(0), c.getLong(1)) } }

    /** Most watched channels that still exist in the catalogue, best first. */
    fun topChannels(accountId: Long, limit: Int): List<Channel> {
        val ids = WatchRanking.rank(watchStats(accountId), limit = limit * 2) // some may have left the catalogue
        if (ids.isEmpty()) return emptyList()
        val byId = CatalogQueries.channelsByIds(db, accountId, ids).associateBy { it.streamId }
        return ids.mapNotNull { byId[it] }.take(limit)
    }

    // ---- resume ----
    /** Takes a film or a series off "Continue watching"; the position and the watched marks stay. */
    fun dismissResume(accountId: Long, kind: Kind, titleId: Int) {
        db.writableDatabase.insertWithOnConflict("dismissed", null, ContentValues().apply {
            put("account_id", accountId); put("kind", kind.ordinal); put("item_id", titleId)
        }, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun dismissedResumes(accountId: Long, kind: Kind): Set<Int> = db.readableDatabase.rawQuery(
        "SELECT item_id FROM dismissed WHERE account_id=? AND kind=?", arrayOf(accountId.toString(), kind.ordinal.toString())
    ).use { c -> buildSet { while (c.moveToNext()) add(c.getInt(0)) } }

    fun saveResume(
        accountId: Long, kind: Kind, itemId: String, positionMs: Long, durationMs: Long,
        seriesId: Int = 0, season: Int = 0, number: Int = 0,
    ) {
        db.writableDatabase.insertWithOnConflict("resume", null, ContentValues().apply {
            put("account_id", accountId); put("kind", kind.ordinal); put("item_id", itemId)
            put("position_ms", positionMs); put("duration_ms", durationMs); put("updated_at", System.currentTimeMillis())
            put("series_id", seriesId); put("season", season); put("number", number)
        }, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
        // watched again: it comes back to "Continue watching"
        val title = if (kind == Kind.SERIES) seriesId else itemId.toIntOrNull()
        if (title != null) db.writableDatabase.delete("dismissed", "account_id=? AND kind=? AND item_id=?", arrayOf(accountId.toString(), kind.ordinal.toString(), title.toString()))
    }

    fun loadResume(accountId: Long, kind: Kind, itemId: String): Resume? = db.readableDatabase.rawQuery(
        "SELECT position_ms,duration_ms FROM resume WHERE account_id=? AND kind=? AND item_id=?",
        arrayOf(accountId.toString(), kind.ordinal.toString(), itemId)
    ).use { if (it.moveToFirst()) Resume(it.getLong(0), it.getLong(1)) else null }

    fun clearResume(accountId: Long, kind: Kind, itemId: String) {
        db.writableDatabase.delete("resume", "account_id=? AND kind=? AND item_id=?", arrayOf(accountId.toString(), kind.ordinal.toString(), itemId))
    }

    /** Most recently played first. */
    fun resumeEntries(accountId: Long, kind: Kind, limit: Int): List<ResumeEntry> = db.readableDatabase.rawQuery(
        "SELECT item_id,position_ms,duration_ms,series_id,season,number FROM resume WHERE account_id=? AND kind=? ORDER BY updated_at DESC LIMIT ?",
        arrayOf(accountId.toString(), kind.ordinal.toString(), limit.toString())
    ).use { c -> buildList { while (c.moveToNext()) add(ResumeEntry(c.getString(0), Resume(c.getLong(1), c.getLong(2)), c.getInt(3), c.getInt(4), c.getInt(5))) } }

    // ---- category filters (Films / Séries), null = never set ----
    fun filter(accountId: Long, kind: Kind): Set<String>? {
        val rows = db.readableDatabase.rawQuery(
            "SELECT category_id FROM category_filter WHERE account_id=? AND kind=?", arrayOf(accountId.toString(), kind.ordinal.toString())
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        if (rows.isEmpty()) return null
        return rows.filter { it != MARKER }.toSet()
    }

    fun setFilter(accountId: Long, kind: Kind, ids: Set<String>) {
        val w = db.writableDatabase
        w.beginTransaction()
        try {
            val a = arrayOf(accountId.toString(), kind.ordinal.toString())
            w.delete("category_filter", "account_id=? AND kind=?", a)
            (ids + MARKER).forEach { id ->
                w.insertOrThrow("category_filter", null, ContentValues().apply { put("account_id", accountId); put("kind", kind.ordinal); put("category_id", id) })
            }
            w.setTransactionSuccessful()
        } finally { w.endTransaction() }
    }

    fun resetFilters(accountId: Long) {
        db.writableDatabase.delete("category_filter", "account_id=?", arrayOf(accountId.toString()))
    }

    // ---- remembered audio / subtitle languages ----
    fun saveTrackPref(accountId: Long, kind: Kind, itemId: String, audioLang: String?, textLang: String?) {
        db.writableDatabase.insertWithOnConflict("track_pref", null, ContentValues().apply {
            put("account_id", accountId); put("kind", kind.ordinal); put("item_id", itemId)
            put("audio_lang", audioLang); put("text_lang", textLang)
        }, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun loadTrackPref(accountId: Long, kind: Kind, itemId: String): TrackPref? = db.readableDatabase.rawQuery(
        "SELECT audio_lang,text_lang FROM track_pref WHERE account_id=? AND kind=? AND item_id=?",
        arrayOf(accountId.toString(), kind.ordinal.toString(), itemId)
    ).use { if (it.moveToFirst()) TrackPref(it.getString(0), it.getString(1)) else null }

    private companion object { const val MARKER = "" } // a row with this id means "the filter was set"
}
