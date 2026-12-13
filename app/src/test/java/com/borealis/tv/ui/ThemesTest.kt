package com.borealis.tv.ui

import androidx.compose.ui.graphics.Color
import com.borealis.tv.ui.theme.Themes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class ThemesTest {
    @Test fun theDefaultComesFirstAndEveryDesignHasItsOwnLook() {
        assertEquals("nuit", Themes.all.first().id)
        assertEquals(Themes.all.size, Themes.all.map { it.id }.toSet().size)
        // no two designs share both their button colour and their light on the ground
        assertEquals(Themes.all.size, Themes.all.map { it.fill to it.pool2 }.toSet().size)
        assertTrue(Themes.all.map { it.style }.toSet().size >= 4)
    }

    @Test fun unknownIdFallsBackToTheDefault() {
        assertEquals("nuit", Themes.byId("nope").id)
        assertEquals("nuit", Themes.byId("aurore").id) // an id saved by an earlier build
    }

    private fun lum(c: Color): Double {
        fun f(v: Float) = v.toDouble().let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * f(c.red) + 0.7152 * f(c.green) + 0.0722 * f(c.blue)
    }

    private fun contrast(a: Color, b: Color): Double {
        val (hi, lo) = listOf(lum(a), lum(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test fun textIsReadableOnEveryBackgroundAndSurface() {
        Themes.all.forEach {
            assertTrue("${it.id} text/bg", contrast(it.text, it.bgDark) >= 4.5)
            assertTrue("${it.id} text/surface", contrast(it.text, it.surface) >= 4.5)
            assertTrue("${it.id} dim/surface", contrast(it.textDim, it.surface) >= 4.5)
            assertTrue("${it.id} accent/bg", contrast(it.accent, it.bgDark) >= 4.5)
            assertTrue("${it.id} onFill/fill", contrast(it.onFill, it.fill) >= 3.0) // button text is large and bold
        }
    }
}
