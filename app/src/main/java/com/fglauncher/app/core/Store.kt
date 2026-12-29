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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.security.MessageDigest

/** A configuração inteira do launcher num arquivo JSON só: fácil de copiar, de restaurar e de levar para outra TV. */
@OptIn(FlowPreview::class)
class Store(context: Context, private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)) {
    private val file = File(context.filesDir, "config.json")
    private val backup = File(context.filesDir, "config.anterior.json")
    /** Há uma configuração no armazenamento que não abriu: ela não pode ser trocada pela de fábrica sem antes ficar guardada. */
    @Volatile private var unread = false
    private val state = MutableStateFlow(load())
    val config: StateFlow<Config> = state

    init {
        scope.launch { state.drop(1).debounce(350).collect { write(it) } }
    }

    val now: Config get() = state.value

    fun edit(change: (Config) -> Config) = state.update(change)

    /** Grava na hora: usado antes de reiniciar a TV ou de trocar a tela inicial. */
    fun flush() = write(now)

    fun export(): String = json.encodeToString(Config.serializer(), now)

    fun import(text: String): Boolean = parse(text)?.takeIf { it != Config() && it != parse("{}") }?.also { new -> state.update { new.current().copy(onboarded = true) } } != null

    @Synchronized
    private fun write(value: Config) {
        com.fglauncher.app.system.Diary.mark("configuração gravada")
        runCatching {
            if (unread) { keepUnread(); unread = false }
            val temp = File(file.path + ".novo")
            // Há quem desligue a TV na tomada. Sem esperar o texto chegar ao armazenamento, o arquivo novo podia tomar o lugar do bom ainda vazio.
            temp.outputStream().use { o -> o.write(json.encodeToString(Config.serializer(), value).toByteArray()); o.flush(); runCatching { o.fd.sync() } }
            // A cópia da anterior é um cuidado a mais: se ela falhar, a mudança da pessoa é gravada do mesmo jeito.
            if (file.exists()) runCatching { file.copyTo(backup, overwrite = true) }
            check(temp.renameTo(file))
        }
    }

    /** Logo depois de uma troca de versão, ou com a TV sem fôlego, abrir o arquivo pode falhar uma vez: antes de desistir dele, o launcher tenta de novo. */
    private fun load(): Config {
        repeat(4) { turn ->
            if (turn > 0) runCatching { Thread.sleep(150L * turn) }
            (read(file) ?: read(backup))?.let { return it }
            if (!file.exists() && !backup.exists()) return Config()
        }
        unread = true
        android.util.Log.w("FG", "a configuração não abriu em quatro tentativas: ${file.length()} e ${backup.length()} bytes; ela fica guardada")
        return Config()
    }

    /**
     * O arquivo que não abriu vira, na próxima vez que o launcher abrir, uma cópia como as outras, oferecida de volta: ver [com.fglauncher.app.system.Falls.rescue].
     * Ele muda de nome, em vez de ser copiado: trocar o nome funciona até com um arquivo que não se deixa ler.
     */
    private fun keepUnread() = runCatching {
        val from = if (file.exists()) file else backup; val kept = File(file.parentFile, "config.falhou.json")
        if (from.length() < 3 || kept.exists() || !from.renameTo(kept)) return@runCatching
        File(file.parentFile, "recuperado").let { if (!it.exists()) it.createNewFile() }
    }

    private fun read(from: File): Config? = runCatching { parse(from.readText())?.current() }
        .onFailure { if (from.exists()) android.util.Log.w("FG", "a configuração não abriu: ${from.name}, ${from.length()} bytes", it) }.getOrNull()

    companion object {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; coerceInputValues = true; prettyPrint = true }

        /**
         * Lê uma configuração escrita por qualquer versão. Se um ajuste veio de um jeito que esta não entende, só ele volta ao que era antes:
         * antes, um único valor estranho fazia a pessoa perder tudo. Nulo quando o texto nem é uma configuração.
         */
        fun parse(text: String): Config? = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()?.let { all -> read(all)?.let { c ->
            // Até a 1.1, a fotografia de fábrica era a da Wikipédia, e o arquivo não dizia isso: só a falta do modo desktop mostra que ele é daquele tempo.
            if ("photoSource" !in all && c.ambient == AmbientKind.PHOTO && !c.desk.known) c.copy(photoSource = "commons") else c
        } }

        /**
         * O que era de fábrica até a 1.6. O arquivo só guarda o que é diferente do de fábrica: um ajuste que falta nele estava assim. Quando o de
         * fábrica muda, quem já usa o launcher continua vendo o que via.
         */
        private val BEFORE = mapOf("theme" to JsonPrimitive("cafe"), "glass" to JsonPrimitive(0), "glassBlur" to JsonPrimitive(Config.PLAIN_BLUR), "living" to JsonPrimitive("crema"),
            "ambient" to JsonPrimitive("LIVING"), "photoSource" to JsonPrimitive("bing"), "photoSeconds" to JsonPrimitive(0), "rowsWatch" to JsonPrimitive(false))

        private fun read(all: JsonObject): Config? = runCatching { json.decodeFromJsonElement(Config.serializer(), JsonObject(BEFORE + all)) }.getOrNull() ?: runCatching {
            val good = all.filter { (k, v) -> runCatching { json.decodeFromJsonElement(Config.serializer(), JsonObject(mapOf(k to v))) }.isSuccess }
            if (good.isEmpty()) null else json.decodeFromJsonElement(Config.serializer(), JsonObject(BEFORE + good))
        }.getOrNull()

        fun hash(pin: String): String = MessageDigest.getInstance("SHA-256").digest("fg-launcher:$pin".toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
