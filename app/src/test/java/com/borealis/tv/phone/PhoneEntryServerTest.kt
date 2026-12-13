package com.borealis.tv.phone

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.Socket

class PhoneEntryServerTest {
    private val received = mutableListOf<Triple<String, String, String>>()
    private lateinit var server: PhoneEntryServer
    private var port = 0

    @Before fun setUp() {
        server = PhoneEntryServer(onCredentials = { s, u, p -> synchronized(received) { received += Triple(s, u, p) } }, host = { "127.0.0.1" })
        val info = server.start()
        port = info.port
    }

    @After fun tearDown() = server.stop()

    private fun request(raw: String): Pair<Int, String> {
        Socket("127.0.0.1", port).use { s ->
            s.soTimeout = 3000
            s.getOutputStream().apply { write(raw.toByteArray()); flush() }
            val text = s.getInputStream().readBytes().toString(Charsets.UTF_8)
            return text.substringAfter("HTTP/1.1 ").substringBefore(" ").toInt() to text.substringAfter("\r\n\r\n", "")
        }
    }

    private fun post(body: String) = request("POST /xtream HTTP/1.1\r\nHost: x\r\nContent-Type: application/x-www-form-urlencoded\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body")

    private fun form(code: String, srv: String = "http://h:8080", user: String = "u", pass: String = "p") =
        "code=$code&server=${java.net.URLEncoder.encode(srv, "UTF-8")}&user=$user&pass=${java.net.URLEncoder.encode(pass, "UTF-8")}"

    @Test fun getRootServesTheForm() {
        val (status, body) = request("GET / HTTP/1.1\r\nHost: x\r\nConnection: close\r\n\r\n")
        assertEquals(200, status)
        assertTrue(body.contains("Osti IPTV") && body.contains("<form"))
    }

    @Test fun unknownPathIs404() {
        assertEquals(404, request("GET /nope HTTP/1.1\r\nHost: x\r\nConnection: close\r\n\r\n").first)
    }

    @Test fun wrongCodeIs403AndNothingIsDelivered() {
        val wrong = if (server.code.value == "0000") "1111" else "0000"
        assertEquals(403, post(form(wrong)).first)
        assertTrue(received.isEmpty())
    }

    @Test fun bodyOverFourKbIs413() {
        val big = "code=${server.code.value}&server=" + "a".repeat(5000)
        assertEquals(413, post(big).first)
        assertTrue(received.isEmpty())
    }

    @Test fun rightCodeDeliversOnceAndAnswers200() {
        val (status, _) = post(form(server.code.value, "http://my.host:8080", "alice", "p@ss w&rd"))
        assertEquals(200, status)
        assertEquals(listOf(Triple("http://my.host:8080", "alice", "p@ss w&rd")), received)
    }

    @Test fun afterALockTheCodeIsRotatedAndTheOldOneNoLongerWorks() {
        val old = server.code.value
        val wrong = if (old == "0000") "1111" else "0000"
        repeat(5) { post(form(wrong)) }
        assertNotEquals(old, server.code.value)
        assertEquals(429, post(form(server.code.value)).first)
        assertTrue(received.isEmpty())
    }

    @Test fun subtitlesFormDeliversKeyUserAndPasswordWithTheCode() {
        val got = mutableListOf<Triple<String, String, String>>()
        val subs = PhoneEntryServer(onCredentials = { _, _, _ -> }, host = { "127.0.0.1" }, onSubtitles = { k, u, p -> got += Triple(k, u, p) })
        val info = subs.start()
        try {
            fun send(body: String) = Socket("127.0.0.1", info.port).use { sk ->
                sk.soTimeout = 3000
                sk.getOutputStream().apply { write("POST /subs HTTP/1.1\r\nHost: x\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body".toByteArray()); flush() }
                sk.getInputStream().readBytes().toString(Charsets.UTF_8).substringAfter("HTTP/1.1 ").substringBefore(" ").toInt()
            }
            val wrong = if (subs.code.value == "0000") "1111" else "0000"
            assertEquals(403, send("code=$wrong&key=K&user=u&pass=p"))
            assertTrue(got.isEmpty())
            assertEquals(200, send("code=${subs.code.value}&key=K1&user=alice&pass=p%40ss"))
            assertEquals(listOf(Triple("K1", "alice", "p@ss")), got)
        } finally { subs.stop() }
    }
}
