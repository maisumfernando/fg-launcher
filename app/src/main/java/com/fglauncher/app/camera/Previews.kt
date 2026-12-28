package com.fglauncher.app.camera

import android.app.ActivityManager
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.fglauncher.app.Hub
import com.fglauncher.app.core.Camera
import com.fglauncher.app.system.Fluid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.concurrent.thread

/** Como vai a câmera de uma miniatura. */
enum class Mood {
    /** Ninguém está perguntando: vale a última imagem. */
    REST,
    /** Pedindo a imagem. */
    WAKING,
    /** Todos os quadros, ou quase. */
    LIVE,
    /** Uma imagem nova de tempos em tempos. */
    SLOW,
    /** Não responde: desligada, sem rede ou com outro endereço. */
    AWAY,
    /** Recusou a senha. Ninguém insiste: muitas câmeras se trancam depois de algumas tentativas. */
    LOCKED,
    /** Responde, mas não manda imagem. */
    BLIND;

    val trouble: Boolean get() = this == AWAY || this == LOCKED || this == BLIND
}

/** A miniatura de uma câmera: a imagem que ela mostra e como ela vai. */
class Preview internal constructor(val id: String) {
    /** Muda a cada imagem nova. Deve ser lido só ao desenhar: assim a tela não se refaz, só a miniatura é pintada de novo. */
    val tick = mutableIntStateOf(0)
    @Volatile var front: ImageBitmap? = null
        internal set
    /** Já há o que mostrar. */
    var any by mutableStateOf(false)
        internal set
    var mood by mutableStateOf(Mood.REST)
        internal set
    /** De quando é a imagem, para as que não são ao vivo. */
    var seen by mutableLongStateOf(0L)
        internal set

    /** O caminho que funcionou da última vez. */
    internal var road = 0
    /** Os dados com que a câmera recusou a senha: só vale perguntar de novo se eles mudarem, ou depois de um bom tempo. */
    internal var refused: String? = null
    internal var refusedAt = 0L
    /** A câmera só oferece uma imagem grande demais para uma miniatura: fica a última vista. */
    internal var tooBig: String? = null
    internal var tries = 0
}

/**
 * As miniaturas ao vivo da tela inicial. Só existem enquanto a tela inicial está à vista e só para as câmeras que aparecem
 * nela: ao abrir um aplicativo, entrar no modo calmo, ligar a proteção de tela ou apagar a TV, as conversas com as câmeras
 * terminam na hora. As primeiras mostram todos os quadros; as demais, uma imagem nova a cada poucos segundos.
 */
class Previews(private val hub: Hub) {
    /** Um cartão na tela. A mesma câmera pode ter dois, nos favoritos e na fileira dela, e a conversa é uma só. */
    class Spot(val id: String) { var rank = 0f; var seen = false; var focused = false; var wide = 0; var box = androidx.compose.ui.geometry.Rect.Zero }
    /** Uma miniatura que está crescendo até a tela inteira: ver [com.fglauncher.app.ui.Growing]. */
    class Going(val id: String, val from: androidx.compose.ui.geometry.Rect, val light: Float) { @Volatile var started = false; @Volatile var quit = false }
    var going by androidx.compose.runtime.mutableStateOf<Going?>(null)
    /** Onde está, na tela, a miniatura desta câmera: a que tem o foco, se houver duas. */
    internal fun box(id: String) = spots.filter { it.id == id && it.seen }.maxByOrNull { it.focused }?.box
    /** A tela cheia já cobre a inicial, ou a pessoa voltou dela. */
    fun landed() { val g = going ?: return; going = null; if (!g.started) release(g.id) }

    private val main = Handler(Looper.getMainLooper())
    private val all = HashMap<String, Preview>()
    private val spots = ArrayList<Spot>()
    private val looks = HashMap<String, Look>()
    private var onStage = false
    private var covered = false
    private var listening = false

