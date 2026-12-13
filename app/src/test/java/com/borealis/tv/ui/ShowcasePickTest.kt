package com.borealis.tv.ui

import com.borealis.tv.model.Category
import com.borealis.tv.ui.home.pickBands
import org.junit.Assert.assertEquals
import org.junit.Test

class ShowcasePickTest {
    @Test fun arabicNetflixAndNewWithHdFirstAndNeverAdult() {
        val bands = pickBands(listOf(
            Category("1", "AR | Films arabes"), Category("2", "AR | Arabic 4K"), Category("3", "NETFLIX HD"),
            Category("4", "XXX NEW 2026"), Category("5", "EN New Releases 2026"), Category("6", "Documentaires"),
        ))
        assertEquals(listOf("Films arabes", "Netflix", "Nouveautés"), bands.map { it.title })
        assertEquals(listOf("2", "1"), bands[0].categoryIds)
        assertEquals(listOf("3"), bands[1].categoryIds)
        assertEquals(listOf("5"), bands[2].categoryIds)
    }

    @Test fun nothingMatchingMakesOneBandWithoutAdultCategories() {
        val bands = pickBands(listOf(Category("1", "+18"), Category("2", "Films 1")))
        assertEquals(listOf("À découvrir"), bands.map { it.title })
        assertEquals(listOf("2"), bands[0].categoryIds)
    }

    @Test fun cardsTakeTurnsBetweenBandsWithoutRepeatingAPoster() {
        val arabic = (1..10).map { Triple(it, "a$it", "u/a$it") }
        val netflix = listOf(Triple(21, "n1", "u/n1"), Triple(22, "dup", "u/a1"))
        val cards = com.borealis.tv.ui.home.pickCards(listOf("A" to arabic, "N" to netflix), 3, kotlin.random.Random(1))
        assertEquals(listOf("A", "N", "A"), cards.map { it.band }.take(3))
        assertEquals(cards.size, cards.map { it.image }.toSet().size)
        val other = com.borealis.tv.ui.home.pickCards(listOf("A" to arabic), 3, kotlin.random.Random(2))
        org.junit.Assert.assertNotEquals(cards.filter { it.band == "A" }.map { it.title }, other.map { it.title })
    }

    @Test fun suspenseAndArabicCategoriesNeverIncludeAdultOnes() {
        val cats = listOf(Category("1", "EN | THRILLER"), Category("2", "AR | إثارة"), Category("3", "XXX Thriller"), Category("4", "Comédie"))
        assertEquals(listOf("1", "2"), com.borealis.tv.ui.home.suspenseCategories(cats))
        assertEquals(listOf("2"), com.borealis.tv.ui.home.arabicCategories(cats))
    }
}
