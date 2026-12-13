package com.borealis.tv.data

object WatchRanking {
    /** Stream ids by watched seconds, most watched first; ties by lower id; entries under [minSeconds] are ignored. */
    fun rank(stats: Map<Int, Long>, minSeconds: Long = 30, limit: Int): List<Int> =
        stats.entries
            .filter { it.value >= minSeconds }
            .sortedWith(compareByDescending<Map.Entry<Int, Long>> { it.value }.thenBy { it.key })
            .take(limit)
            .map { it.key }
}
