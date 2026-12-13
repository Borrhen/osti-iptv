package com.borealis.tv.data

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.borealis.tv.model.Account
import com.borealis.tv.model.Kind
import com.borealis.tv.xtream.XtreamClient
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CatalogRepositoryTest {
    private lateinit var ctx: Context
    private lateinit var db: Db
    private lateinit var user: UserRepository
    private lateinit var repo: CatalogRepository
    private lateinit var server: MockWebServer
    private lateinit var acct: Account

    @Volatile private var live = 3
    @Volatile private var movies = 5
    @Volatile private var series = 2
    @Volatile private var dropMovies = false

    @Before fun setUp() {
        ctx = InstrumentationRegistry.getInstrumentation().targetContext
        db = Db(ctx, name = null)
        user = UserRepository(db)
        repo = CatalogRepository(db, XtreamClient(), user) { ctx.cacheDir }
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = when (request.requestUrl!!.queryParameter("action")) {
                    "get_live_categories" -> cats(2)
                    "get_vod_categories" -> cats(4)
                    "get_series_categories" -> cats(2)
                    "get_live_streams" -> "[" + (1..live).joinToString(",") { """{"stream_id":$it,"name":"Ch $it","stream_icon":null,"category_id":"${it % 2 + 1}"}""" } + "]"
                    "get_vod_streams" -> "[" + (1..movies).joinToString(",") { """{"stream_id":$it,"name":"Film $it","category_id":${it % 4 + 1},"rating":"6.5","container_extension":"mp4"}""" } + "]"
                    "get_series" -> "[" + (1..series).joinToString(",") { """{"series_id":$it,"name":"Serie $it","category_id":"${it % 2 + 1}"}""" } + "]"
                    else -> "{}"
                }
                val r = MockResponse().setBody(body)
                if (dropMovies && request.requestUrl!!.queryParameter("action") == "get_vod_streams")
                    r.setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
                return r
            }
            private fun cats(n: Int) = "[" + (1..n).joinToString(",") { """{"category_id":"$it","category_name":"Cat $it"}""" } + "]"
        }
        server.start()
        acct = user.addAccount("t", server.url("/").toString().trimEnd('/'), "u")
    }

    @After fun tearDown() { runCatching { server.shutdown() }; db.close() }

    private fun refresh() = runBlocking { repo.refresh(acct, "p") }

    @Test fun refreshKeepsFavoritesFiltersStatsAndResume() {
        assertTrue(refresh() is RefreshResult.Done)
        user.toggleFavorite(acct.id, Kind.LIVE, 2)
        user.setFilter(acct.id, Kind.MOVIE, setOf("1", "3"))
        user.addWatchSeconds(acct.id, 1, 120)
        user.saveResume(acct.id, Kind.MOVIE, "4", 5_000, 90_000)
        user.saveTrackPref(acct.id, Kind.MOVIE, "4", "fr", "fr")

        live = 6; movies = 9; series = 4 // the server catalogue changed
        val r = refresh() as RefreshResult.Done
        assertEquals(RefreshResult.Done(6, 9, 4), r)

        assertEquals(setOf(2), user.favoriteIds(acct.id, Kind.LIVE))
        assertEquals(setOf("1", "3"), user.filter(acct.id, Kind.MOVIE))
        assertEquals(mapOf(1 to 120L), user.watchStats(acct.id))
        assertEquals(Resume(5_000, 90_000), user.loadResume(acct.id, Kind.MOVIE, "4"))
        assertEquals(TrackPref("fr", "fr"), user.loadTrackPref(acct.id, Kind.MOVIE, "4"))
        assertEquals(6, repo.firstChannels(acct.id, 100).size)
    }

    @Test fun interruptedRefreshKeepsOldCatalogue() {
        assertTrue(refresh() is RefreshResult.Done)
        user.toggleFavorite(acct.id, Kind.MOVIE, 1)
        live = 50; movies = 2000; dropMovies = true
        val r = refresh()
        assertTrue("expected failure, got $r", r is RefreshResult.Failed)
        assertEquals(3, repo.firstChannels(acct.id, 100).size)
        assertEquals(5, repo.movies(acct.id, setOf("1", "2", "3", "4"), 100, 0).size)
        assertEquals(setOf(1), user.favoriteIds(acct.id, Kind.MOVIE))
    }

    @Test fun emptyAnswerKeepsOldCatalogue() {
        assertTrue(refresh() is RefreshResult.Done)
        live = 0; movies = 0; series = 0
        val r = refresh()
        assertTrue("expected failure, got $r", r is RefreshResult.Failed)
        assertEquals(3, repo.firstChannels(acct.id, 100).size)
    }

    @Test fun upgradeFromTheFirstDatabaseKeepsPositions() {
        val name = "upgrade_test.db"
        ctx.deleteDatabase(name)
        ctx.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
            old.execSQL("CREATE TABLE resume(account_id INTEGER NOT NULL, kind INTEGER NOT NULL, item_id TEXT NOT NULL, position_ms INTEGER NOT NULL, duration_ms INTEGER NOT NULL, updated_at INTEGER NOT NULL, PRIMARY KEY(account_id, kind, item_id))")
            old.execSQL("INSERT INTO resume VALUES(1,1,'4',5000,90000,1)")
            old.version = 1
        }
        val upgraded = Db(ctx, name)
        assertEquals(Resume(5_000, 90_000), UserRepository(upgraded).loadResume(1, Kind.MOVIE, "4"))
        UserRepository(upgraded).saveResume(1, Kind.SERIES, "9", 6_000, 90_000, seriesId = 7, season = 1, number = 2)
        assertEquals(7, UserRepository(upgraded).resumeEntries(1, Kind.SERIES, 10).single().seriesId)
        upgraded.close(); ctx.deleteDatabase(name)
    }

    @Test fun favoriteOfRemovedItemIsKeptButHidden() {
        assertTrue(refresh() is RefreshResult.Done)
        user.toggleFavorite(acct.id, Kind.LIVE, 3)
        assertEquals(listOf(3), repo.favoriteChannels(acct.id).map { it.streamId })
        live = 2 // channel 3 left the server
        refresh()
        assertEquals(emptyList<Int>(), repo.favoriteChannels(acct.id).map { it.streamId })
        assertEquals(setOf(3), user.favoriteIds(acct.id, Kind.LIVE))
        live = 3 // and comes back
        refresh()
        assertEquals(listOf(3), repo.favoriteChannels(acct.id).map { it.streamId })
    }

    @Test fun topChannelsFollowWatchTimeAndIgnoreRemovedOnes() {
        refresh()
        user.addWatchSeconds(acct.id, 1, 100); user.addWatchSeconds(acct.id, 2, 500); user.addWatchSeconds(acct.id, 3, 10)
        user.addWatchSeconds(acct.id, 99, 9_000) // not in catalogue
        user.addWatchSeconds(acct.id, 1, 450)
        assertEquals(listOf(1, 2), user.topChannels(acct.id, 5).map { it.streamId })
    }

    @Test fun filterNullUntilSetEvenWhenSetToEmpty() {
        assertEquals(null, user.filter(acct.id, Kind.SERIES))
        user.setFilter(acct.id, Kind.SERIES, emptySet())
        assertEquals(emptySet<String>(), user.filter(acct.id, Kind.SERIES))
        user.resetFilters(acct.id)
        assertEquals(null, user.filter(acct.id, Kind.SERIES))
    }

    @Test fun searchIsCaseInsensitiveAndEscapesWildcards() {
        refresh()
        assertEquals(1, repo.searchChannels(acct.id, "ch 2", 10).size)
        assertEquals(0, repo.searchChannels(acct.id, "%", 10).size)
    }

    @Test fun categoryQueryPagesWithoutLoadingAll() {
        movies = 50_000
        val t0 = SystemClock.elapsedRealtime()
        assertTrue(refresh() is RefreshResult.Done)
        val refreshMs = SystemClock.elapsedRealtime() - t0
        val t1 = SystemClock.elapsedRealtime()
        val page = repo.movies(acct.id, setOf("1"), 60, 0)
        val pageMs = SystemClock.elapsedRealtime() - t1
        Log.i("BorealisPerf", "refresh 50k movies: $refreshMs ms, first page: $pageMs ms")
        assertEquals(60, page.size)
        assertTrue("first page took $pageMs ms", pageMs < 300)
    }
}
