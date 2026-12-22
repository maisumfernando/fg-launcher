package com.fglauncher.app.camera

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest

/** Pergunta a uma câmera se um endereço existe, sem abrir o vídeo. É o que deixa o cadastro automático. */
object Rtsp {
    enum class Answer { OK, WRONG_PASSWORD, NOT_FOUND, UNREACHABLE }

    suspend fun probe(url: String): Answer = withContext(Dispatchers.IO) {
        runCatching {
            val u = URI(url)
            val port = if (u.port > 0) u.port else 554
            Socket().use { s ->
                s.connect(InetSocketAddress(u.host, port), 2_500)
                s.soTimeout = 4_000
                val clean = "rtsp://${u.host}:$port" + (u.rawPath ?: "/") + (u.rawQuery?.let { "?$it" } ?: "")
                val input = BufferedInputStream(s.getInputStream())
                val (user, pass) = (u.rawUserInfo ?: "").split(':', limit = 2).let { dec(it[0]) to dec(it.getOrElse(1) { "" }) }
                fun ask(seq: Int, auth: String?): Pair<Int, Map<String, List<String>>> {
                    val text = buildString { append("DESCRIBE $clean RTSP/1.0\r\nCSeq: $seq\r\nAccept: application/sdp\r\nUser-Agent: FGLauncher\r\n"); if (auth != null) append("Authorization: $auth\r\n"); append("\r\n") }
                    s.getOutputStream().apply { write(text.toByteArray()); flush() }
                    return response(input)
                }
                var (code, headers) = ask(1, null)
                if (code == 401 && user.isNotEmpty()) {
                    val asked = headers["www-authenticate"].orEmpty()
                    val auth = asked.firstOrNull { it.startsWith("Digest", true) }?.let { digest(it, user, pass, "DESCRIBE", clean) } ?: ("Basic " + java.util.Base64.getEncoder().encodeToString("$user:$pass".toByteArray()))
                    code = ask(2, auth).first
                }
                when (code) { 200 -> Answer.OK; 401, 403 -> Answer.WRONG_PASSWORD; else -> Answer.NOT_FOUND }
            }
        }.getOrDefault(Answer.UNREACHABLE)
    }

    private fun dec(v: String) = runCatching { URLDecoder.decode(v.replace("+", "%2B"), "UTF-8") }.getOrDefault(v)

    private fun response(input: BufferedInputStream): Pair<Int, Map<String, List<String>>> {
        fun line(): String { val b = StringBuilder(); while (true) { val c = input.read(); if (c < 0 || c == '\n'.code) break; if (c != '\r'.code) b.append(c.toChar()) }; return b.toString() }
        val code = line().split(' ').getOrNull(1)?.toIntOrNull() ?: 0
        val headers = HashMap<String, MutableList<String>>()
        while (true) { val l = line(); if (l.isEmpty()) break; headers.getOrPut(l.substringBefore(':').trim().lowercase()) { mutableListOf() }.add(l.substringAfter(':').trim()) }
        val size = headers["content-length"]?.firstOrNull()?.toIntOrNull() ?: 0
        repeat(size.coerceAtMost(65_536)) { input.read() }
        return code to headers
    }

    fun digest(challenge: String, user: String, pass: String, method: String, uri: String): String {
        fun v(name: String) = Regex("""\b$name="?([^",]+)"?""").find(challenge)?.groupValues?.get(1)
        fun md5(t: String) = MessageDigest.getInstance("MD5").digest(t.toByteArray()).joinToString("") { "%02x".format(it) }
        val realm = v("realm").orEmpty()
        val nonce = v("nonce").orEmpty()
        val a1 = md5("$user:$realm:$pass")
        val a2 = md5("$method:$uri")
        val qop = v("qop")
        return if (qop != null) {
            val cnonce = "f9a1c0de"
            val r = md5("$a1:$nonce:00000001:$cnonce:auth:$a2")
            """Digest username="$user", realm="$realm", nonce="$nonce", uri="$uri", qop=auth, nc=00000001, cnonce="$cnonce", response="$r""""
        } else """Digest username="$user", realm="$realm", nonce="$nonce", uri="$uri", response="${md5("$a1:$nonce:$a2")}""""
    }
}
