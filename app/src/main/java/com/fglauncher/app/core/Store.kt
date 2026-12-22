package com.fglauncher.app.core

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/** A configuração inteira do launcher num arquivo JSON só: fácil de copiar, de restaurar e de levar para outra TV. */
@OptIn(FlowPreview::class)
class Store(context: Context, private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)) {
    private val file = File(context.filesDir, "config.json")
    private val backup = File(context.filesDir, "config.anterior.json")
    private val state = MutableStateFlow(read(file) ?: read(backup) ?: Config())
    val config: StateFlow<Config> = state

    init {
        scope.launch { state.drop(1).debounce(350).collect { write(it) } }
    }

    val now: Config get() = state.value

    fun edit(change: (Config) -> Config) = state.update(change)

    /** Grava na hora: usado antes de reiniciar a TV ou de trocar a tela inicial. */
    fun flush() = write(now)

    fun export(): String = json.encodeToString(Config.serializer(), now)

    fun import(text: String): Boolean = runCatching { json.decodeFromString(Config.serializer(), text) }
        .onSuccess { new -> state.update { new.current().copy(onboarded = true) } }.isSuccess

    @Synchronized
    private fun write(value: Config) {
        runCatching {
            val temp = File(file.path + ".novo")
            temp.writeText(json.encodeToString(Config.serializer(), value))
            if (file.exists()) file.copyTo(backup, overwrite = true)
            check(temp.renameTo(file))
        }
    }

    private fun read(from: File): Config? = runCatching { json.decodeFromString(Config.serializer(), from.readText()).current() }.getOrNull()

    companion object {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; coerceInputValues = true; prettyPrint = true }

        fun hash(pin: String): String = MessageDigest.getInstance("SHA-256").digest("fg-launcher:$pin".toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
