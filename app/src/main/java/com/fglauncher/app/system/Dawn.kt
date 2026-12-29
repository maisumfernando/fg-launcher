package com.fglauncher.app.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.UiEvent
import com.fglauncher.app.core.Morning
import com.fglauncher.app.core.Power
import com.fglauncher.app.core.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A TV que liga. Desligada pelo controle, ela quase nunca desliga de verdade: dorme, e ao ligar só acende a tela. O Android não avisa os
 * aplicativos de que ela ligou, porque para ele nada recomeçou. É preciso olhar para a tela. Aqui se sabe quando ela acendeu, o que estava à mostra
 * antes, e se abre o que a pessoa escolheu para abrir ao ligar.
 */
class Dawn(private val hub: Hub) {
    private val power by lazy { hub.app.getSystemService(PowerManager::class.java) }
    private val notes by lazy { hub.app.getSharedPreferences("placa", Context.MODE_PRIVATE) }
    private fun now() = SystemClock.elapsedRealtime()

    @Volatile private var darkAt = 0L
    @Volatile private var litAt = -Morning.DAWN
    private var before: String? = null
    private var opening: Job? = null
    private var opened = -120_000L

    /** Há quanto tempo a TV acendeu; zero, com ela apagada. O próprio Android ligando também conta. */
    val litAgo: Long get() = if (!power.isInteractive) 0 else minOf(now() - litAt, now())
    /** A TV acabou de acender: um botão que chega agora foi o de ligar. */
    val groggy: Boolean get() = litAgo < Morning.GROGGY

    /** Quem está na frente, pelo assistente ou, sem ele, pelo registro de uso da TV. */
    private fun front(): String? = when {
        com.fglauncher.app.remote.Front.now != null -> hub.app.packageName
        HelperService.instance != null -> HelperService.instance?.front
        else -> hub.apps.latest()
    }

