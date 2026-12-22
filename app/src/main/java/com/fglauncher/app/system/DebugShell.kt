package com.fglauncher.app.system

import com.fglauncher.app.core.k
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateCrtKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

/**
 * O launcher conversa com o serviço de depuração da própria TV, o mesmo que o computador usa. Nada sai do aparelho: a
 * conexão vai só para 127.0.0.1. Na primeira vez o Android mostra na tela o pedido "Permitir depuração?", e só a pessoa,
 * com o controle na mão, pode aceitar. Sem a depuração ligada nas opções do desenvolvedor, esta classe não faz nada.
 */
class DebugShell(private val keyFile: File, private val deviceName: String = "FG Launcher") {
    sealed class State {
        data object Off : State()
        data object WaitingApproval : State()
        data object Ready : State()
        data class Failed(val reason: String) : State()
    }

    private val lock = Mutex()
    private var socket: Socket? = null
    private var input: DataInputStream? = null
    private var nextId = 1

    val connected: Boolean get() = socket?.isConnected == true && socket?.isClosed == false

    @Volatile private var refused = false

    /** A janela do pedido fechou sem um sim. O Android não avisa a recusa: sem isto, a espera iria até o fim do prazo. */
    fun giveUp() { refused = true; close() }

    /** Tenta a conexão. [onWaiting] avisa que o pedido de autorização está na tela. */
    suspend fun connect(port: Int, waitForApproval: Boolean, onWaiting: () -> Unit = {}): State = lock.withLock {
        withContext(Dispatchers.IO) {
            if (connected) return@withContext State.Ready
            refused = false
            runCatching { handshake(port, waitForApproval, onWaiting) }.getOrElse { e ->
                close()
                if (refused) return@getOrElse State.WaitingApproval
                when (e) {
                    is NotApproved -> State.WaitingApproval
                    is java.net.ConnectException -> State.Off
                    is SocketTimeoutException -> State.Failed(k("A TV não respondeu a tempo."))
                    else -> State.Failed(e.message ?: e.javaClass.simpleName)
                }
            }
        }
    }

    suspend fun run(command: String): String = lock.withLock {
        withContext(Dispatchers.IO) {
            try {
                execute(command)
            } catch (e: IOException) {
                close()
                throw e
            }
        }
    }

    fun close() {
        runCatching { socket?.close() }
        socket = null
        input = null
    }

    private fun handshake(port: Int, waitForApproval: Boolean, onWaiting: () -> Unit): State {
        val s = Socket().apply { tcpNoDelay = true; connect(InetSocketAddress("127.0.0.1", port), 2_500); soTimeout = 6_000 }
        socket = s
        input = DataInputStream(s.getInputStream().buffered())
        send(CNXN, VERSION, MAX_DATA, "host::features=cmd\u0000".toByteArray())
        var signed = false
        while (true) {
            val m = receive()
            when (m.command) {
                CNXN -> { s.soTimeout = 45_000; return State.Ready }
                AUTH -> if (!signed) {
                    signed = true
                    send(AUTH, 2, 0, keys.sign(m.data))
                } else {
                    // A assinatura não é conhecida: apresenta a chave pública, e o Android pergunta à pessoa.
                    if (!waitForApproval) throw NotApproved()
                    onWaiting()
                    send(AUTH, 3, 0, keys.publicKey(deviceName))
                    s.soTimeout = 90_000
                }
                STLS -> throw IOException(k("Esta TV está só com a depuração por Wi-Fi. Ligue também a depuração USB."))
                else -> throw IOException(k("Resposta inesperada do serviço de depuração."))
            }
        }
    }

    private fun execute(command: String): String {
        check(connected) { "Sem conexão" }
        val id = nextId++
        send(OPEN, id, 0, "shell:$command\u0000".toByteArray())
        val out = ByteArrayOutputStream()
        var remote = 0
        while (true) {
            val m = receive()
            if (m.arg1 != id) continue
            when (m.command) {
                OKAY -> remote = m.arg0
                WRTE -> { out.write(m.data); send(OKAY, id, m.arg0, EMPTY) }
                CLSE -> { send(CLSE, id, if (remote != 0) remote else m.arg0, EMPTY); return out.toString("UTF-8").replace("\r\n", "\n").trimEnd() }
            }
        }
    }

