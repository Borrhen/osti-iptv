package com.borealis.tv.data

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.borealis.tv.model.Account
import com.borealis.tv.model.Category
import com.borealis.tv.model.Channel
import com.borealis.tv.model.Kind
import com.borealis.tv.model.Movie
import com.borealis.tv.model.Series
import com.borealis.tv.xtream.XtreamClient
import com.borealis.tv.xtream.XtreamParser
import com.google.gson.stream.JsonReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

sealed interface RefreshResult {
    data class Done(val live: Int, val movies: Int, val series: Int) : RefreshResult
    data class Failed(val message: String) : RefreshResult
}

/** Read helpers shared with [UserRepository]. */
object CatalogQueries {
    fun channelsByIds(db: Db, accountId: Long, ids: List<Int>): List<Channel> {
        if (ids.isEmpty()) return emptyList()
        val marks = ids.joinToString(",") { "?" }
        return db.readableDatabase.rawQuery(
            "SELECT stream_id,name,logo,category_id FROM channel WHERE account_id=? AND stream_id IN ($marks)",
            arrayOf(accountId.toString()) + ids.map { it.toString() }
        ).use(::channels)
    }

    fun channels(c: Cursor): List<Channel> = buildList { while (c.moveToNext()) add(Channel(c.getInt(0), c.getString(1), c.getString(2), c.getString(3))) }
    fun movies(c: Cursor): List<Movie> = buildList {
        while (c.moveToNext()) add(Movie(c.getInt(0), c.getString(1), c.getString(2), c.getString(3), if (c.isNull(4)) null else c.getFloat(4), c.getString(5)))
    }
    fun series(c: Cursor): List<Series> = buildList { while (c.moveToNext()) add(Series(c.getInt(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), if (c.columnCount > 6) c.getString(6) else null, if (c.isNull(5)) null else c.getFloat(5))) }
}

/**
 * The catalogue. A refresh first downloads every answer to a cache file (no database lock held while the network is slow),
 * then swaps the catalogue in ONE transaction: if anything fails the old catalogue is still there. User tables are never touched.
 */
