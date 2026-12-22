package com.fglauncher.app.camera

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import java.util.Base64

/**
 * Uma conversa RTSP com uma câmera, só para a imagem. Existe para as câmeras que o reprodutor comum recusa: as que não
 * dizem na apresentação como o vídeo foi codificado, as que fecham a conexão depois de pedir a senha e as que só falam UDP.
 * Não depende do Android, para poder ser testada fora dele.
 * @param onUnit um quadro inteiro, com os separadores que o decodificador espera, e se ele pode ser o primeiro.
 */
class RtpSession(private val url: String, private val udp: Boolean, private val onVideo: (h265: Boolean) -> Unit, private val onUnit: (data: ByteArray, key: Boolean, timeUs: Long) -> Unit) {
    class Refused(val code: Int) : IOException("RTSP $code")

    @Volatile private var closed = false
    private var socket: Socket? = null
    private var input: BufferedInputStream? = null
    private var ears: Pair<DatagramSocket, DatagramSocket>? = null
    private var seq = 0
    private var challenge: String? = null
    @Volatile private var session = ""
    /** O endereço que a própria câmera usa para se referir à transmissão. */
    @Volatile private var base = ""

    private val address = URI(url)
    private val port = if (address.port > 0) address.port else 554
    private val clean = "rtsp://${address.host}:$port" + (address.rawPath ?: "/") + (address.rawQuery?.let { "?$it" } ?: "")
    private val login = (address.rawUserInfo ?: "").split(':', limit = 2).map { runCatching { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }.getOrDefault(it) }

    private class Reply(val code: Int, val headers: Map<String, List<String>>, val body: String) { fun first(n: String) = headers[n]?.firstOrNull() }

    fun close() { closed = true; runCatching { socket?.close() }; ears?.let { runCatching { it.first.close() }; runCatching { it.second.close() } } }

    /**
     * Encerra avisando a câmera. As baratas aceitam uma ou duas pessoas por vez, e a vaga de quem some sem avisar fica presa
     * por até um minuto. Fala pela rede: não pode ser chamado da linha da tela.
     */
    fun leave() {
        // O aviso vai antes de tudo: marcada como encerrada, a linha que lê as imagens fecharia a conexão na frente dele.
        if (!closed && session.isNotEmpty()) runCatching { send("TEARDOWN", base.ifEmpty { clean }); Thread.sleep(60) }
        close()
    }

    /** Fica aqui até a câmera parar, dar erro ou [close] ser chamado. Se o erro foi daqui, a câmera fica sabendo que a vaga está livre. */
    fun run() {
        try {
            connect()
            runCatching { ask("OPTIONS", clean) }.onFailure { connect() }
            val about = ask("DESCRIBE", clean, "Accept: application/sdp")
            base = (about.first("content-base") ?: about.first("content-location") ?: clean).trimEnd('/')
            val sdp = Sdp.read(about.body) ?: throw IOException("A câmera não oferece vídeo.")
            onVideo(sdp.h265)
            val track = when { sdp.control.startsWith("rtsp://", true) -> sdp.control; sdp.control.isEmpty() || sdp.control == "*" -> base; else -> "$base/${sdp.control}" }
            var transport = "RTP/AVP/TCP;unicast;interleaved=0-1"
            if (udp) { val e = pair(); ears = e; transport = "RTP/AVP;unicast;client_port=${e.first.localPort}-${e.second.localPort}" }
            val set = ask("SETUP", track, "Transport: $transport")
            session = set.first("session").orEmpty().substringBefore(';').trim()
            val back = Regex("""server_port=(\d+)-(\d+)""").find(set.first("transport").orEmpty())?.groupValues?.drop(1)?.map { it.toInt() }
            ask("PLAY", base, "Range: npt=0.000-")
            val parts = Units(sdp, onUnit)
            sdp.headers.takeIf { it.isNotEmpty() }?.let { parts.known(it) }
            if (udp) listen(parts, back) else interleaved(parts)
        } finally { leave() }
    }