    private class NotApproved : IOException()
    class Message(val command: Int, val arg0: Int, val arg1: Int, val data: ByteArray)

    private fun send(command: Int, arg0: Int, arg1: Int, data: ByteArray) {
        val out = socket?.getOutputStream() ?: throw IOException("Sem conexão")
        out.write(encode(command, arg0, arg1, data))
        out.flush()
    }

    private fun receive(): Message {
        val stream = input ?: throw EOFException()
        val header = ByteArray(24)
        stream.readFully(header)
        val b = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val command = b.int; val arg0 = b.int; val arg1 = b.int; val size = b.int
        if (size !in 0..MAX_DATA) throw IOException("Mensagem grande demais")
        val data = ByteArray(size)
        stream.readFully(data)
        return Message(command, arg0, arg1, data)
    }

    private val keys by lazy { DebugKeys.load(keyFile) }

    companion object {
        const val CNXN = 0x4e584e43
        const val AUTH = 0x48545541
        const val OPEN = 0x4e45504f
        const val OKAY = 0x59414b4f
        const val CLSE = 0x45534c43
        const val WRTE = 0x45545257
        const val STLS = 0x534c5453
        private const val VERSION = 0x01000000
        private const val MAX_DATA = 256 * 1024
        private val EMPTY = ByteArray(0)

        fun encode(command: Int, arg0: Int, arg1: Int, data: ByteArray): ByteArray {
            val b = ByteBuffer.allocate(24 + data.size).order(ByteOrder.LITTLE_ENDIAN)
            b.putInt(command).putInt(arg0).putInt(arg1).putInt(data.size)
            b.putInt(data.sumOf { it.toInt() and 0xFF })
            b.putInt(command.inv())
            b.put(data)
            return b.array()
        }
    }
}

/** O par de chaves que identifica o launcher para o Android. Fica na área privada do aplicativo. */
class DebugKeys(private val private: RSAPrivateCrtKey) {
    /** Assina o desafio de 20 bytes, já no formato de um SHA-1. */
    fun sign(token: ByteArray): ByteArray {
        val size = (private.modulus.bitLength() + 7) / 8
        val block = ByteArray(size) { 0xFF.toByte() }
        block[0] = 0
        block[1] = 1
        val tail = DIGEST_INFO + token
        block[size - tail.size - 1] = 0
        tail.copyInto(block, size - tail.size)
        return fixed(BigInteger(1, block).modPow(private.privateExponent, private.modulus), size)
    }

    /** O formato de chave pública do Android: módulo e constantes de Montgomery em palavras de 32 bits. */
    fun publicKey(name: String): ByteArray {
        val n = private.modulus
        val words = SIZE / 32
        val r32 = BigInteger.ONE.shiftLeft(32)
        val b = ByteBuffer.allocate(4 * 3 + SIZE / 8 * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(words)
        b.putInt((r32 - n.modInverse(r32)).toInt())
        b.put(fixed(n, SIZE / 8).reversedArray())
        b.put(fixed(BigInteger.ONE.shiftLeft(SIZE * 2).mod(n), SIZE / 8).reversedArray())
        b.putInt(private.publicExponent.toInt())
        return (Base64.getEncoder().encodeToString(b.array()) + " " + name.replace(' ', '-') + "\u0000").toByteArray()
    }

    companion object {
        private const val SIZE = 2048
        private val DIGEST_INFO = intArrayOf(0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14).map { it.toByte() }.toByteArray()

        private fun fixed(v: BigInteger, size: Int): ByteArray {
            val raw = v.toByteArray()
            val out = ByteArray(size)
            for (i in raw.indices) { val at = size - raw.size + i; if (at >= 0) out[at] = raw[i] }
            return out
        }

        fun generate(): DebugKeys = DebugKeys(KeyPairGenerator.getInstance("RSA").apply { initialize(SIZE) }.generateKeyPair().private as RSAPrivateCrtKey)

        fun load(file: File): DebugKeys {
            if (file.exists()) runCatching {
                return DebugKeys(KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(file.readBytes())) as RSAPrivateCrtKey)
            }
            return generate().also { file.writeBytes(it.private.encoded) }
        }
    }
}