    fun start() {
        val bell = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_SCREEN_OFF) slept() else woke() } }
        val what = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) }
        runCatching { if (Build.VERSION.SDK_INT >= 33) hub.app.registerReceiver(bell, what, Context.RECEIVER_NOT_EXPORTED) else hub.app.registerReceiver(bell, what) }
        hub.scope.launch { delay(1_500); booted() }
        // Nascido com a TV apagada, trocado por uma versão nova ou encerrado por ela para poupar memória, o launcher não viu a TV apagar. Sem isto, na manhã
        // seguinte ele não saberia que ela acordou, e o que a pessoa escolheu para abrir ao ligar não abria.
        if (!power.isInteractive) hub.scope.launch {
            val mine = withContext(Dispatchers.IO) { hub.apps.wasHome() }
            if (mine && darkAt == 0L && !power.isInteractive) { darkAt = now(); before = hub.app.packageName; Log.i("FG", "nascido com a TV apagada, com o launcher na frente") }
        }
    }

    private fun slept() {
        opening?.cancel(); darkAt = now(); before = if (MainActivity.visible || now() - MainActivity.leftAt < 3_000) hub.app.packageName else front()
        // Um painel que ficou aberto quando a TV foi desligada estaria aberto quando ela ligasse.
        HelperService.instance?.fold(); hub.events.tryEmit(UiEvent.Fold); hub.watch.rest()
        Log.i("FG", "a TV apagou, com $before na frente")
    }

    private fun woke() {
        val slept = if (darkAt > 0) now() - darkAt else 0L
        litAt = now()
        Log.i("FG", "a TV acendeu depois de ${slept / 1000} s")
        HelperService.instance?.dawned() ?: stay(); hub.weather.look()
        if (slept > 0) open(slept, before)
    }

    /**
     * Sem o assistente, ninguém traz o launcher de volta quando a TV amanhece na tela de fábrica, embora ele estivesse à mostra ao desligar. Quem
     * deixou o launcher aparecer por cima dos outros aplicativos pode contar com ele aqui.
     */
    private fun stay() {
        if (before != hub.app.packageName || !(hub.store.now.homeGuard && hub.ready)) return
        hub.scope.launch {
            for (wait in listOf(1_300L, 1_500L, 3_000L)) {
                delay(wait)
                if (!power.isInteractive || HelperService.instance != null || com.fglauncher.app.remote.Front.now != null) return@launch
                val here = withContext(Dispatchers.IO) { hub.apps.latest() }
                if (here != null && here != hub.app.packageName && !hub.tv.stock(here)) return@launch
                Log.i("FG", "a TV acendeu na tela de fábrica, e sem o assistente: volta")
                runCatching { Actions.home(hub.app, reset = false) }
            }
        }
    }

    /**
     * A TV ligou de verdade, da tomada ou de um reinício. O aviso do Android chega tarde numa TV lenta, e algumas nem deixam que ele chegue: quem
     * notar primeiro, seja esse aviso, o assistente ou a própria tela inicial, cuida disso, uma vez só.
     */
    fun booted() {
        val turn = runCatching { Settings.Global.getInt(hub.app.contentResolver, Settings.Global.BOOT_COUNT) }.getOrDefault(-1)
        if (notes.getInt("ligou", -2) == turn) return
        notes.edit().putInt("ligou", turn).commit()
        // Instalado ou atualizado com a TV já em uso.
        if (now() > 300_000) return
        // Ligar da tomada demora, e o launcher só chega no fim. As janelas que a TV abre sozinha vêm depois disso, e não depois do começo.
        litAt = now()
        Log.i("FG", "a TV ligou agora: ${now() / 1000} s")
        open(Long.MAX_VALUE, null)
    }

    private fun open(slept: Long, before: String?) {
        val conf = hub.store.now; val start = conf.startApp
        // Com o termo por responder, a tela que se vê é a dele, e nada abre por cima.
        if (start.isEmpty() || !hub.home) return
        opening?.cancel()
        // Escolhido numa versão que deixava: a TV desligaria ou reiniciaria toda vez que ligasse. Numa macro, só o passo que faz isso é pulado.
        if (!start.startsWith("macro:") && Power.cuts(start, conf.macros)) {
            Log.w("FG", "ao ligar, $start não: prenderia a TV"); hub.store.edit { it.copy(startApp = "") }
            opening = hub.scope.launch { delay(6_000); hub.toast(t("\"Ao ligar a TV, abrir\" estava em \"{0}\", o que desligaria ou reiniciaria a TV toda vez. Voltou para a tela inicial.", Actions.info(hub, start).title)) }
            return
        }
        opening = hub.scope.launch {
            // A TV ainda está se arrumando: o que ela ou um celular for abrir aparece nestes instantes.
            delay(if (before == null) 3_500 else 2_200)
            if (!power.isInteractive || now() - opened < 60_000 && slept == Long.MAX_VALUE) return@launch
            val here = front()
            val home = { p: String -> p == hub.app.packageName || hub.tv.stock(p) }
            // Numa TV lenta, o aviso de que ela ligou chega um minuto depois. Quem já abriu outra coisa não é tirado de lá.
            val late = before == null && now() > 90_000 && here != null && !home(here)
            val go = !late && Morning.opens(start, slept, before, here, home)
            Log.i("FG", "ao ligar, abrir $start: ${if (go) "sim" else "não"} (antes $before, agora $here)")
            if (!go) return@launch
            opened = now(); Actions.run(hub, start, alone = true)
            // Com a TV ainda se arrumando, o pedido às vezes se perde, ou a tela inicial entra por cima dele. Se ninguém mexeu em nada, ele é refeito.
            if (start.startsWith("app:")) repeat(2) { n ->
                delay(4_000)
                if (!power.isInteractive || !MainActivity.visible || hub.vigil.idle < now() - opened) return@launch
                // O aplicativo abriu e ficou na tela: quem voltou ao launcher depois disso foi a pessoa. A tela inicial que a TV põe por cima vem logo em seguida.
                if (MainActivity.leftAt > opened && (before != null || n > 0 || MainActivity.cameAt - MainActivity.leftAt > 2_500)) return@launch
                Log.i("FG", "$start não abriu: tenta de novo"); Actions.run(hub, start)
            }
        }
    }
}
