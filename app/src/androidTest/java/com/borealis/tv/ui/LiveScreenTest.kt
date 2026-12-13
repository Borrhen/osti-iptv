package com.borealis.tv.ui

import android.content.ContentValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.platform.app.InstrumentationRegistry
import com.borealis.tv.data.CatalogRepository
import com.borealis.tv.data.Db
import com.borealis.tv.data.UserRepository
import com.borealis.tv.ui.live.AllChannels
import com.borealis.tv.ui.theme.LocalTheme
import com.borealis.tv.ui.theme.Themes
import com.borealis.tv.xtream.XtreamClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class LiveScreenTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var db: Db
    private lateinit var user: UserRepository
    private lateinit var catalog: CatalogRepository
    private var acc = 0L

    @Before fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        db = Db(ctx, name = null)
        user = UserRepository(db)
        catalog = CatalogRepository(db, XtreamClient(), user) { ctx.cacheDir }
        acc = user.addAccount("t", "http://x", "u").id
    }

    @After fun tearDown() = db.close()

    private fun seedChannels(n: Int, category: String = "1", logo: Boolean = false) {
        val w = db.writableDatabase
        w.beginTransaction()
        try {
            for (i in 1..n) w.insertOrThrow("channel", null, ContentValues().apply {
                put("account_id", acc); put("stream_id", i); put("name", "Ch $i"); if (logo) put("logo", "http://127.0.0.1:9/x.png"); put("category_id", category)
            })
            w.insertOrThrow("category", null, ContentValues().apply { put("account_id", acc); put("kind", 0); put("id", category); put("name", "Cat $category") })
            w.setTransactionSuccessful()
        } finally { w.endTransaction() }
    }

    private fun show() = rule.setContent {
        CompositionLocalProvider(LocalTheme provides Themes.byId("aurore")) {
            AllChannels(acc, user, catalog, onPlay = { _, _ -> })
        }
    }

    private fun open(category: String) {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(category).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText(category).performClick()
    }

    @Test fun theSectionOpensOnTheFavourites() {
        seedChannels(3)
        show()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Aucun favori : maintiens OK sur une chaîne pour en ajouter").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun mostWatchedCategoryListsByWatchTime() {
        seedChannels(30)
        user.addWatchSeconds(acc, 7, 900); user.addWatchSeconds(acc, 3, 100)
        show()
        open("Les plus regardées")
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("channel_tile").fetchSemanticsNodes().size == 2 }
        val tiles = rule.onAllNodesWithTag("channel_tile").fetchSemanticsNodes()
            .map { it.config.getOrNull(SemanticsProperties.Text)?.last()?.text ?: "" } // the name is the last text of the line
        assertEquals(listOf("Ch 7", "Ch 3"), tiles)
    }

    @Test fun channelWithoutLogoShowsThePlaceholder() {
        seedChannels(3, logo = false)
        show()
        open("Cat 1")
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("logo_placeholder", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun hugeCategoryOpensAndPagesWithoutFreezing() {
        seedChannels(20_000)
        show()
        open("Cat 1")
        val t0 = System.currentTimeMillis()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Ch 1").fetchSemanticsNodes().isNotEmpty() }
        assertTrue("first page took ${System.currentTimeMillis() - t0} ms", System.currentTimeMillis() - t0 < 2_000)
        rule.onNodeWithTag("channel_grid").performScrollToIndex(55)
        // Near the end of page 1 the next page must load: index 100 only exists once it did (the call throws before that).
        rule.waitUntil(5_000) { runCatching { rule.onNodeWithTag("channel_grid").performScrollToIndex(100) }.isSuccess }
    }

    @Test fun emptyCategoryShowsItsMessage() {
        seedChannels(1)
        db.writableDatabase.insertOrThrow("category", null, ContentValues().apply { put("account_id", acc); put("kind", 0); put("id", "9"); put("name", "Vide") })
        show()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Vide").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Vide").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Aucune chaîne dans cette catégorie").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun firstOkPreviewsAndOnlyTheSecondOpensFullScreen() {
        seedChannels(3)
        val opened = mutableListOf<String>()
        rule.setContent {
            CompositionLocalProvider(LocalTheme provides Themes.byId("aurore")) {
                AllChannels(acc, user, catalog, onPlay = { c, _ -> opened += c.name })
            }
        }
        open("Cat 1")
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Ch 2").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Ch 2").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Ch 2").fetchSemanticsNodes().size == 2 } // the line and the preview title
        assertTrue(opened.isEmpty())
        rule.onAllNodesWithText("Ch 2")[0].performClick()
        rule.waitUntil(5_000) { opened == listOf("Ch 2") }
    }
}
