package com.borealis.tv.xtream

import com.borealis.tv.model.Account
import com.borealis.tv.model.Episode
import com.borealis.tv.model.Kind
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/** What the provider says about the account. Times in milliseconds; null when it does not say. */
data class AccountInfo(val status: String, val expiresAtMs: Long?, val allowed: Int?, val inUse: Int?, val trial: Boolean)

sealed interface LoginResult {
    data class Ok(val server: String) : LoginResult
    data object BadCredentials : LoginResult
    data object Expired : LoginResult
    data class Unreachable(val message: String) : LoginResult
    data object NotXtream : LoginResult
}

/** Network side of Xtream Codes. Blocking: call from a background dispatcher only. */
class XtreamClient(private val http: OkHttpClient = defaultHttp()) {

    fun login(server: String, user: String, pass: String): LoginResult {
        val base = normalizeServer(server)
        val url = apiUrl(base, user, pass, null) ?: return LoginResult.NotXtream
        return try {
            http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) return LoginResult.NotXtream
                val r = JsonReader(InputStreamReader(resp.body!!.byteStream(), Charsets.UTF_8))
                r.isLenient = true
                readUserInfo(r, base)
            }
        } catch (e: IOException) {
            LoginResult.Unreachable(e.message ?: e.javaClass.simpleName)
        } catch (e: IllegalStateException) {
            LoginResult.NotXtream // not JSON
        } catch (e: com.google.gson.JsonParseException) {
            LoginResult.NotXtream
        }
    }

    private fun readUserInfo(r: JsonReader, base: String): LoginResult {
        if (r.peek() != JsonToken.BEGIN_OBJECT) return LoginResult.NotXtream
        var auth: String? = null
        var status: String? = null
        var exp: String? = null
        var found = false
        r.beginObject()
        while (r.hasNext()) {
            if (r.nextName() == "user_info" && r.peek() == JsonToken.BEGIN_OBJECT) {
                found = true
                r.beginObject()
                while (r.hasNext()) {
                    val k = r.nextName()
                    val v = if (r.peek() == JsonToken.NULL) { r.nextNull(); null }
                    else if (r.peek() == JsonToken.STRING || r.peek() == JsonToken.NUMBER || r.peek() == JsonToken.BOOLEAN) r.nextString()
                    else { r.skipValue(); null }
                    when (k) { "auth" -> auth = v; "status" -> status = v; "exp_date" -> exp = v }
                }
                r.endObject()
            } else r.skipValue()
        }
        r.endObject()
        if (!found) return LoginResult.NotXtream
        if (auth == null || auth == "0" || auth == "false") return LoginResult.BadCredentials
        if (status.equals("Expired", ignoreCase = true)) return LoginResult.Expired
        val expSec = exp?.toLongOrNull()
        if (expSec != null && expSec * 1000 < System.currentTimeMillis()) return LoginResult.Expired
        return LoginResult.Ok(base)
    }

    /** Blocking. Throws when the server cannot be reached or does not answer like an Xtream server. */
    @Throws(IOException::class)
    fun accountInfo(a: Account, pass: String): AccountInfo {
        val url = apiUrl(a.server, a.user, pass, null) ?: throw IOException("adresse invalide")
        http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return XtreamParser.parseAccountInfo(JsonReader(InputStreamReader(resp.body!!.byteStream(), Charsets.UTF_8)))
                ?: throw IOException("réponse incomprise")
        }
    }

    fun streamUrl(a: Account, pass: String, kind: Kind, id: Int, ext: String): String {
        val folder = when (kind) { Kind.LIVE -> "live"; Kind.MOVIE -> "movie"; Kind.SERIES -> "series" }
        // .ts works on every Xtream server, .m3u8 only on some
        val end = if (kind == Kind.LIVE) (if (ext == "m3u8") "m3u8" else "ts") else segment(ext)
        return "${a.server}/$folder/${segment(a.user)}/${segment(pass)}/$id.$end"
    }

    /** One path segment, percent-encoded only where needed (called for every channel of a list: keep it cheap). */
    private fun segment(s: String): String {
        if (s.all { it.code < 128 && (it.isLetterOrDigit() || it in "-._~!$&'()*+,;=:@") }) return s
        return "http://h".toHttpUrlOrNull()!!.newBuilder().addPathSegment(s).build().encodedPath.removePrefix("/")
    }

    /** Streams one API answer into [file]. A failed download leaves any existing [file] untouched. */
    @Throws(IOException::class)
    fun downloadTo(file: File, a: Account, pass: String, action: String, extra: Map<String, String> = emptyMap(), onBytes: (Int) -> Unit = {}) {
        val url = apiUrl(a.server, a.user, pass, action, extra) ?: throw IOException("adresse invalide")
        val tmp = File(file.path + ".part")
        try {
            http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                tmp.outputStream().use { out ->
                    val input = resp.body!!.byteStream()
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        onBytes(n)
                    }
                }
            }
            if (!tmp.renameTo(file)) { file.delete(); if (!tmp.renameTo(file)) throw IOException("écriture impossible") }
        } finally {
            tmp.delete()
        }
    }

    @Throws(IOException::class)
    fun seriesEpisodes(a: Account, pass: String, seriesId: Int): List<Episode> {
        val url = apiUrl(a.server, a.user, pass, "get_series_info", mapOf("series_id" to seriesId.toString()))
            ?: throw IOException("adresse invalide")
        http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val r = JsonReader(InputStreamReader(resp.body!!.byteStream(), Charsets.UTF_8))
            return XtreamParser.parseEpisodes(r)
        }
    }

    /** The next programmes of a live channel; empty when the provider has no guide or the call fails. */
    fun shortEpg(a: Account, pass: String, streamId: Int, limit: Int = 6): List<com.borealis.tv.model.Programme> = try {
        val url = apiUrl(a.server, a.user, pass, "get_short_epg", mapOf("stream_id" to streamId.toString(), "limit" to limit.toString()))
        if (url == null) emptyList() else http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) emptyList()
            else XtreamParser.parseShortEpg(JsonReader(InputStreamReader(resp.body!!.byteStream(), Charsets.UTF_8)))
        }
    } catch (e: Exception) { emptyList() }

    /** Synopsis of a movie (get_vod_info), or null when the provider has none or the call fails. */
    fun vodPlot(a: Account, pass: String, vodId: Int): String? = try {
        val url = apiUrl(a.server, a.user, pass, "get_vod_info", mapOf("vod_id" to vodId.toString())) ?: return null
        http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val r = JsonReader(InputStreamReader(resp.body!!.byteStream(), Charsets.UTF_8))
            XtreamParser.parseVodPlot(r)
        }
    } catch (e: Exception) { null }

    /** Synopsis, year, length and genre of a movie, or null. One light call: asked only once the viewer rests on a title. */
    fun vodMeta(a: Account, pass: String, vodId: Int): VodMeta? = try {
        val url = apiUrl(a.server, a.user, pass, "get_vod_info", mapOf("vod_id" to vodId.toString())) ?: return null
        http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) return null
            XtreamParser.parseVodMeta(JsonReader(InputStreamReader(resp.body!!.byteStream(), Charsets.UTF_8)))
        }
    } catch (e: Exception) { null }

    /** Year and genre of a series (the "info" block of get_series_info), or null. Asked only once the viewer rests on a title. */
    fun seriesMeta(a: Account, pass: String, seriesId: Int): VodMeta? = try {
        val url = apiUrl(a.server, a.user, pass, "get_series_info", mapOf("series_id" to seriesId.toString())) ?: return null
        http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) return null
            XtreamParser.parseVodMeta(JsonReader(InputStreamReader(resp.body!!.byteStream(), Charsets.UTF_8)))
        }
    } catch (e: Exception) { null }

    private fun apiUrl(base: String, user: String, pass: String, action: String?, extra: Map<String, String> = emptyMap()) =
        "$base/player_api.php".toHttpUrlOrNull()?.newBuilder()?.apply {
            addQueryParameter("username", user)
            addQueryParameter("password", pass)
            if (action != null) addQueryParameter("action", action)
            extra.forEach { (k, v) -> addQueryParameter(k, v) }
        }?.build()

    companion object {
        fun defaultHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS) // big catalogues take time
            .build()

        fun normalizeServer(input: String): String {
            var s = input.trim()
            if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) s = "http://$s"
            s = s.substringBefore("/player_api.php").trimEnd('/')
            return s
        }
    }
}