    /** Já houve resposta deste endereço de rede, mesmo que tenha sido uma recusa. */
    @Volatile var reached = false
        private set

    /** Só pergunta se o vídeo existe e se o login vale, sem abrir a imagem. */
    fun check() { try { connect(); runCatching { ask("OPTIONS", clean) }.onFailure { connect() }; ask("DESCRIBE", clean, "Accept: application/sdp") } finally { close() } }

    private fun connect() {
        runCatching { socket?.close() }
        val s = Socket(); socket = s
        s.connect(InetSocketAddress(address.host, port), 3_000); s.soTimeout = 7_000; s.tcpNoDelay = true
        reached = true
        input = BufferedInputStream(s.getInputStream(), 64 * 1024)
        if (closed) throw EOFException("Encerrada antes de abrir.")
    }

    private fun ask(method: String, uri: String, vararg more: String): Reply {
        repeat(3) { round ->
            val r = try { send(method, uri, *more); reply() } catch (e: IOException) { if (round < 2 && session.isEmpty() && !closed) { connect(); return@repeat } else throw e }
            if (r.code == 401 && login[0].isNotEmpty() && round < 2) {
                val asked = r.headers["www-authenticate"].orEmpty()
                val fresh = asked.firstOrNull { it.startsWith("Digest", true) } ?: asked.firstOrNull() ?: "Basic"
                if (fresh == challenge) throw Refused(401)
                challenge = fresh
                return@repeat
            }
            if (r.code !in 200..299) throw Refused(r.code)
            return r
        }
        throw Refused(401)
    }

    @Synchronized
    private fun send(method: String, uri: String, vararg more: String) {
        val text = buildString {
            append("$method $uri RTSP/1.0\r\nCSeq: ${++seq}\r\nUser-Agent: FGLauncher\r\n")
            challenge?.let { c -> append("Authorization: ").append(if (c.startsWith("Digest", true)) Rtsp.digest(c, login[0], login.getOrElse(1) { "" }, method, uri) else "Basic " + Base64.getEncoder().encodeToString("${login[0]}:${login.getOrElse(1) { "" }}".toByteArray())).append("\r\n") }
            if (session.isNotEmpty()) append("Session: $session\r\n")
            more.forEach { append(it).append("\r\n") }
            append("\r\n")
        }
        socket!!.getOutputStream().apply { write(text.toByteArray()); flush() }
    }

    private fun byte(): Int { val b = input!!.read(); if (b < 0) throw EOFException("A câmera encerrou."); return b }
    private fun line(first: Int = byte()): String { val b = StringBuilder(); var c = first; while (c != '\n'.code) { if (c != '\r'.code) b.append(c.toChar()); c = byte() }; return b.toString() }
    private fun exact(n: Int): ByteArray = ByteArray(n).also { var at = 0; while (at < n) { val k = input!!.read(it, at, n - at); if (k < 0) throw EOFException("A câmera encerrou."); at += k } }

    private fun reply(start: Int? = null): Reply {
        var first = start ?: byte()
        // Pacotes de vídeo podem chegar no meio da conversa.
        while (first == '$'.code) { byte(); exact(byte() shl 8 or byte()); first = byte() }
        var head = line(first)
        while (!head.startsWith("RTSP/")) head = line()
        val headers = HashMap<String, MutableList<String>>()
        while (true) { val l = line(); if (l.isEmpty()) break; headers.getOrPut(l.substringBefore(':').trim().lowercase()) { mutableListOf() }.add(l.substringAfter(':').trim()) }
        val size = headers["content-length"]?.firstOrNull()?.trim()?.toIntOrNull() ?: 0
        return Reply(head.split(' ').getOrNull(1)?.toIntOrNull() ?: 0, headers, if (size in 1..1_000_000) String(exact(size)) else "")
    }

    private var alive = System.currentTimeMillis()
    private fun breathe() { val now = System.currentTimeMillis(); if (now - alive > 22_000) { alive = now; runCatching { send("OPTIONS", clean) } } }

