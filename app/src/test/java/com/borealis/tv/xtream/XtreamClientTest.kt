package com.borealis.tv.xtream

import com.borealis.tv.model.Account
import com.borealis.tv.model.Kind
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class XtreamClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: XtreamClient

    @Before fun setUp() {
        server = MockWebServer().also { it.start() }
        client = XtreamClient(OkHttpClient.Builder().connectTimeout(2, TimeUnit.SECONDS).readTimeout(2, TimeUnit.SECONDS).build())
    }
    @After fun tearDown() { runCatching { server.shutdown() } }

    private fun base() = server.url("/").toString().trimEnd('/')

    @Test fun normalizeServerAddsSchemeAndStripsTail() {
        assertEquals("http://my.host:8080", XtreamClient.normalizeServer("my.host:8080/"))
        assertEquals("http://a.b", XtreamClient.normalizeServer("http://a.b/player_api.php"))
        assertEquals("https://a.b", XtreamClient.normalizeServer("  https://a.b/  "))
    }

    @Test fun loginOkReturnsNormalizedServer() {
        server.enqueue(MockResponse().setBody("""{"user_info":{"auth":1,"status":"Active","exp_date":null}}"""))
        val r = client.login(base() + "/", "u", "p")
        assertEquals(LoginResult.Ok(base()), r)
        assertTrue(server.takeRequest().path!!.startsWith("/player_api.php?username=u&password=p"))
    }

    @Test fun loginAcceptsAuthAsString() {
        server.enqueue(MockResponse().setBody("""{"user_info":{"auth":"1","status":"Active"}}"""))
        assertTrue(client.login(base(), "u", "p") is LoginResult.Ok)
    }

    @Test fun loginMapsAuthZeroToBadCredentials() {
        server.enqueue(MockResponse().setBody("""{"user_info":{"auth":0}}"""))
        assertEquals(LoginResult.BadCredentials, client.login(base(), "u", "p"))
    }

    @Test fun loginMapsExpiredStatus() {
        server.enqueue(MockResponse().setBody("""{"user_info":{"auth":1,"status":"Expired"}}"""))
        assertEquals(LoginResult.Expired, client.login(base(), "u", "p"))
    }

    @Test fun loginMapsPastExpDateToExpired() {
        server.enqueue(MockResponse().setBody("""{"user_info":{"auth":1,"status":"Active","exp_date":"1000"}}"""))
        assertEquals(LoginResult.Expired, client.login(base(), "u", "p"))
    }

    @Test fun loginMapsConnectionRefusedToUnreachable() {
        val url = base()
        server.shutdown()
        assertTrue(client.login(url, "u", "p") is LoginResult.Unreachable)
    }

    @Test fun loginMapsHtmlBodyToNotXtream() {
        server.enqueue(MockResponse().setBody("<html><body>Welcome</body></html>"))
        assertEquals(LoginResult.NotXtream, client.login(base(), "u", "p"))
    }

    @Test fun loginMapsHttpErrorToNotXtream() {
        server.enqueue(MockResponse().setResponseCode(404).setBody("nope"))
        assertEquals(LoginResult.NotXtream, client.login(base(), "u", "p"))
    }

    @Test fun vodPlotIsCleanedAndMissingOneIsNull() {
        server.enqueue(MockResponse().setBody("""{"info":{"plot":"<p>Un <b>film</b> &amp; plus</p>"},"movie_data":{}}"""))
        val a = Account(1, "x", base(), "u")
        assertEquals("Un film & plus", client.vodPlot(a, "p", 5))
        server.enqueue(MockResponse().setBody("""{"info":{},"movie_data":{}}"""))
        assertEquals(null, client.vodPlot(a, "p", 5))
        server.enqueue(MockResponse().setResponseCode(500))
        assertEquals(null, client.vodPlot(a, "p", 5))
    }

    private val acct = Account(1, "x", "http://h", "u")

    @Test fun streamUrls() {
        assertEquals("http://h/live/u/p/7.ts", client.streamUrl(acct, "p", Kind.LIVE, 7, "ts"))
        assertEquals("http://h/live/u/p/7.m3u8", client.streamUrl(acct, "p", Kind.LIVE, 7, "m3u8"))
        assertEquals("http://h/movie/u/p/7.mkv", client.streamUrl(acct, "p", Kind.MOVIE, 7, "mkv"))
        assertEquals("http://h/series/u/p/7.mp4", client.streamUrl(acct, "p", Kind.SERIES, 7, "mp4"))
    }

    @Test fun downloadToWritesBodyAndFailsOnTruncatedBody() {
        val body = "[" + (1..2000).joinToString(",") { """{"stream_id":$it}""" } + "]"
        server.enqueue(MockResponse().setBody(body))
        val f = kotlin.io.path.createTempFile().toFile()
        client.downloadTo(f, Account(1, "x", base(), "u"), "p", "get_live_streams")
        assertEquals(body, f.readText())

        server.enqueue(MockResponse().setBody(body).setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY))
        var failed = false
        try { client.downloadTo(f, Account(1, "x", base(), "u"), "p", "get_live_streams") } catch (e: java.io.IOException) { failed = true }
        assertTrue(failed)
        // A failed download must not leave a half file in place of the old good one
        assertEquals(body, f.readText())
    }
}
