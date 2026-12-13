package com.ipvio.stream

import androidx.media3.common.C
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

/**
 * Retry rules for loading streams. IPTV servers often drop a connection for a moment (overloaded, connection switch,
 * Wi-Fi hiccup). The player's default of 3 attempts (one after the other, 0/1/2 s) then gives up too early and the
 * viewer sees a stall plus a restart; here it tries up to 6 times with a growing pause (at most 5 s) before it reports an error.
 *
 * No retries where they cannot help (login, subscription or address wrong, certificate does not match): the app's own
 * error handling then switches to another source or shows the message at once.
 */
class IptvLoadErrorPolicy : DefaultLoadErrorHandlingPolicy(RETRIES) {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val e = loadErrorInfo.exception
        if (e is HttpDataSource.InvalidResponseCodeException && isFinalStatus(e.responseCode)) return C.TIME_UNSET
        if (TlsFallback.isHostMismatch(e)) return C.TIME_UNSET
        return super.getRetryDelayMsFor(loadErrorInfo)
    }

    companion object {
        const val RETRIES = IptvRetryRules.RETRIES
        fun isFinalStatus(code: Int): Boolean = IptvRetryRules.isFinalStatus(code)
    }
}

/**
 * TN TV: how streams are fetched. OkHttp (as for the catalogue) follows redirects, also between http and https, and
 * encodes the addresses properly. A refusal is noted in the system log for diagnosis, without address or password.
 * Nothing here ever asks the provider a second time: repeated requests can get an account blocked.
 */
object StreamHttp {
    private val client: okhttp3.OkHttpClient by lazy {
        okhttp3.OkHttpClient.Builder()
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(true).followSslRedirects(true)
            // Cut connections and time-outs (not the ones the player cancels itself when it changes channel)
            .addInterceptor { chain ->
                try {
                    chain.proceed(chain.request())
                } catch (e: java.io.IOException) {
                    if (!chain.call().isCanceled()) android.util.Log.w("OstiNet", "network ${e.javaClass.simpleName} | ${kindOf(chain.request().url.pathSegments)}")
                    throw e
                }
            }
            .addNetworkInterceptor { chain ->
                val request = chain.request()
                val response = chain.proceed(request)
                if (response.code >= 400) {
                    val first = chain.call().request().url
                    val hop = if (request.url.host != first.host) "other host" else if (request.url != first) "redirected" else "first address"
                    android.util.Log.w("OstiNet", note(response.code, first.pathSegments, request.url.pathSegments, request.header("Range"), hop, response.message, response.header("Server")))
                }
                response
            }
            .build()
    }

    fun factory(): androidx.media3.datasource.DataSource.Factory = androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(client)

    private fun kindOf(path: List<String>) = path.firstOrNull()?.takeIf { it == "live" || it == "movie" || it == "series" } ?: "other"

    /** One line about a refused request: what kind of thing and how, never the address, user name or password. */
    fun note(code: Int, asked: List<String>, sent: List<String>, range: String?, hop: String, message: String, server: String?): String {
        fun ending(path: List<String>) = path.lastOrNull()?.substringAfterLast('.', "")?.take(5).orEmpty()
        val odd = sent.lastOrNull().orEmpty().any { it == ' ' || it.code > 127 }
        return "HTTP $code $message | ${kindOf(asked)} .${ending(asked)} -> .${ending(sent)} | $hop | range=${range ?: "none"} | unusual characters=$odd | server=${server ?: "?"}"
    }
}
