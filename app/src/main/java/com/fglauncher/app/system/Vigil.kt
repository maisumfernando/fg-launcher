package com.fglauncher.app.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.KeyEvent
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.UiEvent
import com.fglauncher.app.ui.CalmActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Quem diz à TV que ela está em uso.
 *
 * Para o Android, uma TV com os vídeos aéreos na tela, ou com uma música tocando, está parada: ninguém aperta nada. De fábrica, um
 * Google TV põe a proteção de tela dele aos dez minutos e desliga aos vinte, e a proteção dele entrava no lugar da nossa. Aqui
 * ficam as três respostas a isso:
 *  - com a proteção de tela do launcher à mostra, ou com música tocando, a tela é mantida acesa, do jeito que um filme faz;
 *  - há um segundo relógio da TV que nem um filme segura, e só um toque ou um botão zera: com o assistente do controle ligado,
 *    o launcher aperta de tempos em tempos um botão que só ele mesmo recebe;
 *  - se a proteção de tela da TV entrar mesmo assim, por cima de outro aplicativo, a do launcher toma o lugar dela.
 *
 * Nada disso muda um ajuste da TV: basta desligar aqui, ou desinstalar, para ela voltar a ser como era.
 */
class Vigil(private val hub: Hub) {
    private val power by lazy { hub.app.getSystemService(PowerManager::class.java) }
    private val audio by lazy { hub.app.getSystemService(AudioManager::class.java) }
    private val main = Handler(Looper.getMainLooper())
    private fun now() = SystemClock.elapsedRealtime()

    // ---- Alguém está mexendo? ----

    @Volatile private var touchedAt = now()
    /** Um botão do controle, do teclado ou do celular. */
    fun touched() { touchedAt = now() }
    val idle: Long get() = now() - touchedAt

    /** Só nos testes: como era antes, com tudo isto desligado; os tempos encurtados; e um limite em segundos no lugar das horas. */
    internal var deaf = false
    internal var hurry = false
    private var short = 0L
    internal fun pretend(ms: Long) { short = ms }
    internal fun hush() { heardAt = -GRACE; sound.value = false }
    private val soon get() = if (hurry) 8_000L else 40_000L

    // ---- Tem música? ----

    @Volatile private var heardAt = -GRACE
    private val sound = MutableStateFlow(false)
    /** Alguma coisa está tocando na TV, ou parou há pouco: entre uma faixa e outra há sempre um silêncio. */
    val music: StateFlow<Boolean> = sound
    private var listening: Job? = null

    private fun hears() = Notices.playing.value?.playing == true || runCatching { audio.isMusicActive }.getOrDefault(false)

    /** O Android avisa quando um som começa ou para. Só enquanto toca algo é que se confere de quando em quando. */
    private fun listen() {
        if (hears()) heardAt = now()
        sound.value = now() - heardAt < GRACE
        settle(); hub.watch.glance(heardAt >= now() - 500)
        if (listening?.isActive == true || !sound.value) return
        listening = hub.scope.launch {
            while (true) {
                delay(TICK)
                if (hears()) heardAt = now()
                sound.value = now() - heardAt < GRACE
                settle(); hub.watch.glance(heardAt >= now() - 500)
                if (!sound.value) break
            }
            listening = null
        }
    }

    // ---- O que vale agora ----

    private val conf get() = hub.store.now
    private val singing get() = conf.musicAwake && music.value && !deaf
    /** Passou do tempo que a pessoa deu sem ninguém mexer: a TV volta a seguir as regras dela. Música não conta como abandono. */
    val spent: Boolean get() = deaf || !singing && conf.calmHours > 0 && idle > (if (short > 0) short else conf.calmHours * 3_600_000L)
    /** O lugar da proteção de tela da TV é do launcher. */
    val rules: Boolean get() = conf.calmOver && conf.calmAfter > 0 && conf.onboarded

    /** A tela inicial deve segurar a TV acesa? Também antes de a proteção entrar: senão a da TV, mais apressada, chegava primeiro. */
    fun holdsHome(calm: Boolean): Boolean = !spent && conf.onboarded && (calm || conf.calmAfter > 0 || singing)

    // ---- Música com outro aplicativo na frente ----

    private var lock: PowerManager.WakeLock? = null

