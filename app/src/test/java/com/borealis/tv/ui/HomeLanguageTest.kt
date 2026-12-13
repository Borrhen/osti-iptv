package com.borealis.tv.ui

import com.borealis.tv.data.NetflixTop
import com.borealis.tv.data.Watched
import com.borealis.tv.ui.home.ChartEntry
import com.borealis.tv.ui.home.chart
import com.borealis.tv.ui.home.displayTitle
import com.borealis.tv.ui.home.genreTier
import com.borealis.tv.ui.home.releaseYear
import com.borealis.tv.ui.home.versionOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class HomeLanguageTest {
    @Test fun onlyFrenchAndEnglishVersions() {
        listOf("FR - Bird (2024)", "4K-FR - Heat", "[FR] Film").forEach { assertEquals(it, "FR", versionOf(it, "Drama")) }
        listOf("|EN| War", "US - Heat").forEach { assertEquals(it, "EN", versionOf(it, "Drama")) }
        listOf("ES: Dark", "AR - Film", "TR - Kuzey", "AR-TR-S - Bahar", "AR-DE - Fools", "AR-EN - Heat", "KU-S - G").forEach { assertNull(it, versionOf(it, "FR - Drame")) }
        assertEquals("FR", versionOf("Bird", "FR - THRILLER"))
        assertNull(versionOf("Bird", "Drama"))
        assertEquals("?", versionOf("Bird", "Drama", strict = false))
    }

    @Test fun theLargeTitleKeepsTheNameOnly() {
        assertEquals("M.I.A.", displayTitle("4K-FR - M.I.A. (2026) (US)"))
        assertEquals("Spider-Man: Homecoming", displayTitle("Spider-Man: Homecoming (2017)"))
        assertEquals(2025, releaseYear("FR - 1917 (2025)"))
        assertEquals(0, releaseYear("FR - 1917"))
    }
}

class ChartTest {
    private fun e(id: Int, name: String, genres: String, rating: Float? = 7f, version: String = "FR") = ChartEntry(id, name, "http://p/$id", genres, rating, version)
    private fun seen(n: Double) = Watched(n, n)

    @Test fun genresInTheOrderAsked() {
        assertEquals(0, genreTier("Drama, Thriller"))
        assertEquals(1, genreTier("Mystery, Drama"))
        assertEquals(2, genreTier("Crimen"))
        assertEquals(3, genreTier("Drame"))
        assertNull(genreTier("Comedy"))
    }

    @Test fun mostWatchedFirstNotBestNoted() {
        val list = chart(
            listOf(e(1, "FR - Quiet (2026)", "Drama", 9.4f), e(2, "FR - Loud (2026)", "Drama", 6.5f), e(3, "FR - Old (2020)", "Drama")),
            mapOf("loud" to seen(50.0), "quiet" to seen(2.0), "old" to seen(900.0)), 2026, older = false, Random(1),
        )
        assertEquals(listOf(2, 1), list.map { it.id })
    }

    @Test fun oneVersionPerTitleFrenchFirst() {
        val list = chart(listOf(e(1, "EN - The Rip (2026)", "Thriller", version = "EN"), e(2, "FR - The Rip (2026)", "Thriller"), e(3, "4K-EN - The Rip (2026)", "Thriller", version = "EN")), emptyMap(), 2026, false, Random(1))
        assertEquals(listOf(2), list.map { it.id })
    }

    @Test fun unmeasuredTitlesFollowByKindAndOlderOnesOnlyOnSurprise() {
        val entries = listOf(e(1, "FR - D (2026)", "Drama"), e(2, "FR - T (2026)", "Thriller"), e(3, "FR - Past (2021)", "Crime"))
        assertEquals(listOf(2, 1), chart(entries, emptyMap(), 2026, false, Random(1)).map { it.id })
        assertEquals(3, chart(entries, mapOf("past" to seen(9.0)), 2026, true, Random(1)).first().id)
    }

    @Test fun netflixFileIsReadByItsColumnNames() {
        val chart = NetflixTop.parse(sequenceOf(
            "week\tcategory\tweekly_rank\tshow_title\tseason_title\tweekly_hours_viewed\truntime\tweekly_views",
            "2026-12-06\tFilms (English)\t1\tThe Rip\tN/A\t100\t2\t50",
            "2026-09-13\tTV (English)\t1\tDark & Deep\tDark: Season 1\t80\t4\t20",
        ))
        assertEquals(50.0, chart.films.getValue("the rip").recent, 0.001)
        assertEquals(20.0, chart.series.getValue("dark and deep").total, 0.001)
    }
}
