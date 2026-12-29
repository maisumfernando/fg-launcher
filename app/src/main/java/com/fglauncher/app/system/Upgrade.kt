package com.fglauncher.app.system

import android.content.Context
import android.os.Build
import android.util.Log
import com.fglauncher.app.BuildConfig
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Uma versão entrou por cima da outra. Antes de qualquer peça nova ler as configurações, elas são copiadas do jeito que a versão
 * anterior as deixou. Depois, o launcher confere o que a TV pode ter desligado na troca e volta para o lugar dele.
 */
object Upgrade {
    private const val KEEP = 6
    /** Até a 1.6, nenhuma versão anotava o próprio número. */
    private const val UNKNOWN = 8
    /** Quanto tempo depois de sair para ser trocado o launcher ainda volta sozinho para a tela. */
    private const val BACK = 5 * 60_000L

    private fun notes(app: Context) = app.getSharedPreferences("versoes", Context.MODE_PRIVATE)
    private fun shelf(app: Context) = File(app.filesDir, "copias").apply { mkdirs() }

    /** De que versão se veio, enquanto a chegada não terminou de ser arrumada; zero fora disso. */
    @Volatile var from = 0
        private set

    /** O Android já avisou da troca. Numa TV lenta, o aviso dele chega depois de a casa já ter sido arrumada por quem abriu o launcher antes. */
    @Volatile private var told = false
    /** O assistente não voltou: quando o aviso chegar, o launcher ainda precisa ir para a frente e explicar. */
    @Volatile private var orphan = false

    /** Chamado antes de a configuração ser aberta. Não pode falhar: o que der errado aqui fica só no registro. */
    fun before(app: Context) = runCatching {
        val n = notes(app); val now = BuildConfig.VERSION_CODE
        val config = File(app.filesDir, "config.json")
        val last = n.getInt("codigo", if (config.exists()) UNKNOWN else 0)
        if (last == now) { from = n.getInt("vindo", 0); return@runCatching }
        if (last > 0) {
            Log.i("FG", "a versão mudou de $last para $now")
            if (config.exists()) { save(app, last); File(app.filesDir, "quedas").delete() }
            from = last
        }
        n.edit().putInt("codigo", now).putInt("vindo", from).commit()
    }.onFailure { Log.w("FG", "a cópia antes da versão nova falhou", it) }

    /**
     * O que falta depois da troca. O Android encerra o assistente junto com a versão antiga e nem sempre o religa, e uma TV que recebeu
     * a versão por arquivo pode tê-lo desligado. Aqui ele volta, se a licença de ajustes protegidos já foi dada.
     */
    suspend fun after(hub: Hub, front: Boolean = false) {
        if (front) told = true
        if (from == 0) { if (front) explain(hub); return }
        val came = from; from = 0
        notes(hub.app).edit().remove("vindo").apply()
        hub.updater.arrived(came)
        // O que a versão nova pôs nas configurações, como os blocos do painel, fica gravado já, e não só na próxima mudança.
        withContext(Dispatchers.IO) { hub.store.flush() }
        if (!hub.ready) return
        hub.tv.keepHelper()
        val left = notes(hub.app).getLong("saiu", 0L)
        if (left > 0) notes(hub.app).edit().remove("saiu").apply()
        // A troca fecha o launcher, e a TV mostra o que estava atrás dele. Se ele estava na tela, volta para ela, venha de onde vier o recado: numa TV
        // lenta, o assistente acorda o launcher antes do aviso do Android. Sem o aviso, só vale por uns minutos, para não tirar ninguém de um filme.
        val back = left > 0 && (told || System.currentTimeMillis() - left in 0..BACK)
        // Trocado de madrugada, com a TV apagada, o launcher não sabe quem estava na tela; o registro de uso da TV sabe. Se era ele, é nele que ela acorda, e
        // não no aplicativo que ficou atrás.
        val asleep = !back && !hub.app.getSystemService(android.os.PowerManager::class.java).isInteractive && withContext(Dispatchers.IO) { hub.apps.wasHome() }
        if ((back || asleep) && !MainActivity.visible) { if (asleep) Log.i("FG", "trocado com a TV apagada: ela acorda no launcher"); runCatching { Actions.home(hub.app) } }
        val c = hub.store.now; val tv = hub.tv
        if (c.helperOn && c.helperKeep) hub.scope.launch {
            var lost = false
            if (tv.access.value.secure) {
                lost = !tv.tryHelper()
                if (!lost) repeat(3) {
                    delay(4_000); tv.refresh()
                    if (HelperService.instance != null) return@launch
                    Log.i("FG", "o assistente não voltou com a versão nova: liga de novo"); tv.rouse()
                }
            } else if (Build.VERSION.SDK_INT >= 34 && tv.fromFile && !tv.access.value.helper) { lost = true; tv.askedHelper = true }
            // Do Android 14 em diante, a instalação por arquivo guarda o assistente outra vez. Sem ele, o botão Início abre a tela da TV, e
            // parece que o launcher se perdeu: ele vem para a frente e explica, com o botão que resolve.
            if (lost) { orphan = true; if (told) explain(hub) }
        }
    }