    private fun interleaved(parts: Units) {
        while (!closed) {
            breathe()
            val b = byte()
            if (b != '$'.code) { if (b == 'R'.code) reply(b); continue }
            val channel = byte(); val data = exact(byte() shl 8 or byte())
            if (channel == 0) parts.packet(data, data.size)
        }
    }

    private fun pair(): Pair<DatagramSocket, DatagramSocket> {
        repeat(30) { val a = DatagramSocket(0); if (a.localPort % 2 == 0) runCatching { return a to DatagramSocket(a.localPort + 1) }; a.close() }
        return DatagramSocket(0) to DatagramSocket(0)
    }

    private fun listen(parts: Units, back: List<Int>?) {
        val e = ears!!.first
        runCatching { e.receiveBufferSize = 2 shl 20 }
        e.soTimeout = 1_500
        // Um pacote de saída abre o caminho de volta em roteadores e redes de convidados.
        fun knock() { back?.let { runCatching { e.send(DatagramPacket(byteArrayOf(0x80.toByte(), 0x60, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0), 12, InetSocketAddress(address.host, it[0]))); ears!!.second.send(DatagramPacket(byteArrayOf(0x80.toByte(), 0xC9.toByte(), 0, 1, 0, 0, 0, 0), 8, InetSocketAddress(address.host, it.getOrElse(1) { _ -> it[0] + 1 }))) } } }
        knock()
        val p = DatagramPacket(ByteArray(65_536), 65_536)
        var quiet = 0
        while (!closed) {
            breathe()
            try { p.length = p.data.size; e.receive(p); quiet = 0; parts.packet(p.data, p.length) } catch (_: SocketTimeoutException) { knock(); if (++quiet > 4) throw IOException("A câmera não mandou imagem por UDP.") }
        }
    }
}

/** O que interessa da apresentação da câmera. [headers] pode vir vazio: aí o próprio vídeo traz o que falta. */
class Sdp(val h265: Boolean, val control: String, val headers: List<ByteArray>) {
    companion object {
        fun read(text: String): Sdp? {
            val lines = text.lines().map { it.trim() }
            val from = lines.indexOfFirst { it.startsWith("m=video") }
            if (from < 0) return null
            val mine = lines.drop(from + 1).takeWhile { !it.startsWith("m=") }
            val map = mine.firstOrNull { it.startsWith("a=rtpmap:") }.orEmpty()
            val format = mine.firstOrNull { it.startsWith("a=fmtp:") }.orEmpty()
            fun decode(v: String?) = v?.split(',')?.mapNotNull { runCatching { Base64.getDecoder().decode(it.trim()) }.getOrNull()?.takeIf { b -> b.isNotEmpty() } }.orEmpty()
            fun field(n: String) = Regex("""\b$n=([^;\s]+)""").find(format)?.groupValues?.get(1)
            val h265 = map.contains("H265", true) || map.contains("HEVC", true)
            return Sdp(h265, mine.firstOrNull { it.startsWith("a=control:") }?.substringAfter("a=control:")?.trim().orEmpty(), if (h265) decode(field("sprop-vps")) + decode(field("sprop-sps")) + decode(field("sprop-pps")) else decode(field("sprop-parameter-sets")))
        }
    }
}

/** Junta os pacotes de rede em quadros. Se faltar um pedaço, o quadro é descartado e a imagem recomeça do próximo inteiro. */
class Units(private val sdp: Sdp, private val onUnit: (ByteArray, Boolean, Long) -> Unit) {
    private val whole = ByteArrayOutputStream(256 * 1024)
    private val heads = LinkedHashMap<Int, ByteArray>()
    private var stamp = -1L
    private var next = -1
    private var hurt = false
    private var key = false
    private var piece = false
    private var ready = false
    private var clock = 0L
    private var lastStamp = -1L

    private fun kind(b: Byte) = if (sdp.h265) b.toInt() shr 1 and 0x3F else b.toInt() and 0x1F
    private fun isHead(k: Int) = if (sdp.h265) k in 32..34 else k == 7 || k == 8
    private fun isKey(k: Int) = if (sdp.h265) k in 16..21 else k == 5

