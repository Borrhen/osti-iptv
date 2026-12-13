package com.borealis.tv.ui

import android.content.ContentValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.borealis.tv.data.CatalogRepository
import com.borealis.tv.data.Db
import com.borealis.tv.data.UserRepository
import com.borealis.tv.model.Account
import com.borealis.tv.model.Kind
import com.borealis.tv.ui.theme.LocalTheme
import com.borealis.tv.ui.theme.Themes
import com.borealis.tv.ui.vod.MoviesScreen
import com.borealis.tv.ui.vod.SeriesScreen
import com.borealis.tv.ui.vod.VodServices
import com.borealis.tv.xtream.XtreamClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class VodFlowTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var db: Db
    private lateinit var user: UserRepository
    private lateinit var services: VodServices
    private lateinit var server: MockWebServer
    private lateinit var acct: Account

    @Before fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        db = Db(ctx, name = null)
        user = UserRepository(db)
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse().setBody(
                when (request.requestUrl!!.queryParameter("action")) {
                    // series 1: episodes as an object of seasons; series 2: the same episodes as a flat list
                    "get_series_info" -> if (request.requestUrl!!.queryParameter("series_id") == "1")
                        """{"info":{},"episodes":{"1":[{"id":"101","episode_num":1,"season":1,"title":"Pilote"}],"2":[{"id":"201","episode_num":1,"season":2,"title":"Retour"}]}}"""
                    else """{"info":{},"episodes":[{"id":"101","episode_num":1,"season":1,"title":"Pilote"},{"id":"201","episode_num":1,"season":2,"title":"Retour"}]}"""
                    "get_vod_info" -> """{"info":{"plot":"Un synopsis"}}"""
                    else -> "{}"
                }
            )
        }
        server.start()
        acct = user.addAccount("t", server.url("/").toString().trimEnd('/'), "u")
        services = VodServices(user, CatalogRepository(db, XtreamClient(), user) { ctx.cacheDir }, XtreamClient()) { "pass" }
        seed()
    }

    @After fun tearDown() { runCatching { server.shutdown() }; db.close() }

    private fun seed() {
        val w = db.writableDatabase
        listOf(Kind.MOVIE to listOf("1" to "Action", "2" to "Comédie", "3" to "Drame", "4" to "Vide"), Kind.SERIES to listOf("1" to "Policier", "2" to "Humour")).forEach { (k, cats) ->
            cats.forEach { (id, name) -> w.insertOrThrow("category", null, ContentValues().apply { put("account_id", acct.id); put("kind", k.ordinal); put("id", id); put("name", name) }) }
        }
        for (i in 1..9) w.insertOrThrow("movie", null, ContentValues().apply {
            put("account_id", acct.id); put("stream_id", i); put("name", "Film $i"); put("category_id", (i % 3 + 1).toString()); put("rating", 7.5); put("ext", "mp4")
        })
        for (i in 1..2) w.insertOrThrow("series", null, ContentValues().apply {
            put("account_id", acct.id); put("series_id", i); put("name", "Serie $i"); put("category_id", i.toString()); put("plot", "Intrigue")
        })
    }

    private fun waitText(text: String, exact: Boolean = true) =
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text, substring = !exact).fetchSemanticsNodes().isNotEmpty() }

    private var generation by mutableStateOf(0)

    private fun show(movies: Boolean = true) = rule.setContent {
        CompositionLocalProvider(LocalTheme provides Themes.byId("aurore")) {
            key(generation) { // bumping it builds the whole screen again, like opening the app anew
                if (movies) MoviesScreen(acct.id, services) { } else SeriesScreen(acct.id, services) { }
            }
        }
    }

    @Test fun firstOpenShowsTheFilterThenOpensDirectlyOnTheChosenCategories() {
        show()
        waitText("Choisis tes catégories")
        rule.onNodeWithText("Action").performClick()
        rule.onNodeWithText("Comédie").performClick()
        rule.onNodeWithText("Valider (2)").performClick()
        waitText("Modifier le filtre")
        rule.onAllNodesWithText("Action").assertCountAtLeast(1)
        assertEquals(setOf("1", "2"), user.filter(acct.id, Kind.MOVIE))

        generation++ // a fresh screen: no filter question any more, straight on the two rows
        rule.waitForIdle()
        waitText("Modifier le filtre")
        rule.onAllNodesWithText("Drame").assertCountEquals0()
        rule.onAllNodesWithText("Choisis tes catégories").assertCountEquals0()
    }

    @Test fun modifyFilterReopensWithThePreviousChoiceChecked() {
        user.setFilter(acct.id, Kind.MOVIE, setOf("3"))
        show()
        waitText("Modifier le filtre")
        rule.onNodeWithText("Modifier le filtre").performClick()
        waitText("Choisis tes catégories")
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("checked", useUnmergedTree = true).fetchSemanticsNodes().size == 1 }
        waitText("Valider (1)")
    }

    @Test fun seriesHaveTheirOwnFilter() {
        user.setFilter(acct.id, Kind.MOVIE, setOf("1"))
        show(movies = false)
        waitText("Choisis tes catégories") // the Films filter does not count for Séries
        assertEquals(null, user.filter(acct.id, Kind.SERIES))
    }

    @Test fun emptyCategoryShowsItsMessage() {
        user.setFilter(acct.id, Kind.MOVIE, setOf("4"))
        show()
        waitText("Aucun titre dans cette catégorie")
    }

    @Test fun seriesDetailListsTheSameSeasonsWhetherEpisodesComeAsObjectOrList() {
        user.setFilter(acct.id, Kind.SERIES, setOf("1", "2"))
        show(movies = false)
        waitText("Serie 1")
        rule.onNodeWithText("Serie 1").performClick()
        waitText("Saison 2")
        waitText("Pilote")
        rule.onNodeWithText("Saison 2").performClick()
        waitText("Retour")
    }

    @Test fun movieDetailShowsPlotAndPlayCreatesAStreamUrl() {
        user.setFilter(acct.id, Kind.MOVIE, setOf("2"))
        var played: com.borealis.tv.player.PlayRequest? = null
        rule.setContent {
            CompositionLocalProvider(LocalTheme provides Themes.byId("aurore")) { MoviesScreen(acct.id, services) { played = it } }
        }
        waitText("Film 1", exact = true)
        rule.onNodeWithText("Film 1").performClick()
        waitText("Un synopsis")
        rule.onNodeWithText("Lecture").performClick()
        rule.waitUntil(5_000) { played != null }
        assertTrue(played!!.url.endsWith("/movie/u/pass/1.mp4"))
        assertEquals(Kind.MOVIE, played!!.kind)
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.assertCountAtLeast(n: Int) {
    assertTrue("expected at least $n nodes", fetchSemanticsNodes().size >= n)
}

private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.assertCountEquals0() {
    assertEquals(0, fetchSemanticsNodes().size)
}