    private suspend fun explain(hub: Hub) {
        if (!orphan || !hub.store.now.homeGuard || !hub.ready) return
        orphan = false; delay(3_000)
        if (HelperService.instance == null && !MainActivity.visible) runCatching { Actions.home(hub.app) }
    }

    /** O launcher vai ser trocado agora, e a pessoa estava nele. */
    fun leaving(app: Context, home: Boolean) { notes(app).edit().putLong("saiu", if (home) System.currentTimeMillis() else 0L).commit() }

    // ---- Cópias das configurações ----

    class Copy(val file: File, val at: Long, val version: String)

    fun save(app: Context, code: Int = BuildConfig.VERSION_CODE): Boolean = runCatching {
        val config = File(app.filesDir, "config.json"); if (!config.exists() || config.length() < 3) return false
        val stamp = System.currentTimeMillis()
        config.copyTo(File(shelf(app), "config-$stamp-$code.json"), overwrite = true)
        copies(app).drop(KEEP).forEach { it.file.delete() }
        true
    }.getOrDefault(false)

    /** Um arquivo de configuração que estava solto vira uma cópia, com a data dele. Devolve o nome que ela ganhou, ou nulo se não serve. */
    fun adopt(app: Context, loose: File): String? = runCatching {
        if (com.fglauncher.app.core.Store.parse(loose.readText()).let { it == null || it == com.fglauncher.app.core.Store.parse("{}") }) return null
        val at = loose.lastModified().takeIf { it > 0 } ?: System.currentTimeMillis()
        // Publicada às 23h03 de 27 de dezembro de 2026: antes disso, a versão era outra.
        File(shelf(app), "config-$at-${if (at < 1_798_423_380_000) UNKNOWN else 1790}.json").also { loose.copyTo(it, overwrite = true) }.name
    }.getOrNull()

    fun copies(app: Context): List<Copy> = shelf(app).listFiles().orEmpty().mapNotNull { f ->
        val m = Regex("config-(\\d+)-(\\d+)\\.json").matchEntire(f.name) ?: return@mapNotNull null
        Copy(f, m.groupValues[1].toLong(), nameOf(m.groupValues[2].toInt()))
    }.sortedByDescending { it.at }

    /** Volta às configurações de uma cópia, sem perder as de agora: elas viram uma cópia também. */
    suspend fun restore(hub: Hub, c: Copy): Boolean = withContext(Dispatchers.IO) {
        hub.store.flush(); save(hub.app)
        runCatching { hub.store.import(c.file.readText()) }.getOrDefault(false).also { if (it) hub.store.flush() }
    }

    /** O nome que a pessoa conhece, a partir do número interno. */
    fun nameOf(code: Int): String = when {
        code <= UNKNOWN -> t("1.6 ou anterior")
        code == BuildConfig.VERSION_CODE -> BuildConfig.VERSION_NAME
        // A 1.7.1 é a 1791: a publicada termina em 90, e as correções dela vêm logo depois.
        else -> "${code / 1000}.${code / 100 % 10}" + (code % 100 - 90).let { if (it > 0) ".$it" else "" }
    }
}