    fun known(l: List<ByteArray>) = l.forEach { heads[kind(it[0])] = it }

    fun packet(d: ByteArray, size: Int) {
        if (size < 13 || d[0].toInt() shr 6 and 3 != 2) return
        val seq = (d[2].toInt() and 255 shl 8) or (d[3].toInt() and 255)
        val ts = (d[4].toLong() and 255 shl 24) or (d[5].toLong() and 255 shl 16) or (d[6].toLong() and 255 shl 8) or (d[7].toLong() and 255)
        val mark = d[1].toInt() and 0x80 != 0
        var at = 12 + (d[0].toInt() and 15) * 4
        if (d[0].toInt() and 0x10 != 0 && at + 4 <= size) at += 4 + ((d[at + 2].toInt() and 255 shl 8) or (d[at + 3].toInt() and 255)) * 4
        val end = if (d[0].toInt() and 0x20 != 0) size - (d[size - 1].toInt() and 255) else size
        if (at >= end) return
        // O pacote perdido pode ser do quadro que terminava ou do que começa: nenhum dos dois é confiável.
        val lost = next >= 0 && seq != next
        next = seq + 1 and 0xFFFF
        if (lost) hurt = true
        if (stamp >= 0 && ts != stamp) { flush(); hurt = lost }
        stamp = ts
        val k = kind(d[at])
        when {
            !sdp.h265 && k == 28 && end - at > 2 -> { val h = d[at + 1].toInt(); if (h and 0x80 != 0) begin((d[at].toInt() and 0xE0 or (h and 0x1F)).toByte()) else if (!piece) hurt = true; whole.write(d, at + 2, end - at - 2); if (h and 0x40 != 0) piece = false }
            sdp.h265 && k == 49 && end - at > 3 -> { val h = d[at + 2].toInt(); if (h and 0x80 != 0) begin((d[at].toInt() and 0x81 or (h and 0x3F shl 1)).toByte(), d[at + 1]) else if (!piece) hurt = true; whole.write(d, at + 3, end - at - 3); if (h and 0x40 != 0) piece = false }
            k == (if (sdp.h265) 48 else 24) -> { var p = at + if (sdp.h265) 2 else 1; while (p + 2 < end) { val n = (d[p].toInt() and 255 shl 8) or (d[p + 1].toInt() and 255); p += 2; if (n == 0 || p + n > end) break; one(d, p, n); p += n } }
            else -> one(d, at, end - at)
        }
        if (mark) flush()
    }

    private fun begin(vararg head: Byte) { piece = true; whole.write(START); whole.write(head); if (isKey(kind(head[0]))) key = true }

    private fun one(d: ByteArray, at: Int, n: Int) {
        val k = kind(d[at])
        if (isHead(k)) heads[k] = d.copyOfRange(at, at + n)
        else { whole.write(START); whole.write(d, at, n); if (isKey(k)) key = true }
    }

    private fun flush() {
        val data = whole.toByteArray(); val good = !hurt && !piece
        whole.reset()
        val full = key
        key = false; piece = false; hurt = false
        if (lastStamp >= 0 && stamp >= 0) clock += (stamp - lastStamp and 0xFFFFFFFFL).takeIf { it < 900_000 } ?: 3_000
        lastStamp = stamp
        if (data.isEmpty()) return
        if (!good) { ready = false; return }
        val enough = heads.size >= if (sdp.h265) 3 else 2
        if (full && enough) ready = true
        if (!ready) return
        // Cada quadro inteiro leva os cabeçalhos junto: assim o decodificador pode entrar em qualquer um deles.
        onUnit(if (full) ByteArrayOutputStream(data.size + 256).apply { heads.toSortedMap().values.forEach { write(START); write(it) }; write(data) }.toByteArray() else data, full, clock * 1_000_000 / 90_000)
    }

    private companion object { val START = byteArrayOf(0, 0, 0, 1) }
}
