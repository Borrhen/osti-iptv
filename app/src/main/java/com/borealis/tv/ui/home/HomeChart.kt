package com.borealis.tv.ui.home

import com.borealis.tv.data.NetflixTop
import com.borealis.tv.data.Watched
import kotlin.random.Random

/** A title of the playlist that may enter the chart. [genres]: what is known of its kind (category name, provider's genre). */
class ChartEntry(val id: Int, val name: String, val poster: String, val genres: String, val rating: Float?, val version: String, /** As the provider's list gives it, 0 when it does not. */ val year: Int = 0, /** TMDB number from the sheet, "" or null when unknown. */ val tmdb: String? = null)

private fun kinds(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

// The order asked for: thrillers, then mystery, then crime, then drama
private val TIERS = listOf(
    kinds("thriller|suspense|psycho|espion|\\bspy|إثارة|اثارة|تشويق|جاسوس"),
    kinds("myst|غموض"),
    kinds("crime|crimen|polic|bank|banque|braquage|heist|جريمة|بنك"),
    kinds("drama|drame|دراما"),
)
private val WEIGHT = doubleArrayOf(2.0, 1.6, 1.3, 1.0)

/** 0 for a thriller… 3 for a drama, null for anything else. */
fun genreTier(genres: String): Int? = TIERS.indexOfFirst { it.containsMatchIn(genres) }.takeIf { it >= 0 }

// never on the start screen; and a drama that is really a comedy or a romance stays out
private val NEVER = kinds("animation|anim[ée]|enfant|\\bkids\\b|famil|documentaire|documentary|reality|r[ée]alit[ée]|spectacle|concert|\\bsport|comique")
private val LIGHT = kinds("com[ée]di|comedy|romance")

/** Thriller, mystery, crime or drama, and nothing that makes it something else. */
fun fits(genres: String): Boolean {
    val tier = genreTier(genres) ?: return false
    return !NEVER.containsMatchIn(genres) && !(tier == 3 && LIGHT.containsMatchIn(genres))
}


/** A note worth showing: providers write 1, 2 or a perfect 10 for titles nobody really noted. */
fun shownNote(rating: Float?): Float? = rating?.takeIf { it > 2f && it < 10f }

/** The one kind written under a title, always in the same words. */
fun genreName(genres: String): String? = genreTier(genres)?.let { listOf("Thriller", "Mystère", "Crime", "Drame")[it] }

// Arabic series, as asked: the Egyptian shelves only; never foreign series subtitled or dubbed, children's, religious,
// talk or old shelves
private val EGYPT = kinds("مصر|egypt|égypt")
private val NOT_OURS = kinds("turk|ترك|korea|كوري|india|هند|sub|مترجم|مدبلج|dub|\\b(tr|in|kr|de|es|it)\\b|kids|cartoon|enfant|اطفال|أطفال|كرتون|برامج|ديني|islam|وثائق|docu|show|كلاسيك|classic|قديم|\\bold\\b|مسرح")

fun arabicSeriesShelf(name: String): Boolean = EGYPT.containsMatchIn(name) && !NOT_OURS.containsMatchIn(name)

/** One place in three goes to an Arabic series, as long as there are some; either list fills what the other cannot. */
fun blend(main: List<ChartEntry>, arabic: List<ChartEntry>, size: Int = 20): List<ChartEntry> {
    val a = ArrayDeque(main); val b = ArrayDeque(arabic); val out = ArrayList<ChartEntry>(size)
    val names = HashSet<String>()
    while (out.size < size && (a.isNotEmpty() || b.isNotEmpty())) {
        val arabTurn = out.size % 3 == 2
        val next = if (arabTurn && b.isNotEmpty() || a.isEmpty()) b.removeFirst() else a.removeFirst()
        // the same series may sit on a French shelf and an Arabic one
        if (names.add(sameTitle(next.name))) out += next
    }
    return out
}

private val BRACKETS = Regex("""\[[^\]]*]|\([^)]*\)""")
private val EDITION = Regex("""(?i)(?<![\p{L}\p{N}])(4k|uhd|fhd|hd|sd|hdr|hevc|multi|vostfr|vost|cam|hdcam|dv|bluray|web dl|x265|h265|truefrench|vff|vfq|vf)(?![\p{L}\p{N}])""")

/** The title stripped of everything that only tells one copy from another: two copies of a film meet here. */
fun sameTitle(name: String): String {
    val bare = java.text.Normalizer.normalize(displayTitle(name), java.text.Normalizer.Form.NFKC).replace(BRACKETS, " ").replace(EDITION, " ")
    return NetflixTop.key(bare).ifEmpty { NetflixTop.key(name) }
}

/** One place per title: the same name, or the very same poster under another name, is the same thing. */
fun distinctTitles(list: List<ChartEntry>): List<ChartEntry> =
    list.distinctBy { sameTitle(it.name) }.distinctBy { e ->
        // picture servers name a file after its content (a long code); a short or shared name ("no-poster.jpg") says nothing
        e.poster.substringAfterLast('/').takeIf { it.length >= 20 && it.any(Char::isDigit) } ?: e.id
    }.distinctBy { it.tmdb?.takeIf(String::isNotEmpty) ?: it.id }

/** Only titles noted this well enter the charts. */
const val MIN_NOTE = 7.5f

private val OTHER_KINDS = kinds("action|aventure|adventure|horreur|horror|western|guerre|\\bwar\\b|science|fantast|fantasy|musique|music|histoire|history|sci-fi")

/** One of the four kinds, or a shelf that says nothing of its kind; never another one. */
fun wanted(genres: String): Boolean =
    if (genreTier(genres) != null) fits(genres) else !NEVER.containsMatchIn(genres) && !LIGHT.containsMatchIn(genres) && !OTHER_KINDS.containsMatchIn(genres)

/**
 * The chart, in the order asked for: the latest year first, then thriller, mystery, crime, drama (kinds the list does not
 * say come last), then the note. One place per title.
 */
fun topList(entries: List<ChartEntry>, size: Int = 20): List<ChartEntry> = distinctTitles(
    entries.sortedWith(
        compareByDescending<ChartEntry> { it.year }.thenBy { genreTier(it.genres) ?: 4 }.thenByDescending { it.rating ?: 0f }.thenByDescending { it.id },
    ),
).take(size)
