package com.ipvio.stream

enum class Kind {
    LIVE { override val displayName = "Live TV" },
    MOVIE { override val displayName = "Movies" },
    SERIES { override val displayName = "Series" };

    abstract val displayName: String
}

data class Variant(val url: String, val label: String, val quality: String?, val lang: String?)

data class Episode(
    val season: Int, val num: Int, val title: String, val url: String,
    val variants: List<Variant> = emptyList(), val quality: String? = null
)

/**
 * Chooses the source of an episode by language, quality and source (user's preference).
 * Without a fixed quality [cap] decides (see [QualityLogic]): the best source the device handles well.
 */
fun pickVariant(ep: Episode, q: String?, lang: String?, label: String?, cap: Int = 4): Variant {
    var c = ep.variants.ifEmpty { listOf(Variant(ep.url, "", ep.quality, null)) }
    if (lang != null) c.filter { it.lang == lang }.takeIf { it.isNotEmpty() }?.let { c = it }
    if (q != null) c.filter { it.quality == q }.takeIf { it.isNotEmpty() }?.let { c = it }
    if (label != null) c.filter { it.label == label }.takeIf { it.isNotEmpty() }?.let { c = it }
    if (q == null && c.size > 1) return c[QualityLogic.order(c.map { it.quality }, cap).first()]
    return c.first()
}

// TN TV: the M3U parser and the compact episode table are not needed (the catalogue is in SQLite)
data class Item(
    val id: String,
    val kind: Kind,
    val title: String,
    val year: Int?,
    val url: String,
    val logo: String?,
    val group: String,
    val episodes: List<Episode> = emptyList(),
    val quality: String? = null,
    val tvgId: String? = null,
    /** Language according to the provider's tag (abbreviation from [LangTagLogic], "?" = no tag). */
    val lang: String = LangTagLogic.UNKNOWN,
    /** Source with several playlists shown at once: 0 = main playlist, 1 … = further ones (see [MultiLogic]). */
    val src: Int = 0,
    /** #22: date the provider added the title (Unix seconds, 0 = unknown, e.g. older caches or M3U). */
    val added: Long = 0L,
    /** T-076: TMDB id the provider sends with the title (Xtream "tmdb"); 0 = unknown, e.g. older caches or M3U. */
    val tmdb: Int = 0
) {
    // Key for the metadata cache: computed once per title instead of anew on every sort comparison.
    // Own field instead of "by lazy": saves two helper objects per title with 100,000+ titles.
    private var mkCache: String? = null
    val mk: String get() = mkCache ?: (kind.name + "|" + title.lowercase() + "|" + (year ?: 0)).also { mkCache = it }
}

