package com.fglauncher.app.core

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Inet6Address
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

/** O servidor respondeu, e a resposta foi não. */
class Refused(val code: Int, url: String) : IOException("$code em $url")

/** Rede sem cerimônia: GET com tempo limite, sempre fora da tela principal. */
object Http {
    const val AGENT = "FGLauncher/1.8 (https://github.com/maisumfernando/fg-launcher)"

    /** Só nos testes: manda um site para outro endereço, para ver o que acontece quando ele não responde. */
    internal var lost: (String) -> String? = { null }
        set(v) { field = v; client.connectionPool.evictAll() }

    /**
     * O mesmo cliente para tudo: as conexões abertas são reaproveitadas, e a segunda pergunta a um site já não paga a apresentação.
     * Primeiro os endereços IPv4. Em muitas casas o IPv6 existe só pela metade: o endereço aparece, ninguém responde nele, e cada
     * tentativa gastava o tempo limite inteiro antes de passar para o seguinte.
     */
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).writeTimeout(12, TimeUnit.SECONDS)
            // Uma tela de miniaturas do mesmo site chega mais depressa com oito pedidos de cada vez, em vez de cinco.
            .dispatcher(okhttp3.Dispatcher().apply { maxRequestsPerHost = 8 })
            .dns(object : Dns { override fun lookup(hostname: String): List<InetAddress> = lost(hostname)?.let { listOf(InetAddress.getByName(it)) } ?: Dns.SYSTEM.lookup(hostname).sortedBy { it is Inet6Address } })
            .addInterceptor { c -> c.proceed(if (c.request().header("User-Agent") != null) c.request() else c.request().newBuilder().header("User-Agent", AGENT).build()) }
            .build()
    }

    /** Pergunta e devolve a resposta aberta. Quem desiste da espera corta a conexão na hora, em vez de deixá-la presa ao fundo. */
    private suspend fun <T> ask(url: String, headers: Map<String, String>, read: (Response) -> T): T = suspendCancellableCoroutine { wait ->
        val request = try { Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build() } catch (e: IllegalArgumentException) { wait.resumeWithException(IOException(e.message)); return@suspendCancellableCoroutine }
        com.fglauncher.app.system.Diary.mark("rede"); val call = client.newCall(request)
        wait.invokeOnCancellation { runCatching { call.cancel() } }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (wait.isActive) wait.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) {
                val got = runCatching { response.use { r -> if (!r.isSuccessful) throw Refused(r.code, url); read(r) } }
                if (wait.isActive) wait.resumeWith(got)
            }
        })
    }

    suspend fun text(url: String, headers: Map<String, String> = emptyMap()): String = ask(url, headers) { it.body?.string().orEmpty() }

    /** Espera no máximo [ms]. Passado isso, é como se o site não tivesse respondido, que é a verdade. */
    suspend fun <T : Any> within(ms: Long, what: suspend () -> T): T = withTimeoutOrNull(ms) { what() } ?: throw SocketTimeoutException("sem resposta em $ms ms")

    suspend fun json(url: String, headers: Map<String, String> = emptyMap()): JsonElement = Store.json.parseToJsonElement(text(url, headers))

    suspend fun download(url: String, to: File, onProgress: (Long, Long) -> Unit = { _, _ -> }) = ask(url, emptyMap()) { r ->
        val body = r.body ?: throw IOException("sem conteúdo")
        val total = body.contentLength(); val temp = File(to.path + ".parte")
        body.byteStream().use { input ->
            temp.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024); var done = 0L
                while (true) { val n = input.read(buffer); if (n < 0) break; output.write(buffer, 0, n); done += n; onProgress(done, total) }
            }
        }
        check(temp.renameTo(to))
    }

    /** Um arquivo grande lido enquanto chega, sem passar pelo disco nem caber na memória. */
    suspend fun pour(url: String, read: (java.io.InputStream) -> Unit) = ask(url, emptyMap()) { r -> read((r.body ?: throw IOException("sem conteúdo")).byteStream()) }

    fun open(url: String, headers: Map<String, String>): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 12_000
        readTimeout = 25_000
        setRequestProperty("User-Agent", AGENT)
        headers.forEach { (k, v) -> setRequestProperty(k, v) }
    }

    fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")
}

// Leitura tolerante de JSON: o que faltar vira nulo, sem derrubar o resto.
operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)?.takeIf { it !is JsonNull }
operator fun JsonElement?.get(i: Int): JsonElement? = (this as? JsonArray)?.getOrNull(i)?.takeIf { it !is JsonNull }
val JsonElement?.str: String? get() = (this as? JsonPrimitive)?.contentOrNull
val JsonElement?.num: Double? get() = str?.toDoubleOrNull()
val JsonElement?.list: List<JsonElement> get() = (this as? JsonArray) ?: emptyList()
