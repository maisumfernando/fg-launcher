package com.fglauncher.app.system

import android.app.Application
import android.content.Context
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.Turn
import com.fglauncher.app.remote.Front
import java.io.File

/**
 * As quedas do launcher. Um launcher que não abre deixa a TV sem saída, e por isso ele sabe voltar mais leve. Mas uma queda numa tela opcional, como a
 * de uma câmera, não pode custar à pessoa o que ela personalizou: até a 1.7, três quedas em dois minutos apagavam tudo, sem aviso, viessem de onde
 * viessem. Agora só conta a queda na abertura da tela inicial, a configuração é guardada antes de mudar, e a pessoa pode voltar a ela.
 */
object Falls {
    /** Uma queda: quando foi, quantos milésimos o launcher tinha de vida e se ele ainda estava abrindo a tela inicial. */
    data class Fall(val at: Long, val age: Long, val opening: Boolean) {
        override fun toString() = "$at|$age|${if (opening) 1 else 0}"
        companion object { fun read(line: String): Fall? = line.split('|').let { p -> Fall(p.getOrNull(0)?.toLongOrNull() ?: return null, p.getOrNull(1)?.toLongOrNull() ?: return null, p.getOrNull(2) == "1") } }
    }

    /** Como o launcher voltou depois das quedas: sem o que pesa ou, se nem assim ele abriu, como veio de fábrica. [TURNS]: quem caía era a TV. */
    enum class Mode { LIGHT, FACTORY, TURNS }
    /** O que ficou guardado para a pessoa: o nome da cópia e como o launcher voltou. */
    data class Saved(val copy: String, val mode: Mode)

    private const val WINDOW = 3 * 60_000L
    /** Até esta idade, o launcher ainda está abrindo. */
    private const val YOUNG = 25_000L
    private const val AGAIN = 15 * 60_000L

    fun looping(l: List<Fall>, now: Long): Boolean = l.count { it.opening && now - it.at in 0 until WINDOW } >= 3

    /** Sem as partes que mais exigem da TV. Aplicativos, fileiras, botões, câmeras, senhas e o resto ficam como a pessoa deixou. */
    fun light(c: Config): Config = c.copy(ambient = AmbientKind.PLAIN, cameraLive = false, rowsWatch = false, glass = 0, statsBanner = false)
    /** O de fábrica, com o mínimo para a pessoa se achar: o idioma, os favoritos e as câmeras. */
    fun factory(c: Config?): Config = light(Config(onboarded = c?.onboarded ?: false)).let { f -> if (c == null) f else f.copy(language = c.language, favorites = c.favorites, cameras = c.cameras, helperOn = c.helperOn, homeGuard = c.homeGuard, phoneKey = c.phoneKey) }

    private fun list(dir: File) = File(dir, "quedas").let { f -> if (f.exists()) runCatching { f.readLines().mapNotNull(Fall::read) }.getOrDefault(emptyList()) else emptyList() }
    private fun note(dir: File) = File(dir, "recuperado")

    /** Antes de a configuração ser lida: se o launcher vem caindo ao abrir, ele volta mais leve, com tudo guardado. [save] faz a cópia e diz o nome dela. */
    fun before(dir: File, now: Long, save: () -> String?): Mode? {
        if (!looping(list(dir), now)) return null
        File(dir, "quedas").delete()
        val config = File(dir, "config.json"); val c = runCatching { Store.parse(config.readText()) }.getOrNull()
        val told = saved(dir); val again = told != null && now - note(dir).lastModified() < AGAIN
        // Na segunda vez, o que vale guardar é o que a pessoa tinha, e não a versão leve que também caiu.
        val copy = if (again) told!!.copy else save() ?: ""
        val mode = if (again || c == null) Mode.FACTORY else Mode.LIGHT
        config.writeText(Store.json.encodeToString(Config.serializer(), if (mode == Mode.LIGHT) light(c!!) else factory(c)))
        File(dir, "config.anterior.json").delete()
        note(dir).writeText("$copy|${mode.name}")
        return mode
    }

    /** O mesmo, sem nada que comece sozinho quando a TV liga. */
    fun quiet(c: Config): Config = light(c).copy(startApp = "")

    /** A TV vem reiniciando logo depois de ligar: o launcher volta sem o que poderia estar por trás disso, com tudo guardado. */
    fun turning(dir: File, save: () -> String?): Boolean {
        val config = File(dir, "config.json"); val c = runCatching { Store.parse(config.readText()) }.getOrNull() ?: return false
        if (quiet(c) == c) return false
        val copy = saved(dir)?.copy ?: save() ?: ""
        config.writeText(Store.json.encodeToString(Config.serializer(), quiet(c))); File(dir, "config.anterior.json").delete()
        note(dir).writeText("$copy|${Mode.TURNS.name}")
        return true
    }