    /** O que esta TV aguenta sem que a navegação sinta: ver docs-dev/cameras-na-tela-inicial.md, com as medidas. */
    internal class Room(val lively: Int, val most: Int, val light: Int, val biggest: Int)
    internal var room: Room = run {
        val m = hub.app.getSystemService(ActivityManager::class.java); val i = ActivityManager.MemoryInfo().also { m.getMemoryInfo(it) }
        val weak = m.isLowRamDevice || i.totalMem < 1_500L * 1_048_576 || Runtime.getRuntime().availableProcessors() <= 2
        when {
            // Sem um decodificador que rode no processador, a miniatura ocuparia o circuito de vídeo: só a câmera em foco.
            Eye.soft("video/avc") == null -> Room(1, 1, 1920 * 1088, 2688 * 1520)
            weak -> Room(2, 6, 720 * 480, 1920 * 1088)
            else -> Room(4, 9, 1280 * 720, 2688 * 1520)
        }
    }
    /** Quantas conversas estão abertas agora, para os testes. */
    internal val open: Int get() = looks.size
    internal fun look(id: String) = looks[id]?.facts()

    // ---- O que a tela pede ----

    fun of(id: String): Preview = all.getOrPut(id) {
        Preview(id).also { p ->
            hub.scope.launch {
                val s = withContext(Dispatchers.IO) { Stills.read(hub.app, id) } ?: return@launch
                if (p.front == null) { p.front = s.first.asImageBitmap(); p.any = true; p.seen = s.second; p.tick.intValue++ }
            }
        }
    }

    fun add(s: Spot) { spots += s; listen(); later() }
    fun drop(s: Spot) { spots -= s; later() }
    /** Um cartão andou, entrou ou saiu da tela, ou ganhou o foco. */
    fun moved() = later()

    /** A câmera que está passando da miniatura para a tela cheia, e até quando a conversa dela pode ficar aberta com a tela inicial fora. */
    private var held: String? = null
    private var heldUntil = 0L
    /** Desligado só nos testes, para comparar com o que era. */
    internal var hands = true

    /**
     * A pessoa abriu esta câmera. A conversa que já traz a imagem da miniatura continua, com todos os quadros, e é ela que aparece na
     * tela cheia até a imagem nítida chegar por outra conversa. Verdadeiro se há imagem ao vivo para mostrar já.
     * Só vale para uma conversa que já existia: abrir uma aqui atrasaria a que importa.
     */
    fun hold(id: String): Boolean {
        if (!hands) return false
        val l = looks[id]?.takeIf { it.isAlive } ?: return false
        if (held != id) { held?.let { looks.remove(it)?.end() }; held = id; heldUntil = SystemClock.elapsedRealtime() + HOLD }
        l.stay(1_280)
        if (looks.isNotEmpty()) { main.removeCallbacks(pulse); main.postDelayed(pulse, 1_000) }
        later(HOLD + 200)
        return l.lively
    }

    /** A imagem nítida chegou, a câmera só aceita uma conversa por vez ou a tela cheia fechou: a da miniatura termina. */
    fun release(id: String) { if (held != id) return; held = null; if (onStage && !covered) { looks[id]?.go(); later() } else looks.remove(id)?.end() }
    /** A conversa guardada desta câmera continua trazendo imagem agora? */
    fun streams(id: String): Boolean = held == id && looks[id]?.lively == true

    /** A tela inicial está na frente, ou deixou de estar. Ao sair, tudo para na hora: o próximo a precisar da câmera pode ser a tela cheia. */
    fun stage(on: Boolean) { if (onStage == on) return; onStage = on; if (on) later() else settle() }
    /** Algo cobre a tela inicial: o modo calmo ou outra tela do launcher. */
    fun cover(on: Boolean) { if (covered == on) return; covered = on; if (on) settle() else later() }

    /** Uma imagem que veio de outro lugar, como a câmera em tela cheia. */
    fun keep(id: String, b: Bitmap) {
        val p = of(id)
        p.front = b.asImageBitmap(); p.any = true; p.seen = System.currentTimeMillis(); p.tick.intValue++
        // Se ela abriu, a senha está certa.
        p.refused = null; if (p.mood.trouble) p.mood = Mood.REST
        hub.scope.launch(Dispatchers.IO) { Stills.keep(hub.app, id, b) }
    }