    /**
     * Com o assistente, a proteção de tela da TV entra e a do launcher toma o lugar: ela é que segura a TV. Quando isso não vai
     * acontecer, porque não há assistente, porque a pessoa não quis ou porque a TV está ajustada para desligar antes, quem segura
     * a tela acesa é o launcher, daqui.
     */
    private fun settle() {
        val hold = singing && !MainActivity.visible && CalmActivity.now == null && !(rules && HelperService.instance != null && dreams())
        val l = lock
        if (hold) {
            @Suppress("DEPRECATION")
            val w = l ?: power.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ON_AFTER_RELEASE, "fglauncher:musica").apply { setReferenceCounted(false) }.also { lock = it }
            // Sempre com prazo: se o launcher for encerrado no meio, a TV não fica acesa para sempre.
            runCatching { w.acquire(TICK * 4) }
        } else if (l?.isHeld == true) runCatching { l.release() }
    }

    /** A TV vai mostrar a proteção de tela antes de desligar? Se ela não deixa ler o ajuste, conta como não: desligar com a música tocando é pior. */
    private fun dreams(): Boolean {
        if (!says("screensaver_enabled", "config_dreamsEnabledByDefault") || !says("screensaver_activate_on_sleep", "config_dreamsActivatedOnSleepByDefault") || !factory("config_dreamsSupported")) return false
        val off = hub.tv.read(Space.SECURE, "sleep_timeout")?.toLongOrNull() ?: return false
        val dream = hub.tv.read(Space.SYSTEM, "screen_off_timeout")?.toLongOrNull() ?: return true
        return off <= 0 || off > dream + 60_000
    }

    /** O ajuste da TV ou, se ninguém nunca mexeu nele, o que veio de fábrica. */
    private fun says(key: String, born: String): Boolean = hub.tv.read(Space.SECURE, key)?.let { it == "1" } ?: factory(born)
    @android.annotation.SuppressLint("DiscouragedApi")
    private fun factory(name: String): Boolean = runCatching { android.content.res.Resources.getSystem().run { getBoolean(getIdentifier(name, "bool", "android")) } }.getOrDefault(true)

    // ---- O segundo relógio ----

    @Volatile private var pressedAt = -10_000L
    private var pressing: Job? = null

    /** A proteção de tela do launcher está à mostra em [window], que diz se o foco é dela mesma. */
    fun resting(window: () -> Boolean) {
        pressing?.cancel()
        settle()
        pressing = hub.scope.launch {
            while (true) {
                delay(if (hurry) 20_000 else PRESS)
                // Uma janela da TV por cima receberia o botão, e ele poderia escolher algo nela: aí não se aperta nada.
                if (!spent && window() && power.isInteractive) { pressedAt = now(); if (HelperService.instance?.nudge() != true) pressedAt = -10_000L }
            }
        }
    }

    fun risen() { pressing?.cancel(); pressing = null; settle() }

    /** Este botão foi o próprio launcher que apertou, e não acorda ninguém. */
    fun mine(e: KeyEvent): Boolean = e.keyCode == KeyEvent.KEYCODE_DPAD_CENTER && e.deviceId <= 0 && now() - pressedAt < 2_500

    // ---- A proteção de tela da TV entrou ----

    private var before = LongArray(3)

    /** Quem está no lugar dela agora: nada a fazer, o launcher já estava na frente, ou é por cima de outro aplicativo. */
    fun takes(): Boolean = rules && !spent && idle > soon && (HelperService.instance != null || Screensaver.on)

    /** Chega duas vezes quando a proteção escolhida na TV é a do launcher: pelo Android, antes de ela existir, e por ela mesma. */
    internal fun dreamt() {
        if (!rules || spent || !power.isInteractive) return
        // Quem pediu a proteção da TV agora mesmo, com o controle, quer vê-la.
        if (idle < soon) return
        // A TV insiste em pôr a dela: desiste-se, em vez de ficar piscando uma por cima da outra.
        val t = now(); if (before[0] != 0L && t - before[0] < 3_000) return
        if (before.last() != 0L && t - before.last() < 300_000) return
        val home = MainActivity.visible || MainActivity.current != null && t - MainActivity.leftAt < 4_000
        if (!home && HelperService.instance == null && !Screensaver.on) return
        before = longArrayOf(t, before[0], before[1])
        android.util.Log.i("FG", "a proteção de tela da TV entrou${if (home) " por cima do launcher" else ""}: a do launcher toma o lugar")
        if (home) { hub.calmAt = t; hub.events.tryEmit(UiEvent.Calm) } else CalmActivity.open(hub.app)
        wake()
        // Numa TV lenta, a tela nova pode ainda não estar de pé quando o primeiro pedido chega.
        main.postDelayed({ if (!home && CalmActivity.now == null && Screensaver.on) CalmActivity.open(hub.app); wake() }, 900)
    }

    /** Tira a TV da proteção de tela dela, sem apertar nada. */
    private fun wake() {
        @Suppress("DEPRECATION")
        runCatching { power.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "fglauncher:protecao").acquire(3_000) }
    }

    fun start() {
        runCatching { audio.registerAudioPlaybackCallback(object : AudioManager.AudioPlaybackCallback() { override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) = listen() }, main) }
        hub.scope.launch { Notices.playing.collect { listen() } }
        val bell = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_DREAMING_STARTED) dreamt() else touched() } }
        val what = IntentFilter(Intent.ACTION_DREAMING_STARTED).apply { addAction(Intent.ACTION_SCREEN_ON) }
        runCatching { if (Build.VERSION.SDK_INT >= 33) hub.app.registerReceiver(bell, what, Context.RECEIVER_NOT_EXPORTED) else hub.app.registerReceiver(bell, what) }
    }

    private companion object {
        const val TICK = 15_000L
        /** O silêncio que ainda conta como música. */
        const val GRACE = 120_000L
        /** De quanto em quanto tempo se diz à TV que ela está em uso. O menor tempo que ela oferece para desligar é bem maior. */
        const val PRESS = 170_000L
    }
}
