package com.borealis.tv.xtream

import com.borealis.tv.model.Category
import com.borealis.tv.model.Channel
import com.borealis.tv.model.Episode
import com.borealis.tv.model.Movie
import com.borealis.tv.model.Series
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken

class XtreamFormatException(msg: String) : Exception(msg)

private const val SHORTEST_MINUTES = 5

/** Tolerant, streaming parsing of Xtream answers: providers differ in types, nulls and shapes. */

object XtreamParser {

    fun parseCategories(r: JsonReader): List<Category> {
        val out = mutableListOf<Category>()
        eachObject(r) { m ->
            val id = m["category_id"]
            if (id != null) out += Category(id, m["category_name"]?.takeIf { it.isNotBlank() } ?: "Catégorie $id")
        }
        return out
    }

    fun parseChannels(r: JsonReader, sink: (Channel) -> Unit) = eachObject(r) { m ->
        val id = m["stream_id"]?.toIntOrNull() ?: return@eachObject
        sink(Channel(id, m["name"].orBlankTo("Chaîne $id"), m["stream_icon"].webUrl(), m["category_id"] ?: ""))
    }

    fun parseMovies(r: JsonReader, sink: (Movie) -> Unit) = eachObject(r) { m ->
        val id = m["stream_id"]?.toIntOrNull() ?: return@eachObject
        sink(
            Movie(
                id, m["name"].orBlankTo("Film $id"), m["stream_icon"].webUrl(), m["category_id"] ?: "",
                m["rating"]?.toFloatOrNull(), m["container_extension"].orBlankTo("mp4"), year = yearOf(m), tmdb = tmdbOf(m),
            )
        )
    }

    /** "2026", "2026-03-14"…: the year of release when the list carries one. */
    private fun yearOf(m: Map<String, String?>): Int? = (m["year"] ?: m["releaseDate"] ?: m["releasedate"] ?: m["release_date"])
        ?.let { Regex("""(19|20)\d\d""").find(it)?.value?.toInt() }

    private fun tmdbOf(m: Map<String, String?>): String? = (m["tmdb"] ?: m["tmdb_id"])?.trim()?.takeIf { it.isNotEmpty() && it != "0" }

    fun parseSeries(r: JsonReader, sink: (Series) -> Unit) = eachObject(r) { m ->
        val id = m["series_id"]?.toIntOrNull() ?: return@eachObject
        sink(
            Series(
                id, m["name"].orBlankTo("Série $id"), m["cover"].webUrl(), m["category_id"] ?: "",
                m["plot"]?.let(::cleanText)?.takeIf { it.isNotBlank() },
                genre = m["genre"]?.let(::cleanText)?.takeIf { it.isNotBlank() },
                rating = m["rating"]?.toFloatOrNull() ?: m["rating_5based"]?.toFloatOrNull()?.times(2f),
                year = yearOf(m),
                tmdb = tmdbOf(m),
            )
        )
    }

