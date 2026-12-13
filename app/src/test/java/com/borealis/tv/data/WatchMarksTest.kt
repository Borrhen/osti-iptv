package com.borealis.tv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchMarksTest {
    private fun entry(id: String, pos: Long, series: Int = 0, season: Int = 0, number: Int = 0) =
        ResumeEntry(id, Resume(pos, 100_000), series, season, number)

    @Test fun `watched only past 95 percent`() {
        assertEquals(false, Resume(95_000, 100_000).watched)
        assertEquals(true, Resume(95_001, 100_000).watched)
        assertEquals(false, Resume(50_000, 0).watched)
    }

    @Test fun `a watched title restarts from the beginning`() {
        assertEquals(40_000L, Resume(40_000, 100_000).startMs)
        assertEquals(0L, Resume(100_000, 100_000).startMs)
    }

    @Test fun `series mark is the most recently played episode`() {
        // newest first, as the database returns them
        val marks = WatchMarks.series(listOf(entry("12", 30_000, 7, 1, 2), entry("11", 100_000, 7, 1, 1), entry("old", 20_000)))
        assertEquals("12", marks.getValue(7).itemId)
        assertEquals(setOf(7), marks.keys)
    }

    @Test fun `the series opens on the last episode, or the following one once watched`() {
        val order = listOf("11", "12", "13")
        assertEquals("12", WatchMarks.episodeToOpen(order, listOf(entry("12", 30_000))))
        assertEquals("13", WatchMarks.episodeToOpen(order, listOf(entry("12", 100_000))))
        assertEquals("13", WatchMarks.episodeToOpen(order, listOf(entry("13", 100_000))))
        assertNull(WatchMarks.episodeToOpen(order, listOf(entry("99", 30_000))))
    }
}