    private fun listen() {
        if (listening) return
        listening = true
        hub.scope.launch {
            hub.store.config.map { it.cameras to it.cameraLive }.distinctUntilChanged().collect { (cams, _) ->
                val ids = cams.map { it.id }
                (all.keys - ids.toSet()).toList().forEach { all.remove(it) }
                withContext(Dispatchers.IO) { Stills.sweep(hub.app, ids) }
                settle()
            }
        }
    }

    // ---- Quem fica ao vivo ----

    private val settling = Runnable { settle() }
    private fun later(ms: Long = 160) { main.removeCallbacks(settling); main.postDelayed(settling, ms) }

    private data class Wish(val cam: Camera, val focused: Boolean, val rank: Float, val wide: Int)
    private fun settle() {
        main.removeCallbacks(settling)
        val c = hub.store.now
        val now = SystemClock.elapsedRealtime()
        val up = if (!onStage || covered || !c.cameraLive) emptyList() else spots.filter { it.seen }.groupBy { it.id }.mapNotNull { (id, s) -> c.cameras.firstOrNull { it.id == id }?.let { cam -> Wish(cam, s.any { it.focused }, s.minOf { it.rank }, s.maxOf { it.wide }) } }
            .sortedWith(compareBy({ !it.focused }, { it.rank }))
        // As que não respondem não gastam a vez de ninguém.
        var lively = 0; var count = 0
        for ((cam, _, _, wide) in up) {
            val p = of(cam.id)
            val stamp = stamp(cam)
            if (p.refused == stamp && now - p.refusedAt < 600_000) { p.mood = Mood.LOCKED; looks.remove(cam.id)?.end(); continue }
            // Além do limite, só até ter uma primeira imagem para mostrar.
            if (count >= room.most && p.any || p.tooBig == stamp) { looks.remove(cam.id)?.end(); continue }
            val whole = !p.mood.trouble && lively < room.lively
            if (!p.mood.trouble) { count++; if (whole) lively++ }
            val old = looks[cam.id]?.takeIf { it.isAlive && it.stamp == stamp } ?: run { looks.remove(cam.id)?.end(); Look(cam, p, stamp).also { looks[cam.id] = it; it.start() } }
            old.aim(whole, cam.lens, wide); old.idle = 0L
        }
        if (looks.isNotEmpty()) { main.removeCallbacks(pulse); main.postDelayed(pulse, 1_000) }
        val wanted = up.map { it.cam.id }.toSet()
        if (held != null && now > heldUntil) held = null
        for (id in looks.keys.filter { it !in wanted && it != held }) {
            val l = looks.getValue(id)
            // Rolar a tela e voltar não pode custar uma conversa nova. Sair dela encerra tudo.
            val patient = onStage && !covered && c.cameraLive && c.cameras.any { it.id == id }
            if (l.idle == 0L) l.idle = now
            if (!patient || now - l.idle > 6_000) { looks.remove(id); l.end() } else { l.aim(false, l.lens, l.wide); later(6_200) }
        }
    }

    /** De segundo em segundo, confere se as que se dizem ao vivo continuam recebendo imagem. */
    private val pulse: Runnable = object : Runnable { override fun run() { if (looks.isEmpty()) return; looks.values.forEach { it.check() }; main.postDelayed(this, 1_000) } }

    private fun stamp(c: Camera) = listOf(c.url, c.lowUrl, c.transport).joinToString("\n")