    private fun turns(dir: File) = File(dir, "partidas")
    private fun keep(dir: File, t: Turn) = runCatching { val f = File(dir, "partidas.novo"); java.io.FileOutputStream(f).use { it.write(t.toString().toByteArray()); it.fd.sync() }; f.renameTo(turns(dir)) }
    /** Quantas vezes a TV já ligou, pelo Android. */
    private fun count(app: Context) = runCatching { android.provider.Settings.Global.getInt(app.contentResolver, android.provider.Settings.Global.BOOT_COUNT) }.getOrDefault(-1)
    @Volatile private var turn: Turn? = null

    /** Nos primeiros minutos da TV ligada, anota de tempos em tempos que ela continua de pé. Passados três, ninguém mais mexe nisto até ela ligar de novo. */
    suspend fun stand(app: Context) {
        var t = turn ?: return; val dir = app.filesDir; keep(dir, t)
        for (wait in listOf(1_500L, 2_500L, 4_000L, 7_000L, 10_000L, 15_000L, 20_000L) + List(8) { 20_000L }) { if (t.held) return; kotlinx.coroutines.delay(wait); t = t.beat(SystemClock.elapsedRealtime(), System.currentTimeMillis()).copy(count = count(app)); turn = t; keep(dir, t) }
    }

    /** O que está guardado à espera de a pessoa dizer se quer de volta. */
    fun saved(dir: File): Saved? = runCatching { note(dir).takeIf { it.exists() }?.readText()?.trim()?.split('|')?.let { p -> Saved(p[0].ifEmpty { return null }, Mode.entries.firstOrNull { it.name == p.getOrNull(1) } ?: return null) } }.getOrNull()
    fun settled(dir: File) { note(dir).delete() }

    /** Até a 1.7, a configuração que se perdeu ficava num arquivo que ninguém lia. Ela vira uma cópia como as outras e é oferecida de volta. */
    fun rescue(dir: File, keep: (File) -> String?) {
        val old = File(dir, "config.falhou.json"); if (!old.exists()) return
        // O que não se deixa ler agora fica para a próxima vez: só vai embora o que virou cópia ou que nem é uma configuração.
        old.setReadable(true); if (runCatching { old.readText() }.isFailure) return
        val name = keep(old); old.delete()
        if (name != null && note(dir).exists() && saved(dir) == null) note(dir).writeText("$name|${Mode.FACTORY.name}")
    }

    private var born = 0L

    /** Chamado uma vez, com o processo recém-nascido. */
    fun watch(app: Application) {
        born = SystemClock.elapsedRealtime(); val dir = app.filesDir
        runCatching { rescue(dir) { Upgrade.adopt(app, it) } }
        runCatching { before(dir, System.currentTimeMillis()) { Upgrade.save(app).let { ok -> if (ok) Upgrade.copies(app).firstOrNull()?.file?.name else null } } }.onSuccess { if (it != null) Log.w("FG", "o launcher caiu ao abrir: volta $it") }
        runCatching {
            var t = Turn.next(runCatching { Turn.read(turns(dir).readText()) }.getOrNull(), born, System.currentTimeMillis(), count(app))
            if (t.looping) { if (turning(dir) { if (Upgrade.save(app)) Upgrade.copies(app).firstOrNull()?.file?.name else null }) Log.w("FG", "a TV reiniciou ${t.short} vezes logo depois de ligar: volta leve"); t = t.copy(short = 0) }
            turn = t
        }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            val home = thread === Looper.getMainLooper().thread
            runCatching { File(dir, "ultima-queda.txt").writeText(error.stackTraceToString().take(12_000)) }
            // Uma linha de trabalho que falha termina sozinha. Derrubar com ela a tela inicial da TV, por causa de uma câmera ou de um arquivo torto, só piora.
            if (!home) { runCatching { Log.e("FG", "uma linha de trabalho caiu: ${thread.name}", error) }; return@setDefaultUncaughtExceptionHandler }
            runCatching {
                val age = SystemClock.elapsedRealtime() - born; val front = Front.now
                val f = Fall(System.currentTimeMillis(), age, age < YOUNG && (front == null || front is com.fglauncher.app.MainActivity))
                File(dir, "quedas").writeText((list(dir).takeLast(9) + f).joinToString("\n"))
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** A cópia guardada que ainda existe, para a janela que a oferece. */
    fun offer(app: Context): Pair<Upgrade.Copy, Mode>? = saved(app.filesDir)?.let { s -> Upgrade.copies(app).firstOrNull { it.file.name == s.copy }?.let { it to s.mode } }
}
