package com.borealis.tv.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * One SQLite file, two families of tables:
 * - catalogue (category, channel, movie, series): replaced as a whole by a refresh;
 * - user data (account, favorite, watch_stat, resume, category_filter, track_pref): never touched by a refresh.
 * Pass name = null for an in-memory database (tests).
 */
class Db(context: Context, name: String? = "borealis.db") : SQLiteOpenHelper(context.applicationContext, name, null, 3) {

    override fun onConfigure(db: SQLiteDatabase) {
        if (databaseName != null) db.enableWriteAheadLogging() // readers keep seeing the old catalogue during a refresh
    }

    override fun onOpen(db: SQLiteDatabase) {
        // titles the viewer removed from "Continue watching" (their position is kept)
        if (!db.isReadOnly) createSide(db)
    }

    private fun createSide(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS release(account_id INTEGER NOT NULL, series INTEGER NOT NULL, id INTEGER NOT NULL, year INTEGER NOT NULL, PRIMARY KEY(account_id, series, id))")
        db.execSQL("CREATE TABLE IF NOT EXISTS tmdb(account_id INTEGER NOT NULL, series INTEGER NOT NULL, id INTEGER NOT NULL, tmdb TEXT NOT NULL, PRIMARY KEY(account_id, series, id))")
        db.execSQL("CREATE TABLE IF NOT EXISTS dismissed(account_id INTEGER NOT NULL, kind INTEGER NOT NULL, item_id INTEGER NOT NULL, PRIMARY KEY(account_id, kind, item_id))")
    }

    override fun onCreate(db: SQLiteDatabase) {
        createSide(db)
        listOf(
            "CREATE TABLE category(account_id INTEGER NOT NULL, kind INTEGER NOT NULL, id TEXT NOT NULL, name TEXT NOT NULL, PRIMARY KEY(account_id, kind, id))",
            "CREATE TABLE channel(account_id INTEGER NOT NULL, stream_id INTEGER NOT NULL, name TEXT NOT NULL, logo TEXT, category_id TEXT NOT NULL, PRIMARY KEY(account_id, stream_id))",
            "CREATE INDEX channel_cat ON channel(account_id, category_id)",
            "CREATE TABLE movie(account_id INTEGER NOT NULL, stream_id INTEGER NOT NULL, name TEXT NOT NULL, poster TEXT, category_id TEXT NOT NULL, rating REAL, ext TEXT NOT NULL, PRIMARY KEY(account_id, stream_id))",
            "CREATE INDEX movie_cat ON movie(account_id, category_id)",
            "CREATE TABLE series(account_id INTEGER NOT NULL, series_id INTEGER NOT NULL, name TEXT NOT NULL, poster TEXT, category_id TEXT NOT NULL, plot TEXT, genre TEXT, rating REAL, PRIMARY KEY(account_id, series_id))",
            "CREATE INDEX series_cat ON series(account_id, category_id)",
            "CREATE TABLE account(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, server TEXT NOT NULL, user TEXT NOT NULL, last_refresh INTEGER NOT NULL DEFAULT 0)",
            "CREATE TABLE favorite(account_id INTEGER NOT NULL, kind INTEGER NOT NULL, item_id INTEGER NOT NULL, PRIMARY KEY(account_id, kind, item_id))",
            "CREATE TABLE watch_stat(account_id INTEGER NOT NULL, stream_id INTEGER NOT NULL, seconds INTEGER NOT NULL, PRIMARY KEY(account_id, stream_id))",
            "CREATE TABLE resume(account_id INTEGER NOT NULL, kind INTEGER NOT NULL, item_id TEXT NOT NULL, position_ms INTEGER NOT NULL, duration_ms INTEGER NOT NULL, updated_at INTEGER NOT NULL, series_id INTEGER NOT NULL DEFAULT 0, season INTEGER NOT NULL DEFAULT 0, number INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(account_id, kind, item_id))",
            "CREATE TABLE category_filter(account_id INTEGER NOT NULL, kind INTEGER NOT NULL, category_id TEXT NOT NULL, PRIMARY KEY(account_id, kind, category_id))",
            "CREATE TABLE track_pref(account_id INTEGER NOT NULL, kind INTEGER NOT NULL, item_id TEXT NOT NULL, audio_lang TEXT, text_lang TEXT, PRIMARY KEY(account_id, kind, item_id))",
        ).forEach(db::execSQL)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) listOf("series_id", "season", "number").forEach {
            db.execSQL("ALTER TABLE resume ADD COLUMN $it INTEGER NOT NULL DEFAULT 0")
        }
        // 3: what the provider says of a series, filled at the next playlist refresh
        if (oldVersion < 3) {
            db.execSQL("CREATE TABLE IF NOT EXISTS series(account_id INTEGER NOT NULL, series_id INTEGER NOT NULL, name TEXT NOT NULL, poster TEXT, category_id TEXT NOT NULL, plot TEXT, PRIMARY KEY(account_id, series_id))")
            db.execSQL("ALTER TABLE series ADD COLUMN genre TEXT"); db.execSQL("ALTER TABLE series ADD COLUMN rating REAL")
        }
    }
}
