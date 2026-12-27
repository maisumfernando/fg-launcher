package com.fglauncher.app.slides

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream

/** O apontador na tela: nenhum, o ponto do laser, o holofote que escurece o resto, ou a mão que toca no que está nos slides. */
enum class Aim { OFF, DOT, SPOT, HAND }

/** Uma apresentação acontecendo. O controle, o mouse e o celular mandam aqui, e a tela da TV e a do celular mostram o que está aqui. */
class Talk(val show: Show, /** Fecha a apresentação. */ val leave: () -> Unit) {
    var aim by mutableStateOf(Aim.OFF); private set
    var x by mutableFloatStateOf(0.5f); private set
    var y by mutableFloatStateOf(0.5f); private set
    /** O raio do holofote, em partes da altura da tela. */
    var wide by mutableFloatStateOf(0.24f); private set
    var dark by mutableStateOf(false); private set
    /** O último gesto do apontador, para ele descansar quando ninguém o move. */
    var moved by mutableIntStateOf(0); private set
    /** O slide a que se vai por um número ou por uma miniatura; -1 quando não há viagem. */
    var bound by mutableIntStateOf(-1)

    fun next() { if (dark) light(true) else { bound = -1; show.next(); bump() } }
    fun prev() { if (dark) light(true) else { bound = -1; show.prev(); bump() } }
    fun press() { if (dark) light(true) else if (aim == Aim.HAND) show.tap(x, y) else { bound = -1; show.press(); bump() } }
    fun go(i: Int) { dark = false; bound = i; show.go(i); bump() }
    fun light(on: Boolean) { dark = !on; bump() }
    fun aim(a: Aim) { if (aim == Aim.OFF && a != Aim.OFF) { x = 0.5f; y = 0.5f }; aim = a; moved++; bump() }
    fun point(nx: Float, ny: Float) { x = nx.coerceIn(0f, 1f); y = ny.coerceIn(0f, 1f); moved++ }
    fun open(by: Float) { wide = (wide * by).coerceIn(0.08f, 0.7f); moved++ }

    // ---- O que o celular mostra ----

    // Cada apresentação conta a partir do seu próprio milhar: o celular nunca confunde a que abriu com a que fechou.
    private val tick = MutableStateFlow(++born % 20_000 * 100_000 + 1)
    internal fun bump() { tick.value++ }
    /** A imagem do slide como a TV o mostra agora. */
    @Volatile private var sight: ByteArray? = null
    @Volatile private var sightOf = 0
    /** Há um celular com esta tela aberta? Só então a TV fotografa os slides para ele. */
    @Volatile private var watched = 0L
    /** Muda quando um celular chega: a TV fotografa o slide em que já estava, sem esperar o próximo. */
    var guests by mutableIntStateOf(0); private set
    private fun watch() { val fresh = !live; watched = android.os.SystemClock.elapsedRealtime(); if (fresh) guests++ }
    val live get() = watched > 0 && android.os.SystemClock.elapsedRealtime() - watched < 40_000

    suspend fun see(b: Bitmap) { val bytes = withContext(Dispatchers.Default) { jpeg(b, 72) }; sight = bytes; sightOf++; bump() }
    fun sight(): ByteArray? = sight
    suspend fun leaf(i: Int): ByteArray? { val b = withContext(Dispatchers.Main) { show.picture(i, 320) } ?: return null; return withContext(Dispatchers.Default) { jpeg(b, 70) } }

    fun told(): JsonElement = buildJsonObject {
        put("v", tick.value); put("open", true); put("name", show.name); put("n", show.count); put("i", show.at); put("ready", show.ready); put("dark", dark); put("aim", aim.name.lowercase()); put("play", show.playing); put("pic", if (sight == null) 0 else sightOf)
        put("title", show.title(show.at)); put("next", show.title(show.at + 1)); put("notes", show.notes(show.at)); put("hand", show is HtmlShow)
        put("titles", buildJsonArray { if (show.count in 1..999) for (i in 0 until show.count) add(JsonPrimitive(show.title(i))) })
    }

    companion object {
        /** A que está na tela agora; nulo quando não há nenhuma. */
        val now = MutableStateFlow<Talk?>(null)
        private var born = 0

        private fun jpeg(b: Bitmap, q: Int): ByteArray { val soft = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b; return ByteArrayOutputStream(48 * 1_024).also { soft.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray().also { if (soft !== b) soft.recycle() } }

        /** Responde ao celular assim que algo muda; sem novidade, em vinte segundos. */
        suspend fun wait(had: Int): JsonElement {
            val t = now.value; t?.watch()
            if (t == null) { if (had == 0) withTimeoutOrNull(20_000) { now.first { it != null } } } else if (t.tick.value == had) withTimeoutOrNull(20_000) { kotlinx.coroutines.flow.combine(t.tick, now) { a, b -> a != had || b !== t }.first { it } }
            return withContext(Dispatchers.Main) { now.value?.told() ?: buildJsonObject { put("v", 0); put("open", false) } }
        }

        /** Um botão do celular. Falso quando não há apresentação ou o pedido não existe. */
        fun obey(what: String, i: Int): Boolean {
            val t = now.value ?: return false
            when (what) {
                "next" -> t.next(); "prev" -> t.prev(); "press" -> t.press(); "go" -> t.go(i); "dark" -> t.light(t.dark); "exit" -> t.leave(); "play" -> if (!t.show.playPause()) t.press()
                "dot" -> t.aim(Aim.DOT); "spot" -> t.aim(Aim.SPOT); "hand" -> if (t.show is HtmlShow) t.aim(Aim.HAND) else return false; "off" -> t.aim(Aim.OFF); else -> return false
            }
            return true
        }
    }
}
