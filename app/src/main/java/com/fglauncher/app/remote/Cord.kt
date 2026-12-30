package com.fglauncher.app.remote

import java.io.InputStream
import java.net.Socket
import java.security.MessageDigest

/**
 * Uma linha aberta entre a página do celular e a TV (WebSocket). Uma linha só, em vez de um pedido por toque, é o que faz a TV responder junto com o dedo.
 *
 * Quem não leu o código da TV não entra: o endereço da linha leva a mesma chave sorteada da página, só vale dentro da rede da casa e só é aceito quando
 * pedido pela própria página da TV.
 */
internal class Cord private constructor(socket: Socket, private val input: InputStream) {
    private val out = socket.getOutputStream()

    @Synchronized fun send(text: String, kind: Int = 1) {
        val b = text.toByteArray(); require(b.size < 65_536)
        val head = if (b.size < 126) byteArrayOf((0x80 or kind).toByte(), b.size.toByte()) else byteArrayOf((0x80 or kind).toByte(), 126, (b.size shr 8).toByte(), b.size.toByte())
        out.write(head + b); out.flush()
    }

    /** Uma mensagem inteira, vazia quando não é para nós, ou nulo quando a linha caiu. */
    fun read(): String? {
        fun byte(): Int { val b = input.read(); if (b < 0) throw java.io.EOFException(); return b }
        try {
            val first = byte(); val second = byte()
            val masked = second and 0x80 != 0; var size = second and 0x7F
            if (size == 126) size = byte() shl 8 or byte() else if (size == 127) return null
            // O celular só manda comandos curtos e textos digitados; o que passa disto não é a nossa página.
            if (!masked || size > 8_192) return null
            val mask = IntArray(4) { byte() }
            val b = ByteArray(size); var at = 0
            while (at < size) { val n = input.read(b, at, size - at); if (n < 0) return null; at += n }
            for (n in b.indices) b[n] = (b[n].toInt() xor mask[n and 3]).toByte()
            return when (first and 0x0F) { 1 -> String(b); 8 -> null; 9 -> { send(String(b), 10); "" }; else -> "" }
        } catch (_: java.io.IOException) { return null }
    }

    companion object {
        /** Aceita a linha, ou nulo se quem pede não é a página da TV. */
        fun open(socket: Socket, input: InputStream, headers: Map<String, String>): Cord? {
            val out = socket.getOutputStream()
            val key = headers["sec-websocket-key"]
            // Uma página de outro endereço, aberta no mesmo celular, não pode usar esta linha.
            val same = headers["origin"]?.substringAfter("://") == headers["host"]
            if (key == null || !same || !headers["upgrade"].equals("websocket", true)) { out.write("HTTP/1.1 400 No\r\nConnection: close\r\nContent-Length: 0\r\n\r\n".toByteArray()); return null }
            val accept = android.util.Base64.encodeToString(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()), android.util.Base64.NO_WRAP)
            socket.tcpNoDelay = true
            // A página dá sinal de vida a cada cinco segundos; depois de vinte sem nada, ela se foi.
            socket.soTimeout = 20_000
            out.write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n".toByteArray()); out.flush()
            return Cord(socket, input)
        }
    }
}
