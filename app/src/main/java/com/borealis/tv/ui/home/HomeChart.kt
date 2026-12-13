package com.borealis.tv.ui.home

import com.borealis.tv.data.NetflixTop
import com.borealis.tv.data.Watched
import kotlin.random.Random

/** A title of the playlist that may enter the chart. [genres]: what is known of its kind (category name, provider's genre). */
class ChartEntry(val id: Int, val name: String, val poster: String, val genres: String, val rating: Float?, val version: String)

private fun kinds(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

// The order asked for: thrillers, then mystery, then crime, then drama
private val TIERS = listOf(
    kinds("thriller|suspense|espion|\\bspy|إثارة|اثارة|تشويق|جاسوس"),
    kinds("myst|غموض"),
    kinds("crime|crimen|polic|bank|banque|braquage|heist|جريمة|بنك"),
    kinds("drama|drame|دراما"),
)
private val WEIGHT = doubleArrayOf(2.0, 1.6, 1.3, 1.0)

/** 0 for a thriller… 3 for a drama, null for anything else. */
fun genreTier(genres: String): Int? = TIERS.indexOfFirst { it.containsMatchIn(genres) }.takeIf { it >= 0 }

private const val GOOD_ENOUGH = 6f // a title nobody measured enters only with a fair note

/**
 * The chart of one kind, most watched first: what Netflix's public figures say people watch (the last weeks count most),
 * pushed up for thrillers, then mystery, crime and drama. The note only weighs a little: it says nothing of how many gave it.
 * Titles Netflix does not measure complete the list, newest first within the same order of kinds.
 *
 * Without [older] only titles of [year]; with it ("Surprends-moi") any year, drawn at random among the most watched.
 * One version per title, the French one first.
 */
fun chart(
    entries: List<ChartEntry>, watched: Map<String, Watched>, year: Int, older: Boolean, random: Random, size: Int = 20,
): List<ChartEntry> {
    class Found(val entry: ChartEntry, val tier: Int, val score: Double?)
    val best = HashMap<String, Found>()
    for (e in entries) {
        val released = releaseYear(e.name)
        if (!older && released != year) continue
        val tier = genreTier(e.genres) ?: continue
        val name = NetflixTop.key(displayTitle(e.name))
        if (name.isEmpty()) continue
        val seen = watched[name]
        if (seen == null && (e.rating ?: 0f) < GOOD_ENOUGH) continue
        val score = seen?.let { (if (older) it.total else it.recent) * WEIGHT[tier] * (0.8 + (e.rating ?: 7f) / 50.0) }
        val key = name + "|" + released
        val had = best[key]
        // the French version first, then the one that says more about its kind, then the latest added
        val better = had == null || compareValuesBy(e, had.entry, { it.version == "FR" }, { -(genreTier(it.genres) ?: 9) }, { it.id }) > 0
        if (better) best[key] = Found(e, tier, score ?: had?.score) else if (had!!.score == null && score != null) best[key] = Found(had.entry, had.tier, score)
    }
    val measured = best.values.filter { it.score != null }.sortedByDescending { it.score }
    val rest = best.values.filter { it.score == null }.sortedWith(compareBy<Found> { it.tier }.thenByDescending { it.entry.id })
    if (!older) return (measured + rest).take(size).map { it.entry }
    val drawn = measured.take(size * 3).shuffled(random).take(size).sortedByDescending { it.score }
    return (drawn + rest.shuffled(random).take(size - drawn.size)).map { it.entry }
}
