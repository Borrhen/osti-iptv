package com.ipvio.stream

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Online subtitles (OpenSubtitles, REST API v1), Arabic and French only. Used only when the stream carries none of its own in those languages.
 * The person's own API key and account are kept in this app's private storage; the only things sent out are the cleaned film title
 * (or the TMDB number when the catalogue has one) and the two languages wanted.
 */
object SubSearch {
    const val LANGS = "ar,fr"
    private const val API = "https://api.opensubtitles.com/api/v1"
    private const val AGENT = "Osti v1.0"

    /** [exact]: OpenSubtitles says this subtitle was made for this very file (same hash), so it is in step with the picture. */
    class Hit(val fileId: Int, val lang: String, val release: String, val downloads: Int, val exact: Boolean = false)

    /** The few bytes read here (a tiny preference file, one subtitle file) are fine on the main thread; strict mode need not be told otherwise. */
    private inline fun <T> light(block: () -> T): T {
        val old = android.os.StrictMode.allowThreadDiskReads()
        try { return block() } finally { android.os.StrictMode.setThreadPolicy(old) }
    }

    private fun prefs(c: Context) = c.getSharedPreferences("online_subs", Context.MODE_PRIVATE)
    fun apiKey(c: Context): String = light { prefs(c).getString("key", "") ?: "" }
    fun user(c: Context): String = light { prefs(c).getString("user", "") ?: "" }
    fun password(c: Context): String = light { prefs(c).getString("pass", "") ?: "" }
    fun save(c: Context, key: String, user: String, pass: String) {
        prefs(c).edit().putString("key", key.trim()).putString("user", user.trim()).putString("pass", pass).apply()
        token = null
    }
    fun configured(c: Context) = apiKey(c).isNotBlank() && user(c).isNotBlank() && password(c).isNotBlank()

    // ------------------------------------------------------------------------------------------ pure helpers (unit-tested)

    private val NOISE = Regex(
        "\\b(multi|vostfr|vff|vfq|vf|vo|fhd|uhd|hd|sd|4k|hdr10?|hdr|sdr|dolby|vision|1080p|720p|2160p|x26[45]|h26[45]|web-?dl|bluray|hdtv)\\b",
        RegexOption.IGNORE_CASE,
    )

    /** "Pris au piège - Caught Stealing (MULTI) FHD 2025" → ("Pris au piège - Caught Stealing", "2025"). */
    fun cleanTitle(raw: String): Pair<String, String?> {
        var s = raw.replace(Regex("\\s+S\\d{1,2}\\s*E\\d{1,3}\\s*$", RegexOption.IGNORE_CASE), "")
        val year = Regex("\\b(19|20)\\d{2}\\b").findAll(s).lastOrNull()?.value
        s = s.replace(Regex("[\\[(][^\\])]*[\\])]"), " ")
        s = NOISE.replace(s, " ")
        if (year != null) s = s.replace(Regex("\\b$year\\b"), " ")
        s = s.replace(Regex("[_.]+"), " ").replace(Regex("\\s+"), " ").trim(' ', '-', '|', '·')
        return s to year
    }

    /** The answer of the search, the most downloaded first, Arabic and French only. */
    fun parseHits(json: String): List<Hit> {
        val data = runCatching { JSONObject(json).optJSONArray("data") }.getOrNull() ?: return emptyList()
        val out = ArrayList<Hit>()
        for (i in 0 until data.length()) {
            val a = data.optJSONObject(i)?.optJSONObject("attributes") ?: continue
            val lang = a.optString("language").lowercase().substringBefore('-')
            if (lang != "ar" && lang != "fr") continue
            val file = a.optJSONArray("files")?.optJSONObject(0) ?: continue
            val id = file.optInt("file_id", 0)
            if (id <= 0) continue
            val name = a.optString("release").ifBlank { file.optString("file_name") }
            out.add(Hit(id, lang, name, a.optInt("download_count", 0), a.optBoolean("moviehash_match", false)))
        }
        return out.sortedWith(compareByDescending<Hit> { it.exact }.thenByDescending { it.downloads }).take(12)
    }

    /**
     * The OpenSubtitles file hash: the size plus the first and the last 64 KiB read as little-endian 64-bit numbers, as 16 hex digits.
     * Two copies of the same release give the same hash, which is how a subtitle made for this exact file is recognised.
     */
    fun hashOf(first: ByteArray, last: ByteArray, size: Long): String {
        fun sum(b: ByteArray): Long {
            var h = 0L
            var i = 0
            while (i + 8 <= b.size) {
                var v = 0L
                for (k in 7 downTo 0) v = (v shl 8) or (b[i + k].toLong() and 0xFF)
                h += v; i += 8
            }
            return h
        }
        return "%016x".format(size + sum(first) + sum(last))
    }

    /** UTF-8 when the file is valid UTF-8, otherwise the usual legacy code page of the language. */
    fun decode(bytes: ByteArray, lang: String): String {
        val strict = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        val text = runCatching { strict.decode(ByteBuffer.wrap(bytes)).toString() }.getOrNull()
            ?: String(bytes, Charset.forName(if (lang == "ar") "windows-1256" else "windows-1252"))
        return text.removePrefix("﻿")
    }

    // ------------------------------------------------------------------------------------------ network (call off the main thread)

