package com.borealis.tv.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoRefreshTest {
    @Test fun thePlaylistIsReadAgainOnlyWhenDue() {
        val day = 86_400_000L
        assertFalse(refreshDue("manual", 0, 100 * day))
        assertTrue(refreshDue("open", 100 * day, 100 * day))
        assertFalse(refreshDue("daily", 100 * day, 100 * day + 3_600_000))
        assertTrue(refreshDue("weekly", 100 * day, 107 * day))
        assertFalse(refreshDue("weekly", 100 * day, 106 * day))
    }
}