    /** Reads a whole get_series_info document; "episodes" is an object (season -> list) or a flat list. */
    fun parseEpisodes(r: JsonReader): List<Episode> {
        val out = mutableListOf<Episode>()
        if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); return out }
        r.beginObject()
        while (r.hasNext()) {
            if (r.nextName() == "episodes") readEpisodes(r, null, out) else r.skipValue()
        }
        r.endObject()
        return out.sortedWith(compareBy({ it.season }, { it.number }))
    }

    /** `{"info":{"plot":"…"}}` -> cleaned plot or null. */
    fun parseVodPlot(r: JsonReader): String? {
        if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); return null }
        var plot: String? = null
        r.beginObject()
        while (r.hasNext()) {
            if (r.nextName() == "info" && r.peek() == JsonToken.BEGIN_OBJECT) plot = readFlat(r)["plot"] else r.skipValue()
        }
        r.endObject()
        return plot?.let(::cleanText)?.takeIf { it.isNotBlank() }
    }

    /** What the provider says of a movie: synopsis, year, length in minutes, genre. */
    fun parseVodMeta(r: JsonReader): VodMeta? {
        if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); return null }
        var m: Map<String, String?>? = null
        r.beginObject()
        while (r.hasNext()) { if (r.nextName() == "info" && r.peek() == JsonToken.BEGIN_OBJECT) m = readFlat(r) else r.skipValue() }
        r.endObject()
        m ?: return null
        val year = (m["releasedate"] ?: m["releaseDate"] ?: m["release_date"] ?: m["year"])?.let { Regex("""(19|20)\d\d""").find(it)?.value }
        // providers often fill one of these wrong (minutes written as seconds): a length of a few minutes is not believed
        val minutes = listOfNotNull(
            m["duration_secs"]?.toLongOrNull()?.let { (it / 60).toInt() },
            m["duration"]?.split(":")?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 3 }?.let { it[0] * 60 + it[1] },
            m["episode_run_time"]?.toIntOrNull(),
        ).firstOrNull { it >= SHORTEST_MINUTES }
        fun text(k: String) = m[k]?.let(::cleanText)?.takeIf { it.isNotBlank() }
        return VodMeta(text("plot"), year, minutes, text("genre"), text("cast") ?: text("actors"), text("director"), text("country"),
            m["rating"]?.toFloatOrNull() ?: m["rating_5based"]?.toFloatOrNull()?.times(2f),
            (m["tmdb_id"] ?: m["tmdb"])?.trim()?.takeIf { it.isNotEmpty() && it != "0" })
    }

    private fun readEpisodes(r: JsonReader, season: Int?, out: MutableList<Episode>) {
        when (r.peek()) {
            JsonToken.BEGIN_OBJECT -> { // season -> list
                r.beginObject()
                while (r.hasNext()) readEpisodes(r, r.nextName().toIntOrNull() ?: season, out)
                r.endObject()
            }
            JsonToken.BEGIN_ARRAY -> {
                r.beginArray()
                while (r.hasNext()) {
                    if (r.peek() == JsonToken.BEGIN_OBJECT) {
                        val m = readFlat(r)
                        val id = m["id"] ?: continue
                        val s = m["season"]?.toIntOrNull() ?: season ?: 1
                        val n = m["episode_num"]?.toIntOrNull() ?: 0
                        out += Episode(id, s, n, m["title"].orBlankTo("Épisode $n"), m["container_extension"].orBlankTo("mp4"))
                    } else readEpisodes(r, season, out)
                }
                r.endArray()
            }
            else -> r.skipValue()
        }
    }

    /** Calls [each] for every object of a top-level array. `false` / `null` mean "empty"; an object is a server error. */
    /** get_short_epg: {"epg_listings":[{title, description (base64), start_timestamp, stop_timestamp}]}. Entries without times are dropped. */
    fun parseShortEpg(r: JsonReader): List<com.borealis.tv.model.Programme> {
        val out = mutableListOf<com.borealis.tv.model.Programme>()
        if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); return out }
        r.beginObject()
        while (r.hasNext()) {
            if (r.nextName() == "epg_listings" && r.peek() == JsonToken.BEGIN_ARRAY) eachObject(r) { m ->
                val start = m["start_timestamp"]?.toLongOrNull() ?: return@eachObject
                val end = (m["stop_timestamp"] ?: m["end_timestamp"])?.toLongOrNull() ?: return@eachObject
                val title = guideText(m["title"])
                if (end > start && title.isNotEmpty()) out += com.borealis.tv.model.Programme(title, guideText(m["description"]), start * 1000, end * 1000)
            } else r.skipValue()
        }
        r.endObject()
        return out.sortedBy { it.startMs }
    }

    /** The guide is usually base64; a few servers send plain text. */
    private fun guideText(s: String?): String {
        if (s.isNullOrBlank()) return ""
        val decoded = runCatching { String(java.util.Base64.getDecoder().decode(s.trim()), Charsets.UTF_8) }.getOrNull()
        return cleanText(if (decoded == null || '\uFFFD' in decoded) s else decoded)
    }

    fun parseAccountInfo(r: JsonReader): AccountInfo? {
        if (r.peek() != JsonToken.BEGIN_OBJECT) return null
        var out: AccountInfo? = null
        r.beginObject()
        while (r.hasNext()) {
            if (r.nextName() == "user_info" && r.peek() == JsonToken.BEGIN_OBJECT) {
                val m = readFlat(r)
                out = AccountInfo(
                    m["status"] ?: "?", m["exp_date"]?.toLongOrNull()?.let { it * 1000 },
                    m["max_connections"]?.toIntOrNull(), m["active_cons"]?.toIntOrNull(), m["is_trial"] == "1",
                )
            } else r.skipValue()
        }
        r.endObject()
        return out
    }

    private fun eachObject(r: JsonReader, each: (Map<String, String?>) -> Unit) {
        when (r.peek()) {
            JsonToken.BEGIN_ARRAY -> {
                r.beginArray()
                while (r.hasNext()) {
                    if (r.peek() == JsonToken.BEGIN_OBJECT) each(readFlat(r)) else r.skipValue()
                }
                r.endArray()
            }
            JsonToken.NULL, JsonToken.BOOLEAN -> r.skipValue()
            else -> throw XtreamFormatException("la réponse n'est pas une liste")
        }
    }

    /** One flat JSON object: scalars as strings (null stays null); nested values are skipped. */
    private fun readFlat(r: JsonReader): Map<String, String?> {
        val m = HashMap<String, String?>(12)
        r.beginObject()
        while (r.hasNext()) {
            val k = r.nextName()
            when (r.peek()) {
                JsonToken.STRING, JsonToken.NUMBER -> m[k] = r.nextString()
                JsonToken.BOOLEAN -> m[k] = r.nextBoolean().toString()
                JsonToken.NULL -> { r.nextNull(); m[k] = null }
                else -> r.skipValue()
            }
        }
        r.endObject()
        return m
    }

    /** Pictures come from the provider: only web addresses, never file:// or content:// on this device. */
    private fun String?.webUrl(): String? =
        this?.trim()?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
    private fun String?.orBlankTo(fallback: String): String = this?.trim()?.takeIf { it.isNotEmpty() } ?: fallback

    private val tag = Regex("<[^>]*>")
    private fun cleanText(s: String): String =
        tag.replace(s, "").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
            .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").trim()
}

/** See [XtreamParser.parseVodMeta]. */
data class VodMeta(val plot: String?, val year: String?, val minutes: Int?, val genre: String?, val cast: String? = null, val director: String? = null, val country: String? = null, val rating: Float? = null, val tmdb: String? = null)
