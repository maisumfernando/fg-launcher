package com.fglauncher.app.camera

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/** Pergunta a uma câmera se um endereço existe, sem abrir o vídeo. É o que deixa o cadastro automático. */
object Rtsp {
    enum class Answer { OK, WRONG_PASSWORD, NOT_FOUND, UNREACHABLE }

    /**
     * O endereço como a pessoa digitou, pronto para ser usado. Senhas de câmera costumam ter #, @, % ou espaço, que num endereço querem dizer outra coisa:
     * sem isto, a câmera nunca era encontrada, ou o endereço nem abria. O que já está certo não muda.
     */
    fun tidy(url: String): String {
        if (runCatching { java.net.URI(url).host }.getOrNull() != null) return url
        val m = Regex("^(rtsps?)://(?:(.*)@)?([^/:@\\s]+)(?::(\\d+))?(/.*)?$", RegexOption.IGNORE_CASE).find(url.trim()) ?: return url
        val (scheme, who, host, port, path) = m.destructured
        fun enc(v: String) = java.net.URLEncoder.encode(runCatching { java.net.URLDecoder.decode(v.replace("+", "%2B"), "UTF-8") }.getOrDefault(v), "UTF-8").replace("+", "%20")
        val login = if (who.isEmpty()) "" else enc(who.substringBefore(':')) + (if (':' in who) ":" + enc(who.substringAfter(':')) else "") + "@"
        val rest = path.map { c -> if (c.code in 33..126 && c !in "\"<>^`{|}\\#") c.toString() else enc(c.toString()) }.joinToString("")
        return "${scheme.lowercase()}://$login$host" + (if (port.isEmpty()) "" else ":$port") + rest
    }

    suspend fun probe(url: String): Answer = withContext(Dispatchers.IO) {
        val s = runCatching { RtpSession(tidy(url), false, {}, { _, _, _ -> }) }.getOrNull() ?: return@withContext Answer.NOT_FOUND
        runCatching { s.check(); Answer.OK }.getOrElse { e ->
            when { e is RtpSession.Refused && e.code in setOf(401, 403) -> Answer.WRONG_PASSWORD; s.reached -> Answer.NOT_FOUND; else -> Answer.UNREACHABLE }
        }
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
