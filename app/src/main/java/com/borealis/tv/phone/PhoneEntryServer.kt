package com.borealis.tv.phone

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.Executors

data class PhoneEntryInfo(val url: String, val code: String, val port: Int)

/**
 * Tiny HTTP server on the local network so the user can type the Xtream login on a phone (no app needed there).
 * Only one form is served. The 4-digit code shown on the TV is required; wrong codes are rate limited by [PhoneEntryGuard]
 * and the code changes whenever a lock happens. Plain HTTP on the LAN, as in IPVIO: use on a home network only.
 * Blocking sockets: start() must be called from a background dispatcher.
 */
class PhoneEntryServer(
    private val onCredentials: (server: String, user: String, pass: String) -> Unit,
    private val guard: PhoneEntryGuard = PhoneEntryGuard(),
    private val host: () -> String = ::lanAddress,
    /** When set, the form served is the one of the online subtitles (OpenSubtitles key, user, password) instead of the Xtream one. */
    private val onSubtitles: ((key: String, user: String, pass: String) -> Unit)? = null,
) {
    private val random = SecureRandom()
    private val _code = MutableStateFlow(newCode())
    val code: StateFlow<String> = _code
    @Volatile private var socket: ServerSocket? = null
    private val pool = Executors.newFixedThreadPool(2)

    init { guard.onLock = { _code.value = newCode() } }

    fun start(): PhoneEntryInfo {
        val ss = (8765..8775).firstNotNullOfOrNull { p -> runCatching { ServerSocket(p) }.getOrNull() }
            ?: throw java.io.IOException("aucun port libre")
        socket = ss
        Thread({
            while (!ss.isClosed) {
                val c = try { ss.accept() } catch (e: Exception) { break }
                pool.execute { runCatching { handle(c) }; runCatching { c.close() } }
            }
        }, "phone-entry").apply { isDaemon = true }.start()
        return PhoneEntryInfo("http://${host()}:${ss.localPort}", _code.value, ss.localPort)
    }

    fun stop() {
        runCatching { socket?.close() }
        pool.shutdownNow()
    }

    private fun handle(c: Socket) {
        c.soTimeout = 3000
        val input = BufferedInputStream(c.getInputStream())
        val requestLine = readLine(input) ?: return
        val (method, path) = requestLine.split(" ").let { it.getOrElse(0) { "" } to it.getOrElse(1) { "" } }
        var length = 0
        while (true) {
            val h = readLine(input) ?: return
            if (h.isEmpty()) break
            if (h.startsWith("content-length:", ignoreCase = true)) length = h.substringAfter(":").trim().toIntOrNull() ?: -1
        }
        val out = c.getOutputStream()
        when {
            method == "GET" && path == "/" -> respond(out, 200, page(null))
            method == "POST" && path == "/xtream" -> {
                if (length < 0 || length > MAX_BODY) {
                    // Read (and drop) a bounded amount first: closing with unread data would reset the connection and lose our answer.
                    if (length > 0) readFully(input, ByteArray(minOf(length, 65_536)))
                    return respond(out, 413, page("Requête trop grande"))
                }
                val body = ByteArray(length).also { readFully(input, it) }.toString(Charsets.UTF_8)
                val f = parseForm(body)
                val ip = c.inetAddress.hostAddress ?: "?"
                when (val r = guard.check(ip, f["code"].orEmpty(), _code.value)) {
                    PhoneEntryGuard.Result.Ok -> {
                        val server = f["server"].orEmpty().trim(); val user = f["user"].orEmpty().trim(); val pass = f["pass"].orEmpty()
                        if (server.isEmpty() || user.isEmpty() || pass.isEmpty()) respond(out, 400, page("Remplis tous les champs"))
                        else { onCredentials(server, user, pass); respond(out, 200, page("Envoyé ✓ Regarde ta télé.")) }
                    }
                    PhoneEntryGuard.Result.Wrong -> respond(out, 403, page("Code incorrect"))
                    is PhoneEntryGuard.Result.Locked -> respond(out, 429, page("Trop d'essais. Réessaie dans ${r.remainingMs / 1000 + 1} s avec le nouveau code."))
                }
            }
            method == "POST" && path == "/subs" && onSubtitles != null -> {
                if (length < 0 || length > MAX_BODY) {
                    if (length > 0) readFully(input, ByteArray(minOf(length, 65_536)))
                    return respond(out, 413, page("Requête trop grande"))
                }
                val f = parseForm(ByteArray(length).also { readFully(input, it) }.toString(Charsets.UTF_8))
                val ip = c.inetAddress.hostAddress ?: "?"
                when (val r = guard.check(ip, f["code"].orEmpty(), _code.value)) {
                    PhoneEntryGuard.Result.Ok -> {
                        val key = f["key"].orEmpty().trim(); val user = f["user"].orEmpty().trim(); val pass = f["pass"].orEmpty()
                        if (key.isEmpty() || user.isEmpty() || pass.isEmpty()) respond(out, 400, page("Remplis tous les champs"))
                        else { onSubtitles.invoke(key, user, pass); respond(out, 200, page("Envoyé ✓ Regarde ta télé.")) }
                    }
                    PhoneEntryGuard.Result.Wrong -> respond(out, 403, page("Code incorrect"))
                    is PhoneEntryGuard.Result.Locked -> respond(out, 429, page("Trop d'essais. Réessaie dans ${r.remainingMs / 1000 + 1} s avec le nouveau code."))
                }
            }
            else -> respond(out, 404, page("Introuvable"))
        }
    }

    private fun respond(out: java.io.OutputStream, status: Int, html: String) {
        val body = html.toByteArray(Charsets.UTF_8)
        val reason = when (status) { 200 -> "OK"; 400 -> "Bad Request"; 403 -> "Forbidden"; 404 -> "Not Found"; 413 -> "Payload Too Large"; 429 -> "Too Many Requests"; else -> "Error" }
        out.write("HTTP/1.1 $status $reason\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.size}\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n".toByteArray())
        out.write(body)
        out.flush()
    }

    private fun page(message: String?) = if (onSubtitles != null) subsPage(message) else xtreamPage(message)

    private fun subsPage(message: String?) = """<!doctype html><html lang="fr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Osti IPTV</title><style>body{font-family:sans-serif;background:#070b1a;color:#f2f6ff;margin:0;padding:24px}h1{color:#3df2b0}
input{display:block;width:100%;box-sizing:border-box;margin:6px 0 16px;padding:14px;border-radius:10px;border:1px solid #3a4a7a;background:#141e3c;color:#fff;font-size:18px}
button{width:100%;padding:16px;border:0;border-radius:12px;background:#3df2b0;color:#070b1a;font-size:19px;font-weight:bold}.m{color:#ffb347;margin-bottom:14px}</style></head>
<body><h1>Osti IPTV</h1><p>Sous-titres en ligne (OpenSubtitles)</p>${if (message != null) "<div class=\"m\">$message</div>" else ""}
<form method="post" action="/subs"><label>Code affiché sur la télé</label><input name="code" inputmode="numeric" maxlength="4" autocomplete="off">
<label>Clé API</label><input name="key" autocapitalize="none" autocomplete="off">
<label>Identifiant</label><input name="user" autocapitalize="none" autocomplete="off">
<label>Mot de passe</label><input name="pass" type="password" autocomplete="off"><button type="submit">Envoyer à la télé</button></form></body></html>"""

    private fun xtreamPage(message: String?) = """<!doctype html><html lang="fr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Osti IPTV</title><style>body{font-family:sans-serif;background:#070b1a;color:#f2f6ff;margin:0;padding:24px}h1{color:#3df2b0}
input{display:block;width:100%;box-sizing:border-box;margin:6px 0 16px;padding:14px;border-radius:10px;border:1px solid #3a4a7a;background:#141e3c;color:#fff;font-size:18px}
button{width:100%;padding:16px;border:0;border-radius:12px;background:#3df2b0;color:#070b1a;font-size:19px;font-weight:bold}.m{color:#ffb347;margin-bottom:14px}</style></head>
<body><h1>Osti IPTV</h1>${if (message != null) "<div class=\"m\">$message</div>" else ""}
<form method="post" action="/xtream"><label>Code affiché sur la télé</label><input name="code" inputmode="numeric" maxlength="4" autocomplete="off">
<label>Serveur</label><input name="server" placeholder="http://exemple.com:8080" autocapitalize="none" autocomplete="off">
<label>Nom d'utilisateur</label><input name="user" autocapitalize="none" autocomplete="off">
<label>Mot de passe</label><input name="pass" type="password" autocomplete="off"><button type="submit">Envoyer à la télé</button></form></body></html>"""

    private fun newCode() = "%04d".format(random.nextInt(10_000))

    private companion object {
        const val MAX_BODY = 4096

        fun readLine(i: InputStream): String? {
            val sb = StringBuilder()
            while (sb.length < 8192) {
                val b = i.read()
                if (b < 0) return if (sb.isEmpty()) null else sb.toString()
                if (b == '\n'.code) return sb.toString().trimEnd('\r')
                sb.append(b.toChar())
            }
            return null
        }

        fun readFully(i: InputStream, buf: ByteArray) {
            var off = 0
            while (off < buf.size) { val n = i.read(buf, off, buf.size - off); if (n < 0) break; off += n }
        }

        fun parseForm(body: String): Map<String, String> = body.split("&").mapNotNull { kv ->
            val i = kv.indexOf('=')
            if (i < 0) null else runCatching { URLDecoder.decode(kv.substring(0, i), "UTF-8") to URLDecoder.decode(kv.substring(i + 1), "UTF-8") }.getOrNull()
        }.toMap()

        fun lanAddress(): String = runCatching {
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress }?.hostAddress
        }.getOrNull() ?: "127.0.0.1"
    }
}