    private var token: String? = null
    private var tokenAt = 0L

    private fun call(method: String, path: String, key: String, body: String? = null, bearer: String? = null): String {
        val con = URL(if (path.startsWith("http")) path else "$API$path").openConnection() as HttpURLConnection
        try {
            con.requestMethod = method
            con.connectTimeout = 15_000; con.readTimeout = 20_000
            con.setRequestProperty("Api-Key", key)
            con.setRequestProperty("User-Agent", AGENT)
            con.setRequestProperty("Accept", "application/json")
            if (bearer != null) con.setRequestProperty("Authorization", "Bearer $bearer")
            if (body != null) {
                con.doOutput = true
                con.setRequestProperty("Content-Type", "application/json")
                con.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = con.responseCode
            val stream = if (code in 200..299) con.inputStream else con.errorStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            if (code !in 200..299) throw java.io.IOException("HTTP $code")
            return text
        } finally { con.disconnect() }
    }

    private fun q(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun range(url: String, from: Long?, to: Long?, suffix: Long? = null): Pair<ByteArray, Long>? {
        val con = URL(url).openConnection() as HttpURLConnection
        return try {
            con.connectTimeout = 8_000; con.readTimeout = 12_000
            con.setRequestProperty("Range", if (suffix != null) "bytes=-$suffix" else "bytes=$from-$to")
            con.setRequestProperty("User-Agent", AGENT)
            if (con.responseCode != 206) null
            else {
                val total = con.getHeaderField("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: return null
                con.inputStream.use { it.readBytes() } to total
            }
        } catch (e: Exception) { null } finally { con.disconnect() }
    }

    /** Hash of the stream file (two small range requests), remembered for the title; null when the server will not serve ranges. */
    fun movieHash(c: Context, url: String, key: String): String? {
        light { prefs(c).getString("hash_" + safe(key), null) }?.let { return it }
        val head = range(url, 0, 65535) ?: return null
        if (head.second < 131072) return null
        val tail = range(url, null, null, 65536) ?: return null
        val h = hashOf(head.first, tail.first, head.second)
        prefs(c).edit().putString("hash_" + safe(key), h).apply()
        return h
    }

    /** Arabic and French subtitles for a film or an episode. [title] is the film or the series, as the catalogue names it. */
    fun search(c: Context, title: String, season: Int, episode: Int, tmdb: Int, hash: String? = null): List<Hit> {
        val (name, year) = cleanTitle(title)
        val sb = StringBuilder("/subtitles?languages=$LANGS&order_by=download_count")
        if (hash != null) sb.append("&moviehash=").append(hash)
        if (tmdb > 0) sb.append("&tmdb_id=").append(tmdb) else sb.append("&query=").append(q(name))
        if (year != null && season == 0) sb.append("&year=").append(year)
        if (season > 0 && episode > 0) sb.append("&type=episode&season_number=").append(season).append("&episode_number=").append(episode)
        else sb.append("&type=movie")
        return parseHits(call("GET", sb.toString(), apiKey(c)))
    }

    private fun login(c: Context): String {
        token?.takeIf { System.currentTimeMillis() - tokenAt < 12 * 3600_000L }?.let { return it }
        val body = JSONObject().put("username", user(c)).put("password", password(c)).toString()
        val t = JSONObject(call("POST", "/login", apiKey(c), body)).optString("token")
        if (t.isBlank()) throw java.io.IOException("login")
        token = t; tokenAt = System.currentTimeMillis()
        return t
    }

    /** Downloads a subtitle, stores it as UTF-8 for this title ([key]) and remembers it. Returns false on any failure. */
    fun download(c: Context, hit: Hit, key: String): Boolean = runCatching {
        val link = JSONObject(call("POST", "/download", apiKey(c), JSONObject().put("file_id", hit.fileId).put("sub_format", "srt").toString(), login(c)))
            .optString("link")
        require(link.isNotBlank())
        val con = URL(link).openConnection() as HttpURLConnection
        val bytes = try { con.connectTimeout = 15_000; con.readTimeout = 30_000; con.inputStream.use { it.readBytes() } } finally { con.disconnect() }
        val dir = File(c.cacheDir, "subs").apply { mkdirs() }
        File(dir, safe(key) + ".srt").writeText(decode(bytes, hit.lang), Charsets.UTF_8)
        prefs(c).edit().putString("lang_" + safe(key), hit.lang).apply()
        true
    }.getOrDefault(false)

    private fun safe(key: String) = key.replace(Regex("[^A-Za-z0-9#_-]"), "_")

    /** The title with its remembered online subtitle, or null when it has none (plain stream). */
    fun item(c: Context, url: String, key: String): MediaItem? = light { itemOf(c, url, key) }

    private fun itemOf(c: Context, url: String, key: String): MediaItem? {
        val f = File(File(c.cacheDir, "subs"), safe(key) + ".srt")
        if (!f.isFile || f.length() == 0L) return null
        val lang = prefs(c).getString("lang_" + safe(key), null)
        val sub = MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(f))
            .setMimeType(MimeTypes.APPLICATION_SUBRIP)
            .setLanguage(lang)
            .setLabel(if (lang == "ar") "Arabe (en ligne)" else "Français (en ligne)")
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        return MediaItem.Builder().setUri(url).setSubtitleConfigurations(listOf(sub)).build()
    }
}
