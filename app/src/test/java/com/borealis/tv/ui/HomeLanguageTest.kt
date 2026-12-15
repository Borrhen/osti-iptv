package com.borealis.tv.ui

import com.borealis.tv.ui.home.fits
import com.borealis.tv.ui.home.releaseYear
import com.borealis.tv.ui.home.topList
import com.borealis.tv.ui.home.wanted
import com.borealis.tv.ui.home.arabicSeriesShelf
import com.borealis.tv.ui.home.blend
import com.borealis.tv.ui.home.shownNote
import com.borealis.tv.ui.home.genreName
import com.borealis.tv.ui.home.displayTitle
import com.borealis.tv.ui.home.versionOf
import com.borealis.tv.data.NetflixTop
import com.borealis.tv.data.Watched
import com.borealis.tv.ui.home.ChartEntry
import com.borealis.tv.ui.home.genreTier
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

    @Test fun aListThatWritesItsTagsAfterTheName() {
        assertEquals("Kojak", displayTitle("Kojak (FR)"))
        assertEquals("Merlin", displayTitle("Merlin(FR)"))
        assertEquals("Dexter : Les Origines", displayTitle("Dexter : Les Origines (MULTI) FHD"))
        assertEquals("The Long Shadow", displayTitle("The Long Shadow (FR) FHD"))
        assertEquals("FR", versionOf("Merlin (FR)", "Series"))
        assertNull(versionOf("Merlin (FR)", "TURKISH", strict = false).takeIf { it != "FR" })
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

    @Test fun arabicSeriesShelvesAndTheirPlaceInTheChart() {
        assertEquals(true, arabicSeriesShelf("رمضانك مصري 2027"))
        assertEquals(true, arabicSeriesShelf("AR - SERIES EGYPT"))
        assertEquals(false, arabicSeriesShelf("رمضانك سوري لبناني 2027"))
        assertEquals(false, arabicSeriesShelf("يعرض الآن عربي"))
        assertEquals(false, arabicSeriesShelf("برامج مصرية"))
        val main = (1..30).map { e(it, "M$it", "Thriller") }; val arab = (101..104).map { e(it, "A$it", "Drama") }
        val out = blend(main, arab).map { it.id }
        assertEquals(20, out.size)
        assertEquals(listOf(1, 2, 101, 3, 4, 102), out.take(6))
    }

    @Test fun onlyBelievableNotesAreShownAndGenresReadTheSame() {
        assertNull(shownNote(1.0f)); assertNull(shownNote(10f)); assertNull(shownNote(null))
        assertEquals(7.4f, shownNote(7.4f))
        assertEquals("Thriller", genreName("Drama, Thriller"))
        assertEquals("Drame", genreName("دراما"))
    }

    @Test fun theYearAndLanguageWrittenAfterTheName() {
        assertEquals(2004, releaseYear("Fenêtre secrète (MULTI) FHD 2004"))
        assertEquals(1997, releaseYear("La Légende de Cendrillon (FR) 1997"))
        assertEquals(0, releaseYear("Blade Runner 2049 (FR) FHD"))
        assertEquals("Fenêtre secrète", displayTitle("Fenêtre secrète (MULTI) FHD 2004"))
        assertEquals("Blade Runner 2049", displayTitle("Blade Runner 2049 (FR) FHD"))
        assertEquals("FR", versionOf("Val (MULTI) FHD 2021", "COMEDIE "))
    }

    @Test fun comediesAndCartoonsStayOut() {
        assertEquals(true, fits("Crime / Drame"))
        assertEquals(true, fits("Comédie, Thriller"))
        assertEquals(true, fits("Psychologique"))
        assertEquals(false, fits("Comédie / Drame"))
        assertEquals(false, fits("Animation / Crime"))
        assertEquals(false, fits("ANIMATION - ENFANT Drame"))
    }

    @Test fun netflixFileIsReadByItsColumnNames() {
        val chart = NetflixTop.parse(sequenceOf(
            "week\tcategory\tweekly_rank\tshow_title\tseason_title\tweekly_hours_viewed\truntime\tweekly_views",
            "2026-12-06\tFilms (English)\t1\tThe Rip\tN/A\t100\t2\t50",
            "2026-09-13\tTV (English)\t1\tDark & Deep\tDark: Season 1\t80\t4\t20",
        ))
        assertEquals(50.0, chart.films.getValue("the rip").recent, 0.001)
        assertEquals(20.0, chart.series.getValue("dark and deep").total, 0.001)
        assertEquals(2026, chart.films.getValue("the rip").since)
    }

    @Test fun theListByYearThenKindThenNote() {
        fun x(id: Int, genres: String, rating: Float, year: Int) = ChartEntry(id, "T$id", "p$id", genres, rating, "FR", year)
        val list = topList(listOf(x(1, "Drama", 9f, 2026), x(2, "Thriller", 7.6f, 2026), x(3, "Crime", 9f, 2026), x(4, "Mystery", 8f, 2026), x(5, "Thriller", 9f, 2025), x(6, "FR - NETFLIX", 9.4f, 2026)))
        assertEquals(listOf(2, 4, 3, 1, 6, 5), list.map { it.id })
    }

    @Test fun otherKindsStayOutAndUnknownOnesPass() {
        assertEquals(true, wanted("FR - NETFLIX FILMS"))
        assertEquals(true, wanted("Crime / Drame"))
        assertEquals(false, wanted("Action | Aventure"))
        assertEquals(false, wanted("COMEDIE"))
        assertEquals(false, wanted("ANIMATION - ENFANT"))
    }

    @Test fun twoCopiesWithOneFilmNumberTakeOnePlace() {
        val a = ChartEntry(1, "Whalefall (2026)", "p1", "Thriller", 8f, "FR", 2026, "1255833")
        val b = ChartEntry(2, "Englouti (2026)", "p2", "Thriller", 8f, "FR", 2026, "1255833")
        assertEquals(1, topList(listOf(a, b)).size)
    }
}