    /**
     * As imagens que chegaram desde a última pintura. Todas entram na tela juntas, no máximo dez vezes por segundo: com quatro
     * câmeras ao vivo, a TV pinta a tela inicial tantas vezes quanto com uma.
     */
    private val fresh = LinkedHashMap<Look, Pair<ImageBitmap, Mood>>()
    private var hung = 0L
    private var due = false
    private val hanger = Runnable {
        val all = synchronized(fresh) { due = false; hung = SystemClock.uptimeMillis(); fresh.toList().also { fresh.clear() } }
        for ((l, x) in all) l.put(x.first, x.second)
    }
    private fun hang(l: Look, img: ImageBitmap, m: Mood) = synchronized(fresh) {
        fresh[l] = img to m
        if (!due) { due = true; main.postDelayed(hanger, (hung + 100 - SystemClock.uptimeMillis()).coerceIn(0, 100)) }
    }

    // ---- A conversa com uma câmera ----

    private companion object {
        /** O maior tempo que a conversa da miniatura espera a imagem nítida em tela cheia. */
        const val HOLD = 45_000L
    }

    private inner class Look(private val cam: Camera, private val p: Preview, val stamp: String) : Thread("FG miniatura") {
        @Volatile private var live = true
        @Volatile private var session: RtpSession? = null
        @Volatile private var whole = false
        @Volatile var lens = cam.lens; private set
        @Volatile var wide = 0; private set
        @Volatile private var eye: Eye? = null
        @Volatile private var got = false
        var idle = 0L
        private val naps = Object()

        fun facts() = eye?.let { "${it.w}x${it.h} por ${it.name.ifEmpty { "circuito de vídeo" }}, recebidos ${it.fed}, pintados ${it.painted}, pulados ${it.falls}, maior atraso ${it.worst} ms, ${if (it.all && !it.heavy) "todos os quadros" else "só inteiros"}" }

        fun aim(whole: Boolean, lens: com.fglauncher.app.core.Lens, wide: Int) {
            if (grown) return
            this.whole = whole; this.lens = lens; this.wide = wide
            eye?.let(::set)
        }
        private var before = -1; private var changed = SystemClock.elapsedRealtime(); private var seconds = 0
        /**
         * Uma imagem parada não pode continuar dizendo que é ao vivo: três segundos sem nada novo e o ponto vermelho sai. Uma câmera que
         * manda menos de um quadro por segundo ganha o dobro.
         */
        fun check() {
            val fed = eye?.fed ?: 0; val now = SystemClock.elapsedRealtime(); seconds++
            if (fed != before) { before = fed; changed = now; return }
            val slow = seconds > 5 && fed < seconds
            if (now - changed >= (if (slow) 6_000 else 2_900) && p.mood == Mood.LIVE) { p.seen = System.currentTimeMillis() - (now - changed); p.mood = Mood.WAKING }
        }
        /** Está recebendo imagem agora. */
        val lively: Boolean get() = isAlive && got && p.mood == Mood.LIVE

        /** Em tela cheia: todos os quadros, sem esperar a vez, do tamanho que a câmera mandar. */
        @Volatile private var grown = false
        fun stay(wide: Int) { grown = true; this.whole = true; this.wide = maxOf(this.wide, wide); eye?.let(::set) }
        fun go() { grown = false }
        private fun set(e: Eye) { e.all = whole; e.lens = lens; e.need = wide; e.every = if (grown) 30 else 90 }

        fun end() {
            if (!live) return
            live = false
            if (!p.mood.trouble) p.mood = Mood.REST
            if (got) p.seen = System.currentTimeMillis()
            // Quem vai abrir esta câmera em seguida espera este adeus: as baratas só têm uma vaga.
            val door = Doors.closing(Doors.of(cam.url))
            thread(name = "FG miniatura tchau") { try { session?.leave(); synchronized(naps) { naps.notifyAll() } } finally { door() } }
        }

        private fun nap(ms: Long) { val end = SystemClock.elapsedRealtime() + ms; synchronized(naps) { while (live) { val left = end - SystemClock.elapsedRealtime(); if (left <= 0) return; runCatching { naps.wait(left) } } } }
        private fun say(f: () -> Unit) { main.post { if (live) f() } }
        private fun feel(m: Mood) = say { if (p.mood != m) { p.mood = m; later() } }

        override fun run() {
            // Abaixo da interface: numa TV cheia de trabalho, quem espera é a miniatura. Um degrau antes do grupo dos serviços
            // de fundo, a que o Android dá só as sobras de um núcleo, mesmo com os outros parados.
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND - 1) }
            val roads = listOf(cam.lowUrl, cam.url).filter { it.isNotBlank() }.map(Rtsp::tidy).distinct().flatMap { u -> Way.order(cam).map { it.udp }.distinct().map { u to it } }
            if (roads.isEmpty()) { feel(Mood.BLIND); return }
            say { if (p.mood == Mood.REST) p.mood = Mood.WAKING }
            var falls = 0
            while (live) {
                val (url, udp) = roads[p.road % roads.size]
                Doors.await(Doors.of(url), 1_500)
                if (!live) return
                got = false
                val e = watch(url, udp)
                // Uma imagem que ainda esperava a vez não pode dizer "ao vivo" depois do fim.
                synchronized(fresh) { fresh.remove(this) }
                if (!live) return
                // Já em tela cheia, quem insiste é a outra conversa: esta não disputa a vaga com ela.
                if (grown) { say { p.mood = Mood.WAKING }; return }
                when {
                    e is Eye.TooBig -> { say { p.tooBig = stamp; p.mood = Mood.REST }; return }
                    got -> { falls = 0; say { if (p.mood == Mood.LIVE) p.seen = System.currentTimeMillis(); p.mood = Mood.WAKING }; nap(1_200) }
                    e is RtpSession.Refused && e.code in setOf(401, 403) -> { say { p.refused = stamp; p.refusedAt = SystemClock.elapsedRealtime(); p.mood = Mood.LOCKED; later() }; return }
                    else -> {
                        // Quem nem atende não vai atender por outro caminho.
                        falls = if (session?.reached == true) falls + 1 else (falls / roads.size + 1) * roads.size
                        if (session?.reached == true) p.road++
                        if (falls % roads.size == 0) { feel(if (session?.reached == true) Mood.BLIND else Mood.AWAY); nap((6_000L shl (falls / roads.size - 1).coerceAtMost(3)).coerceAtMost(45_000)) } else nap(250)
                    }
                }
            }
        }

        /** Fica aqui enquanto a câmera mandar imagem. Devolve por que parou. */
        private fun watch(url: String, udp: Boolean): Throwable? {
            p.tries++
            var kept = SystemClock.elapsedRealtime()
            val e = Eye(room.light, room.biggest) { b -> show(b); val now = SystemClock.elapsedRealtime(); if (now - kept > 180_000) { kept = now; store(b) } }
            e.hold = { !grown && Fluid.busy(280) }
            set(e); eye = e
            val s = runCatching { RtpSession(url, udp, e::type, e::unit) }.getOrElse { return it }
            session = s
            if (!live) return null
            val dog = Runnable { if (!got) thread { s.leave() } }
            main.postDelayed(dog, 18_000)
            val end = runCatching { s.run() }.exceptionOrNull()
            main.removeCallbacks(dog)
            if (got) e.front?.let(::store)
            e.close()
            return end
        }

        /** Guarda a imagem, a não ser que a câmera tenha acabado de ser removida. */
        private fun store(b: Bitmap) { if (hub.store.now.cameras.any { it.id == cam.id }) Stills.keep(hub.app, cam.id, b) }

        private fun show(b: Bitmap) {
            got = true
            val e = eye ?: return
            val m = if (e.all && !e.heavy) Mood.LIVE else Mood.SLOW
            if (grown) main.post { put(b.asImageBitmap(), Mood.LIVE) } else hang(this, b.asImageBitmap(), m)
        }
        /** Na linha da tela: troca a imagem do cartão. */
        fun put(img: ImageBitmap, m: Mood) {
            if (!live) return
            p.front = img; p.tick.intValue++
            if (!p.any) { p.any = true; later() }
            if (m == Mood.SLOW) p.seen = System.currentTimeMillis()
            if (p.mood != m) { p.mood = m; later() }
        }
    }
}
