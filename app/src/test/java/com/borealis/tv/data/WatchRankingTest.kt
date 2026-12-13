package com.borealis.tv.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchRankingTest {
    @Test fun ranksDescendingBySeconds() {
        assertEquals(listOf(3, 1, 2), WatchRanking.rank(mapOf(1 to 100L, 2 to 50L, 3 to 900L), limit = 10))
    }

    @Test fun ignoresBelowMinSecondsAndKeepsExactlyMin() {
        assertEquals(listOf(2), WatchRanking.rank(mapOf(1 to 29L, 2 to 30L), limit = 10))
    }

    @Test fun tiesBreakByLowerId() {
        assertEquals(listOf(4, 7, 9), WatchRanking.rank(mapOf(9 to 60L, 4 to 60L, 7 to 60L), limit = 10))
    }

    @Test fun limitIsRespected() {
        assertEquals(listOf(1, 2), WatchRanking.rank(mapOf(1 to 300L, 2 to 200L, 3 to 100L), limit = 2))
    }

    @Test fun emptyMapGivesEmptyList() {
        assertEquals(emptyList<Int>(), WatchRanking.rank(emptyMap(), limit = 5))
    }
}