class CatalogRepository(
    private val db: Db,
    private val client: XtreamClient,
    private val user: UserRepository,
    private val cacheDir: () -> File, // a lambda: asking the Context for the folder is disk access, not allowed on the main thread
) {
    private val _version = MutableStateFlow(0)
    /** Bumped after every successful refresh so screens re-query. */
    val catalogVersion: StateFlow<Int> = _version

    /** [onDetail]: share of the whole load that is done (0..1) and bytes received so far. */
    suspend fun refresh(
        a: Account, pass: String, onProgress: (String) -> Unit = {}, onDetail: (Float, Long) -> Unit = { _, _ -> },
    ): RefreshResult = withContext(Dispatchers.IO) {
        val dir = File(cacheDir(), "refresh").apply { mkdirs() }
        val actions = listOf("get_live_categories", "get_live_streams", "get_vod_categories", "get_vod_streams", "get_series_categories", "get_series")
        val files = actions.associateWith { File(dir, "${a.id}_$it.json").also { f -> f.delete() } }
        try {
            val labels = mapOf("get_live_categories" to "Catégories TV", "get_live_streams" to "Chaînes", "get_vod_categories" to "Catégories films",
                "get_vod_streams" to "Films", "get_series_categories" to "Catégories séries", "get_series" to "Séries")
            var received = 0L
            files.entries.forEachIndexed { i, (action, f) ->
                onProgress("Téléchargement : ${labels[action]} (${i + 1}/${files.size})")
                onDetail(0.85f * i / files.size, received)
                client.downloadTo(f, a, pass, action) { n ->
                    ensureActive() // lets "Back" cancel in the middle of a big file
                    received += n
                    onDetail(0.85f * i / files.size, received)
                }
            }
            onProgress("Mise à jour de la base de données…")
            onDetail(0.85f, received)
            val counts = swapCatalog(a.id, files)
            onDetail(1f, received)
            user.setLastRefresh(a.id, System.currentTimeMillis())
            _version.value++
            RefreshResult.Done(counts[0], counts[1], counts[2])
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RefreshResult.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            files.values.forEach { it.delete() }
        }
    }

    private fun swapCatalog(accountId: Long, files: Map<String, File>): IntArray {
        val w = db.writableDatabase
        val counts = IntArray(3)
        w.beginTransaction()
        try {
            val a = arrayOf(accountId.toString())
            listOf("category", "channel", "movie", "series", "release", "tmdb").forEach { w.delete(it, "account_id=?", a) }
            val acc = accountId

            insertCategories(w, acc, Kind.LIVE, files.getValue("get_live_categories"))
            insertCategories(w, acc, Kind.MOVIE, files.getValue("get_vod_categories"))
            insertCategories(w, acc, Kind.SERIES, files.getValue("get_series_categories"))

            w.compileStatement("INSERT OR REPLACE INTO channel(account_id,stream_id,name,logo,category_id) VALUES(?,?,?,?,?)").use { st ->
                reader(files.getValue("get_live_streams")).use { r ->
                    XtreamParser.parseChannels(r) { c ->
                        st.clearBindings(); st.bindLong(1, acc); st.bindLong(2, c.streamId.toLong()); st.bindString(3, c.name)
                        c.logo?.let { st.bindString(4, it) }; st.bindString(5, c.categoryId); st.executeInsert(); counts[0]++
                    }
                }
            }
            w.compileStatement("INSERT OR REPLACE INTO movie(account_id,stream_id,name,poster,category_id,rating,ext) VALUES(?,?,?,?,?,?,?)").use { st ->
                reader(files.getValue("get_vod_streams")).use { r ->
                    XtreamParser.parseMovies(r) { m ->
                        st.clearBindings(); st.bindLong(1, acc); st.bindLong(2, m.streamId.toLong()); st.bindString(3, m.name)
                        m.poster?.let { st.bindString(4, it) }; st.bindString(5, m.categoryId)
                        m.rating?.let { st.bindDouble(6, it.toDouble()) }; st.bindString(7, m.ext); st.executeInsert(); counts[1]++
                        m.year?.let { released(w, acc, 0, m.streamId, it) }
                        m.tmdb?.let { numbered(w, acc, 0, m.streamId, it) }
                    }
                }
            }
            w.compileStatement("INSERT OR REPLACE INTO series(account_id,series_id,name,poster,category_id,plot,genre,rating) VALUES(?,?,?,?,?,?,?,?)").use { st ->
                reader(files.getValue("get_series")).use { r ->
                    XtreamParser.parseSeries(r) { s ->
                        st.clearBindings(); st.bindLong(1, acc); st.bindLong(2, s.seriesId.toLong()); st.bindString(3, s.name)
                        s.poster?.let { st.bindString(4, it) }; st.bindString(5, s.categoryId)
                        s.plot?.let { st.bindString(6, it) }; s.genre?.let { st.bindString(7, it) }
                        s.rating?.let { st.bindDouble(8, it.toDouble()) }; st.executeInsert(); counts[2]++
                        s.year?.let { released(w, acc, 1, s.seriesId, it) }
                        s.tmdb?.let { numbered(w, acc, 1, s.seriesId, it) }
                    }
                }
            }
            // A server that suddenly answers "nothing" (outage, blocked account) must not empty the saved list
            if (counts.all { it == 0 }) throw IOException("le serveur a renvoyé une liste vide")
            w.setTransactionSuccessful()
        } finally {
            w.endTransaction()
        }
        return counts
    }

    private fun released(w: SQLiteDatabase, acc: Long, series: Int, id: Int, year: Int) {
        w.execSQL("INSERT OR REPLACE INTO release(account_id,series,id,year) VALUES(?,?,?,?)", arrayOf<Any>(acc, series, id, year))
    }

    private fun numbered(w: SQLiteDatabase, acc: Long, series: Int, id: Int, tmdb: String) {
        w.execSQL("INSERT OR REPLACE INTO tmdb(account_id,series,id,tmdb) VALUES(?,?,?,?)", arrayOf<Any>(acc, series, id, tmdb))
    }

    private fun reader(f: File) = JsonReader(f.bufferedReader(Charsets.UTF_8))

    private fun insertCategories(w: SQLiteDatabase, acc: Long, kind: Kind, f: File) {
        val cats = reader(f).use { XtreamParser.parseCategories(it) }
        w.compileStatement("INSERT OR REPLACE INTO category(account_id,kind,id,name) VALUES(?,?,?,?)").use { st ->
            cats.forEach { c ->
                st.clearBindings(); st.bindLong(1, acc); st.bindLong(2, kind.ordinal.toLong()); st.bindString(3, c.id); st.bindString(4, c.name); st.executeInsert()
            }
        }
    }

    // ---- reads (blocking: call off the main thread) ----
    fun categories(accountId: Long, kind: Kind): List<Category> = db.readableDatabase.rawQuery(
        "SELECT id,name FROM category WHERE account_id=? AND kind=? ORDER BY rowid", arrayOf(accountId.toString(), kind.ordinal.toString())
    ).use { c -> buildList { while (c.moveToNext()) add(Category(c.getString(0), c.getString(1))) } }

    fun channels(accountId: Long, categoryId: String, limit: Int, offset: Int): List<Channel> = db.readableDatabase.rawQuery(
        "SELECT stream_id,name,logo,category_id FROM channel WHERE account_id=? AND category_id=? ORDER BY rowid LIMIT ? OFFSET ?",
        arrayOf(accountId.toString(), categoryId, limit.toString(), offset.toString())
    ).use(CatalogQueries::channels)

    fun firstChannels(accountId: Long, limit: Int): List<Channel> = db.readableDatabase.rawQuery(
        "SELECT stream_id,name,logo,category_id FROM channel WHERE account_id=? ORDER BY rowid LIMIT ?",
        arrayOf(accountId.toString(), limit.toString())
    ).use(CatalogQueries::channels)

    fun searchChannels(accountId: Long, q: String, limit: Int): List<Channel> = db.readableDatabase.rawQuery(
        "SELECT stream_id,name,logo,category_id FROM channel WHERE account_id=? AND name LIKE ? ESCAPE '\\' ORDER BY CASE WHEN name LIKE ? ESCAPE '\\' THEN 0 ELSE 1 END, name LIMIT ?",
        arrayOf(accountId.toString(), like(q), likeStart(q), limit.toString())
    ).use(CatalogQueries::channels)

    fun movies(accountId: Long, categoryIds: Set<String>, limit: Int, offset: Int): List<Movie> {
        if (categoryIds.isEmpty()) return emptyList()
        val marks = categoryIds.joinToString(",") { "?" }
        return db.readableDatabase.rawQuery(
            "SELECT stream_id,name,poster,category_id,rating,ext FROM movie WHERE account_id=? AND category_id IN ($marks) ORDER BY category_id, rowid LIMIT ? OFFSET ?",
            arrayOf(accountId.toString()) + categoryIds + limit.toString() + offset.toString()
        ).use(CatalogQueries::movies)
    }

    /** All movies of some categories in one order: "recent" (added last), "rated" (best first) or "az". */
    fun moviesSorted(accountId: Long, categoryIds: Set<String>, sort: String, limit: Int, offset: Int): List<Movie> {
        if (categoryIds.isEmpty()) return emptyList()
        val marks = categoryIds.joinToString(",") { "?" }
        val order = when (sort) { "rated" -> "COALESCE(rating,0) DESC, stream_id DESC"; "az" -> "name COLLATE NOCASE"; else -> "stream_id DESC" }
        return db.readableDatabase.rawQuery(
            "SELECT stream_id,name,poster,category_id,rating,ext FROM movie WHERE account_id=? AND category_id IN ($marks) ORDER BY $order LIMIT ? OFFSET ?",
            arrayOf(accountId.toString()) + categoryIds + limit.toString() + offset.toString()
        ).use(CatalogQueries::movies)
    }

    fun seriesSorted(accountId: Long, categoryIds: Set<String>, sort: String, limit: Int, offset: Int): List<Series> {
        if (categoryIds.isEmpty()) return emptyList()
        val marks = categoryIds.joinToString(",") { "?" }
        val order = when (sort) { "rated" -> "COALESCE(rating,0) DESC, series_id DESC"; "az" -> "name COLLATE NOCASE"; else -> "series_id DESC" }
        return db.readableDatabase.rawQuery(
            "SELECT series_id,name,poster,category_id,plot,rating FROM series WHERE account_id=? AND category_id IN ($marks) ORDER BY $order LIMIT ? OFFSET ?",
            arrayOf(accountId.toString()) + categoryIds + limit.toString() + offset.toString()
        ).use(CatalogQueries::series)
    }

    /** The newest series with a poster (a higher id was added later), for the start screen. */
    fun latestSeries(accountId: Long, limit: Int): List<Triple<Int, String, String>> = db.readableDatabase.rawQuery(
        "SELECT series_id,name,poster FROM series WHERE account_id=? AND poster LIKE 'http%' ORDER BY series_id DESC LIMIT ?",
        arrayOf(accountId.toString(), limit.toString())
    ).use { q -> buildList { while (q.moveToNext()) add(Triple(q.getInt(0), q.getString(1), q.getString(2))) } }

    /** Ratings of films (or series) by id, for the ones that have one. */
    fun ratings(accountId: Long, series: Boolean, ids: List<Int>): Map<Int, Float> {
        if (ids.isEmpty()) return emptyMap()
        val (table, key) = if (series) "series" to "series_id" else "movie" to "stream_id"
        val out = HashMap<Int, Float>()
        ids.chunked(400).forEach { part ->
            db.readableDatabase.rawQuery(
                "SELECT $key,rating FROM $table WHERE account_id=? AND $key IN (${part.joinToString(",") { "?" }}) AND rating>0",
                arrayOf(accountId.toString()) + part.map { it.toString() }
            ).use { q -> while (q.moveToNext()) out[q.getInt(0)] = q.getFloat(1) }
        }
        return out
    }

    /** Titles that sit in the same category as [movieId], the best rated first. */
    fun similarMovies(accountId: Long, movieId: Int, limit: Int): List<Movie> {
        val m = movieById(accountId, movieId) ?: return emptyList()
        return db.readableDatabase.rawQuery(
            "SELECT stream_id,name,poster,category_id,rating,ext FROM movie WHERE account_id=? AND category_id=? AND stream_id<>? ORDER BY COALESCE(rating,0) DESC, stream_id DESC LIMIT ?",
            arrayOf(accountId.toString(), m.categoryId, movieId.toString(), limit.toString())
        ).use(CatalogQueries::movies)
    }

    /** Series of the same category, those with the same genre first, then the best rated. */
    fun similarSeries(accountId: Long, seriesId: Int, limit: Int): List<Series> {
        val s = db.readableDatabase.rawQuery("SELECT category_id,genre FROM series WHERE account_id=? AND series_id=?", arrayOf(accountId.toString(), seriesId.toString()))
            .use { if (it.moveToFirst()) it.getString(0) to (it.getString(1) ?: "") else null } ?: return emptyList()
        return db.readableDatabase.rawQuery(
            "SELECT series_id,name,poster,category_id,plot,rating FROM series WHERE account_id=? AND category_id=? AND series_id<>? ORDER BY (genre=?) DESC, COALESCE(rating,0) DESC, series_id DESC LIMIT ?",
            arrayOf(accountId.toString(), s.first, seriesId.toString(), s.second, limit.toString())
        ).use(CatalogQueries::series)
    }

    fun moviesOfCategory(accountId: Long, categoryId: String, limit: Int, offset: Int): List<Movie> = movies(accountId, setOf(categoryId), limit, offset)

    /** Newest titles with a poster in some movie categories (higher stream id = added later), for the start screen. */
    fun latestPosters(accountId: Long, categoryIds: List<String>, limit: Int): List<Triple<Int, String, String>> {
        if (categoryIds.isEmpty()) return emptyList()
        val marks = categoryIds.joinToString(",") { "?" }
        return db.readableDatabase.rawQuery(
            "SELECT stream_id,name,poster FROM movie WHERE account_id=? AND category_id IN ($marks) AND poster IS NOT NULL AND poster LIKE 'http%' ORDER BY stream_id DESC LIMIT ?",
            arrayOf(accountId.toString()) + categoryIds + limit.toString()
        ).use { q -> buildList { while (q.moveToNext()) add(Triple(q.getInt(0), q.getString(1), q.getString(2))) } }
    }

    /** Films with a poster and a rating of at least [min], from the given categories. Triples: id, name, poster. */
    fun ratedPosters(accountId: Long, categoryIds: List<String>, min: Float, limit: Int): List<Triple<Int, String, String>> {
        if (categoryIds.isEmpty()) return emptyList()
        val marks = categoryIds.joinToString(",") { "?" }
        return db.readableDatabase.rawQuery(
            "SELECT stream_id,name,poster FROM movie WHERE account_id=? AND category_id IN ($marks) AND rating>=CAST(? AS REAL) AND poster LIKE 'http%' ORDER BY stream_id DESC LIMIT ?",
            arrayOf(accountId.toString()) + categoryIds + min.toString() + limit.toString()
        ).use { q -> buildList { while (q.moveToNext()) add(Triple(q.getInt(0), q.getString(1), q.getString(2))) } }
    }

    /**
     * Suspense series: the provider's genre says so, or they sit in one of [categoryIds]. Rated below [min] are left out;
     * unrated ones are kept (many providers give no rating).
     */
    fun thrillerSeries(accountId: Long, categoryIds: List<String>, min: Float, limit: Int): List<Triple<Int, String, String>> {
        val words = listOf("thriller", "suspense", "إثارة", "اثارة", "تشويق")
        val inCategory = if (categoryIds.isEmpty()) "" else " OR category_id IN (${categoryIds.joinToString(",") { "?" }})"
        return db.readableDatabase.rawQuery(
            "SELECT series_id,name,poster FROM series WHERE account_id=? AND poster LIKE 'http%' AND (${words.joinToString(" OR ") { "genre LIKE ?" }}$inCategory)" +
                " AND (rating IS NULL OR rating=0 OR rating>=CAST(? AS REAL)) ORDER BY rating DESC, series_id DESC LIMIT ?",
            arrayOf(accountId.toString()) + words.map { "%$it%" } + categoryIds + min.toString() + limit.toString()
        ).use { q -> buildList { while (q.moveToNext()) add(Triple(q.getInt(0), q.getString(1), q.getString(2))) } }
    }

    /**
     * Series whose genre (or category) is one of the wanted ones, rated at least [min], only from [allowed] categories.
     * Newest added first; ratings above 9.5 are left out (a handful of votes, not a good title). Triples: id, name, poster.
     */
    fun genreSeries(
        accountId: Long, genres: List<String>, categoryIds: Set<String>, allowed: Set<String>, min: Float, limit: Int,
        accept: (title: String, categoryId: String) -> Boolean = { _, _ -> true },
    ): List<Triple<Int, String, String>> =
        db.readableDatabase.rawQuery(
            "SELECT series_id,name,poster,category_id,genre FROM series WHERE account_id=? AND poster LIKE 'http%' AND rating>=CAST(? AS REAL) AND rating<=9.5 ORDER BY series_id DESC",
            arrayOf(accountId.toString(), min.toString())
        ).use { q ->
            buildList {
                while (size < limit && q.moveToNext()) {
                    val category = q.getString(3)
                    val genre = q.getString(4).orEmpty()
                    if (category in allowed && (category in categoryIds || genres.any { genre.contains(it, ignoreCase = true) }) && accept(q.getString(1), category)) add(Triple(q.getInt(0), q.getString(1), q.getString(2)))
                }
            }
        }

    /** Films of these categories, newest added first (above 9.5 left out, as for series). Triples: id, name, poster. */
    fun topPosters(
        accountId: Long, categoryIds: List<String>, min: Float, limit: Int,
        accept: (title: String, categoryId: String) -> Boolean = { _, _ -> true },
    ): List<Triple<Int, String, String>> {
        if (categoryIds.isEmpty()) return emptyList()
        val marks = categoryIds.joinToString(",") { "?" }
        return db.readableDatabase.rawQuery(
            "SELECT stream_id,name,poster,category_id FROM movie WHERE account_id=? AND category_id IN ($marks) AND rating>=CAST(? AS REAL) AND rating<=9.5 AND poster LIKE 'http%' ORDER BY stream_id DESC",
            arrayOf(accountId.toString()) + categoryIds + min.toString()
        ).use { q -> buildList { while (size < limit && q.moveToNext()) if (accept(q.getString(1), q.getString(3))) add(Triple(q.getInt(0), q.getString(1), q.getString(2))) } }
    }

    /**
     * The well noted films (or series) with a poster: id, name, poster, category, note, genre (series only), the list's
     * year, TMDB number. The database does the sorting out: of a very large playlist only a few hundred lines are read.
     * [year], when given, must be written in the name.
     */
    fun chartRows(accountId: Long, series: Boolean, minNote: Float, year: Int?, row: (Int, String, String, String, Float, String?, Int, String?) -> Unit) {
        val kind = if (series) 1 else 0
        val key = if (series) "series_id" else "stream_id"
        val genre = if (series) "c.genre" else "NULL"
        val dated = if (year == null) "" else " AND c.name LIKE '%$year%'"
        val sql = "SELECT c.$key,c.name,c.poster,c.category_id,c.rating,$genre,r.year,t.tmdb FROM ${if (series) "series" else "movie"} c " +
            "LEFT JOIN release r ON r.account_id=c.account_id AND r.series=$kind AND r.id=c.$key " +
            "LEFT JOIN tmdb t ON t.account_id=c.account_id AND t.series=$kind AND t.id=c.$key " +
            "WHERE c.account_id=? AND c.rating>=$minNote AND c.rating<10 AND c.poster LIKE 'http%'$dated"
        db.readableDatabase.rawQuery(sql, arrayOf(accountId.toString())).use { q ->
            while (q.moveToNext()) row(q.getInt(0), q.getString(1), q.getString(2), q.getString(3), q.getFloat(4), q.getString(5), if (q.isNull(6)) 0 else q.getInt(6), q.getString(7))
        }
    }

    /** A folder for what can be fetched again. */
    fun cacheFolder(): File = cacheDir()

    /** True once, for a playlist read before the years were kept: it is worth reading again. */
    fun needsYears(accountId: Long): Boolean {
        val mark = File(cacheDir(), "numbers-$accountId") // read again once for the film numbers
        if (mark.exists()) return false
        val has = db.readableDatabase.rawQuery("SELECT 1 FROM tmdb WHERE account_id=? LIMIT 1", arrayOf(accountId.toString())).use { it.moveToFirst() }
        runCatching { mark.createNewFile() }
        return !has
    }

    /** When this playlist was last read: what was worked out from an earlier reading is out of date. */
    fun refreshedAt(accountId: Long): Long = user.lastRefresh(accountId)

    fun searchMovies(accountId: Long, q: String, limit: Int): List<Movie> = db.readableDatabase.rawQuery(
        "SELECT stream_id,name,poster,category_id,rating,ext FROM movie WHERE account_id=? AND name LIKE ? ESCAPE '\\' ORDER BY CASE WHEN name LIKE ? ESCAPE '\\' THEN 0 ELSE 1 END, name LIMIT ?",
        arrayOf(accountId.toString(), like(q), likeStart(q), limit.toString())
    ).use(CatalogQueries::movies)

    fun seriesOfCategory(accountId: Long, categoryId: String, limit: Int, offset: Int): List<Series> = db.readableDatabase.rawQuery(
        "SELECT series_id,name,poster,category_id,plot,rating FROM series WHERE account_id=? AND category_id=? ORDER BY rowid LIMIT ? OFFSET ?",
        arrayOf(accountId.toString(), categoryId, limit.toString(), offset.toString())
    ).use(CatalogQueries::series)

    fun searchSeries(accountId: Long, q: String, limit: Int): List<Series> = db.readableDatabase.rawQuery(
        "SELECT series_id,name,poster,category_id,plot,rating FROM series WHERE account_id=? AND name LIKE ? ESCAPE '\\' ORDER BY CASE WHEN name LIKE ? ESCAPE '\\' THEN 0 ELSE 1 END, name LIMIT ?",
        arrayOf(accountId.toString(), like(q), likeStart(q), limit.toString())
    ).use(CatalogQueries::series)

    fun movieById(accountId: Long, id: Int): Movie? = db.readableDatabase.rawQuery(
        "SELECT stream_id,name,poster,category_id,rating,ext FROM movie WHERE account_id=? AND stream_id=?", arrayOf(accountId.toString(), id.toString())
    ).use(CatalogQueries::movies).firstOrNull()

    fun seriesById(accountId: Long, id: Int): Series? = db.readableDatabase.rawQuery(
        "SELECT series_id,name,poster,category_id,plot,rating,genre FROM series WHERE account_id=? AND series_id=?", arrayOf(accountId.toString(), id.toString())
    ).use(CatalogQueries::series).firstOrNull()

    fun channelById(accountId: Long, id: Int): Channel? = CatalogQueries.channelsByIds(db, accountId, listOf(id)).firstOrNull()

    /** Favourites that still exist in the catalogue; a favourite whose item left the server is kept in the table but hidden here. */
    fun favoriteChannels(accountId: Long): List<Channel> = CatalogQueries.channelsByIds(db, accountId, user.favoriteIds(accountId, Kind.LIVE).toList())

    fun favoriteMovies(accountId: Long): List<Movie> = user.favoriteIds(accountId, Kind.MOVIE).mapNotNull { movieById(accountId, it) }

    fun favoriteSeries(accountId: Long): List<Series> = user.favoriteIds(accountId, Kind.SERIES).mapNotNull { seriesById(accountId, it) }

    private fun likeStart(q: String) = like(q).removePrefix("%")

    private fun like(q: String) = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
}
