package com.borealis.tv.ui.home

import com.borealis.tv.model.Category

/** One band of the start screen: its title and the movie categories it takes posters from. */
class Band(val title: String, val categoryIds: List<String>)

private fun words(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
// Never on the start screen, whatever else the name says
private val ADULT = words("""xxx|adult|porn|erot|sex|\+\s?18|18\s?\+|للكبار""")
private val ARABIC = words("""arab|عرب|مصر|egypt|^\W*ar\b""")
private val NETFLIX = words("""netflix|\bnfx\b|نتفلكس|نتفليكس""")
private val NEW = words("""\bnew\b|nouveau|r[ée]cent|202[5-7]|جديد|اجنبي|أجنبي|ajnabi|box\s?office|sorties""")
private val SHARP = words("""4k|uhd|fhd|\bhd\b""")
private val SUSPENSE = words("""thriller|suspense|إثارة|اثارة|تشويق|غموض|polic|crime|myst[eè]r""")

/**
 * Arabic films, Netflix and new releases, HD categories first. A band with no matching category is left out;
 * if nothing matches at all, the first (non adult) categories make one band.
 */
fun pickBands(categories: List<Category>): List<Band> {
    val ok = categories.filterNot { ADULT.containsMatchIn(it.name) }
    fun band(title: String, match: Regex): Band? =
        ok.filter { match.containsMatchIn(it.name) }.sortedByDescending { SHARP.containsMatchIn(it.name) }.take(4)
            .takeIf { it.isNotEmpty() }?.let { found -> Band(title, found.map { it.id }) }
    return listOfNotNull(band("Films arabes", ARABIC), band("Netflix", NETFLIX), band("Nouveautés", NEW))
        .ifEmpty { if (ok.isEmpty()) emptyList() else listOf(Band("À découvrir", ok.take(4).map { it.id })) }
}

/** One poster of the start screen. */
class Card(val id: Int, val title: String, val image: String, val band: String, val series: Boolean = false, val rating: Float? = null, val year: Int = 0, val genre: String? = null)

/**
 * A different selection at every start: [perBand] titles drawn at random among each band's recent ones, then the bands
 * take turns (one Arabic film, one Netflix, one new release…). A title present in two bands is shown once.
 */
fun pickCards(
    bands: List<Pair<String, List<Triple<Int, String, String>>>>, perBand: Int, random: kotlin.random.Random,
    /** Names of the bands whose titles are series. */
    seriesBands: Set<String> = emptySet(),
): List<Card> {
    val drawn = bands.map { (band, titles) -> titles.shuffled(random).take(perBand).map { (id, title, image) -> Card(id, title, image, band, band in seriesBands) } }
    val longest = drawn.maxOfOrNull { it.size } ?: 0
    return (0 until longest).flatMap { i -> drawn.mapNotNull { it.getOrNull(i) } }.distinctBy { it.image }
}

/** Categories whose name announces suspense, never adult ones. */
fun suspenseCategories(categories: List<Category>): List<String> =
    categories.filter { SUSPENSE.containsMatchIn(it.name) && !ADULT.containsMatchIn(it.name) }.map { it.id }

/** The only kinds the start screen shows: drama, crime, thriller, mystery, heist (bank), espionage, suspense. */
val TRENDY_GENRES = listOf(
    "drama", "drame", "crime", "polic", "thriller", "suspense", "myst", "bank", "banque", "braquage", "heist", "espion", "spy",
    "دراما", "جريمة", "إثارة", "اثارة", "تشويق", "غموض", "جاسوس", "بنك",
)
private val TRENDY = words(TRENDY_GENRES.joinToString("|"))

private val OUR_CODES = setOf("FR", "VF", "VOSTFR", "EN", "US", "UK", "ES", "ESP", "SP", "LAT", "AR", "ARA", "ARAB")
private val OTHER_CODES = setOf(
    "KU", "KRD", "TR", "DE", "IT", "PT", "BR", "NL", "PL", "RU", "IN", "HI", "FA", "IR", "SE", "NO", "DK", "FI", "GR", "RO", "AL", "BG", "CZ", "HU",
    "CN", "JP", "KR", "GER", "DEU", "ITA", "POL", "RUS", "KOR", "TUR", "KUR", "POR", "NLD", "SWE", "SC", "NORDIC", "SW", "TH", "VN", "PH", "ID", "IL", "HE", "AF", "SO", "PK", "UR", "BN", "ML", "TA", "TE", "EXYU", "SR", "HR", "BA", "MK", "SI", "SK", "UA", "AZ", "KZ", "UZ",
)
private val FRENCH = words("""fren|fran[çc]""")
private val ENGLISH = words("""english|anglais""")
private val OTHER_WORDS = words("""espa[ñn]|spanish|espagnol|latino|arab|عرب|kurd|turk|german|deutsch|allemand|ital|portug|hindi|india|russia|polish|persian|iran|korea|chin|japan|albani|greek|roman""")

private val SPLIT = Regex("[^\\p{L}0-9]+")
private fun family(code: String) = when (code) { "FR", "VF", "VOSTFR" -> "FR"; "EN", "US", "UK" -> "EN"; "ES", "ESP", "SP", "LAT" -> "ES"; "AR", "ARA", "ARAB" -> "AR"; else -> null }

/** A provider's tag ("4K-FR", "AR-TR-S"): true = exactly one of our languages, false = another or two of them, null = no language in it. */
private fun ofTag(tag: String): Boolean? {
    val codes = tag.split(SPLIT).filter { it.isNotEmpty() }
    if (codes.any { it in OTHER_CODES }) return false
    val ours = codes.mapNotNull(::family).distinct()
    return when (ours.size) { 0 -> null; 1 -> true; else -> false }
}

/** In a free category name the first code counts: "DE" further on is often just the French word. */
private fun inName(name: String): Boolean? = name.split(SPLIT).firstNotNullOfOrNull { if (family(it) != null) true else if (it in OTHER_CODES) false else null }

private val TAG_END = Regex(""" - |\||:|\]|\)""")

/** "FR - Title", "|AR| Title", "AR-TR-S - Title", "KU-S: Title": the tag the provider puts in front, and where the title starts. */
private fun tagOf(title: String): Pair<String, Int>? {
    val start = title.indexOfFirst { it.isLetterOrDigit() }.coerceAtLeast(0)
    val t = title.substring(start)
    val end = TAG_END.find(t) ?: return null
    val tag = t.substring(0, end.range.first)
    return if (tag.length <= 12 && '(' !in tag) tag to start + end.range.last + 1 else null
}

/**
 * The version a title is written in, when it is one the start screen shows: "FR" or "EN". Null for any other language or a
 * double label (AR-DE, AR-TR). The tag in front of the title decides, else the category's name. Without [strict] a title
 * saying nothing at all passes as "?".
 */
fun versionOf(title: String, category: String, strict: Boolean = true): String? {
    val categoryTag = tagOf(category)?.first
    if (categoryTag != null && ofTag(categoryTag) == false) return null
    val own = tagOf(title)?.first
    val said = if (own != null && ofTag(own) != null) {
        if (ofTag(own) == false) return null
        own.split(SPLIT).firstNotNullOfOrNull(::family)
    } else spokenAfter(title) ?: category.split(SPLIT).firstNotNullOfOrNull { family(it) ?: if (it in OTHER_CODES) "X" else null }
        ?: if (FRENCH.containsMatchIn(category)) "FR" else if (ENGLISH.containsMatchIn(category)) "EN" else if (OTHER_WORDS.containsMatchIn(category)) "X" else null
    return if (said == null) "?".takeIf { !strict } else said.takeIf { it == "FR" || it == "EN" }
}

// what some playlists write after the name: year, country or language, picture quality
private val TAIL = Regex("""(\s*(\((?:(?:19|20)\d\d|[A-Z]{2,3}|MULTI|VOSTFR)\)|\[[A-Z0-9 -]{2,10}]|(?<=(?:\)|FHD|UHD|HD|SD|4K|HDR|HEVC|MULTI|VOSTFR) )(?:19|20)\d\d\b|\b(?:FHD|UHD|HD|SD|4K|HDR|HEVC|MULTI|VOSTFR)\b))+\s*$""")

/** The language written after the name, "(FR)" or "VOSTFR": only French and English say something there. */
private fun spokenAfter(title: String): String? {
    val tail = TAIL.find(title)?.value ?: return null
    if ("MULTI" in tail) return "FR" // several sound tracks, French among them
    return tail.split(SPLIT).firstNotNullOfOrNull { family(it)?.takeIf { f -> f == "FR" || f == "EN" && it != "US" && it != "UK" } }
}

/** The name alone, for the large title: without the provider's tag in front, the year and the country behind. */
fun displayTitle(title: String): String {
    val tag = tagOf(title)
    val bare = if (tag != null && ofTag(tag.first) != null) title.substring(tag.second) else title
    return bare.replace(TAIL, "").trim().ifEmpty { title }
}

private val YEAR = Regex("""\((19|20)\d\d\)""")

// …or bare at the very end, after a quality or language tag: "(MULTI) FHD 2025" (never "Blade Runner 2049")
private val BARE_YEAR = Regex("""(?:\)|\b(?:FHD|UHD|HD|SD|4K|HDR|HEVC|MULTI|VOSTFR))\s+((?:19|20)\d\d)\s*$""")

/** The year the provider writes after the title; 0 when it gives none. */
fun releaseYear(title: String): Int = YEAR.findAll(title).lastOrNull()?.value?.trim('(', ')')?.toInt()
    ?: BARE_YEAR.find(title)?.groupValues?.get(1)?.toInt() ?: 0

fun trendyCategories(categories: List<Category>): List<String> =
    categories.filter { TRENDY.containsMatchIn(it.name) && !ADULT.containsMatchIn(it.name) }.map { it.id }

/** Arabic categories, never adult ones. */
fun arabicCategories(categories: List<Category>): List<String> =
    categories.filter { ARABIC.containsMatchIn(it.name) && !ADULT.containsMatchIn(it.name) }.map { it.id }

fun allowedCategories(categories: List<Category>): List<String> = categories.filterNot { ADULT.containsMatchIn(it.name) }.map { it.id }
