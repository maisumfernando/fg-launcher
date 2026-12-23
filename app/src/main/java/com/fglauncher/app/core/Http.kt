package com.fglauncher.app.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** O servidor respondeu, e a resposta foi não. */
class Refused(val code: Int, url: String) : IOException("$code em $url")

/** Rede sem cerimônia: GET com tempo limite, sempre fora da tela principal. */
object Http {
    const val AGENT = "FGLauncher/1.5 (https://github.com/maisumfernando/fg-launcher)"

    suspend fun text(url: String, headers: Map<String, String> = emptyMap()): String = withContext(Dispatchers.IO) {
        open(url, headers).run {
            try {
                if (responseCode !in 200..299) throw Refused(responseCode, url)
                inputStream.bufferedReader().use { it.readText() }
            } finally {
                disconnect()
            }
        }
    }

    suspend fun json(url: String, headers: Map<String, String> = emptyMap()): JsonElement = Store.json.parseToJsonElement(text(url, headers))

    suspend fun download(url: String, to: File, onProgress: (Long, Long) -> Unit = { _, _ -> }) = withContext(Dispatchers.IO) {
        val c = open(url, emptyMap())
        try {
            if (c.responseCode !in 200..299) throw Refused(c.responseCode, url)
            val total = c.contentLengthLong
            val temp = File(to.path + ".parte")
            c.inputStream.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        done += n
                        onProgress(done, total)
                    }
                }
            }
            check(temp.renameTo(to))
        } finally {
            c.disconnect()
        }
    }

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
