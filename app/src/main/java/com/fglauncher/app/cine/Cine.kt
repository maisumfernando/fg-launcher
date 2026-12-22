package com.fglauncher.app.cine

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.util.Log
import android.view.Surface
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.ui.CineWindows
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** O que o celular conta sobre a câmera dele. */
data class CineCamera(
    val ready: Boolean = false,
    val mode: String = "",
    val format: String = "",
    /** O disparador fotografa em vez de gravar. */
    val photo: Boolean = false,
    val recording: Boolean = false,
    val paused: Boolean = false,
    val seconds: Int = 0,
    val busy: Boolean = false,
    val look: String = "",
    /** Este modo aceita perfil de cor. */
    val looks: Boolean = false,
    val mic: Boolean = false,
    val mirrored: Boolean = false,
)

data class CineLook(val id: String, val name: String)

/** Um celular que quer se apresentar: as duas telas mostram o mesmo número. */
class CineAsk(val name: String, val code: String, private val answer: (Boolean) -> Unit) {
    /** Já dissemos sim daqui; falta o celular. */
    val agreed = MutableStateFlow(false)
    fun yes() { agreed.value = true; answer(true) }
    fun no() = answer(false)
}

enum class CineWhere { NONE, FULL, FLOAT }

/** Por que não há imagem agora, quando deveria haver. */
enum class CineTrouble { NONE, LOST, CLOSED, HELD, STUCK }

/** Tudo o que as telas mostram. */
data class CineState(
    /** O celular na linha. */
    val phone: Peer? = null,
    val camera: CineCamera = CineCamera(),
    val looks: List<CineLook> = emptyList(),
    val ask: CineAsk? = null,
    val where: CineWhere = CineWhere.NONE,
    val size: Pair<Int, Int>? = null,
    /** A imagem está na tela. */
    val picture: Boolean = false,
    val sound: Boolean = false,
    val trouble: CineTrouble = CineTrouble.NONE,
    val reason: String = "",
    val phones: List<Peer> = emptyList(),
)

/**
 * A câmera do FG Cine nesta TV. O celular chama assim que o aplicativo abre; a TV oferece, e a imagem só começa a vir quando
 * alguém aceita. Tudo corre pela rede da casa, cifrado, e só com celulares autorizados uma vez, com um número igual nas duas
 * telas.
 */
class Cine(private val hub: Hub) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store = Phones(hub.app)
    private val _state = MutableStateFlow(CineState(phones = store.all()))
    val state: StateFlow<CineState> = _state

    private var server: ServerSocket? = null
    private var ear: DatagramSocket? = null
    private var lock: WifiManager.MulticastLock? = null
    private var watch: Job? = null
    private val services by lazy { hub.app.getSystemService(NsdManager::class.java) }
    private var sign: NsdManager.RegistrationListener? = null

    @Volatile private var line: Meeting? = null
    /** Quem fala com o celular não pode travar a tela nem trocar a ordem dos recados. */
    private val mouth = Executors.newSingleThreadExecutor { r -> Thread(r, "fg-cine-fala").apply { isDaemon = true } }
    @Volatile private var surface: Surface? = null
    private var idle: Job? = null

    private val video = CineVideo(
        needKey = { say("key") },
        onPicture = { _state.update { it.copy(picture = true, trouble = CineTrouble.NONE, reason = "") } },
        onStuck = { trouble(CineTrouble.STUCK, t("Esta TV não conseguiu abrir o vídeo do celular.")) },
    )
    private val sound = CineSound(hub.app) { howl ->
        _state.update { it.copy(sound = false) }
        say("sound", "on" to false)
        hub.toast(if (howl) t("O som voltou para o microfone e começou a apitar. Desliguei. Use um fone na TV.") else t("O fone saiu da TV. O som da câmera foi desligado."))
    }

    // ---- Ligar e desligar ----

    /** Fica à espera do celular. Parado, não gasta nada: são duas portas abertas só para a rede da casa. */
    fun start() {
        if (server != null) return
        val s = (TvLink.PORT..TvLink.PORT + 5).firstNotNullOfOrNull { p -> runCatching { ServerSocket().apply { reuseAddress = true; receiveBufferSize = TvLink.RECEIVE_ROOM; bind(InetSocketAddress(p)) } }.getOrNull() } ?: return
        server = s
        scope.launch { while (!s.isClosed) { val c = runCatching { s.accept() }.getOrNull() ?: break; launch { runCatching { greet(c) }.onFailure { Log.i(TAG, "FG Cine: $it") }; runCatching { c.close() } } } }
        lock = runCatching { hub.app.getSystemService(WifiManager::class.java).createMulticastLock("fg-cine").apply { setReferenceCounted(false); acquire() } }.getOrNull()
        ear = runCatching { DatagramSocket(null).apply { reuseAddress = true; bind(InetSocketAddress(TvLink.PORT)) } }.getOrNull()?.also { d -> scope.launch { listen(d, s.localPort) } }
        watch = hub.scope.launch { hub.net.now.map { it.ip }.distinctUntilChanged().collect { announce(if (it.isEmpty()) 0 else s.localPort) } }
    }

    fun stop() {
        watch?.cancel(); watch = null
        announce(0)
        runCatching { server?.close() }; server = null
        runCatching { ear?.close() }; ear = null
        runCatching { lock?.release() }; lock = null
        hangUp()
    }

    private fun listen(d: DatagramSocket, port: Int) {
        val buffer = ByteArray(128)
        while (!d.isClosed) {
            val p = DatagramPacket(buffer, buffer.size)
            if (runCatching { d.receive(p) }.isFailure) break
            if (String(p.data, 0, p.length) != TvLink.CALL || !p.address.atHome()) continue
            val answer = TvLink.answer(store.me, port).toByteArray()
            runCatching { d.send(DatagramPacket(answer, answer.size, p.socketAddress)) }
        }
    }

    private fun announce(port: Int) {
        sign?.let { runCatching { services.unregisterService(it) } }
        sign = null
        if (port == 0) return
        val me = store.me
        val listener = object : NsdManager.RegistrationListener {
            override fun onRegistrationFailed(i: NsdServiceInfo, code: Int) = Unit
            override fun onUnregistrationFailed(i: NsdServiceInfo, code: Int) = Unit
            override fun onServiceRegistered(i: NsdServiceInfo) = Unit
            override fun onServiceUnregistered(i: NsdServiceInfo) = Unit
        }
        runCatching { services.registerService(NsdServiceInfo().apply { serviceName = me.name.take(40); serviceType = TvLink.SERVICE; setPort(port); setAttribute("id", me.id); setAttribute("name", me.name.take(60)) }, NsdManager.PROTOCOL_DNS_SD, listener); sign = listener }
    }

    // ---- Apresentação ----

    private fun greet(socket: Socket) {
        if (!socket.inetAddress.atHome()) return
        val m = Greeting.asTv(socket, store.me, store::secretOf)
        val new = !m.trusted
        if (new && !pair(m)) return
        store.save(m.peer, if (new) m.secret else null)
        _state.update { it.copy(phones = store.all()) }
        talk(m, new)
    }

    /** O celular pediu para ser autorizado. Espera o sim dos dois lados. */
    private fun pair(m: Meeting): Boolean {
        m.wire.patience(PAIR_MS)
        // Um celular que só estava procurando a TV de antes desliga sem pedir nada, e ninguém é incomodado.
        if (m.wire.receive().note().kind != "pair") return false
        val mine = CompletableFuture<Boolean>()
        val ask = CineAsk(m.peer.name, m.code) { yes ->
            mouth.execute { runCatching { m.wire.send(Note(if (yes) "accept" else "refuse")) }; if (!yes) m.wire.close() }
            mine.complete(yes)
        }
        _state.value.ask?.no()
        _state.update { it.copy(ask = ask) }
        hub.scope.launch { CineWindows.ask(hub) }
        val theirs = runCatching { m.wire.receive().note().kind == "accept" }.getOrDefault(false)
        val agreed = theirs && runCatching { mine.get(PAIR_MS.toLong(), TimeUnit.MILLISECONDS) }.getOrDefault(false)
        _state.update { if (it.ask === ask) it.copy(ask = null) else it }
        return agreed
    }

    // ---- Conversa ----

    private fun talk(m: Meeting, new: Boolean) {
        // Um celular por vez: quem chega assume.
        line?.wire?.close()
        line = m
        m.wire.patience(PATIENCE_MS)
        val back = _state.value.where != CineWhere.NONE
        _state.update { it.copy(phone = m.peer, camera = CineCamera(), looks = emptyList(), picture = false, trouble = if (back) CineTrouble.NONE else it.trouble, reason = "") }
        val beat = scope.launch { while (true) { delay(2_000); say("ping") } }
        if (back) { if (surface != null) play() } else hub.scope.launch { if (new) open(CineWhere.FULL) else CineWindows.arrived(hub) }
        var bye = false
        try {
            while (!bye) {
                val p = m.wire.receive()
                when (p.type) {
                    Parcel.NOTE -> bye = hear(p.note(), m)
                    Parcel.SETUP -> p.buffer().let { b -> val w = b.short.toInt(); val h = b.short.toInt(); Log.i(TAG, "FG Cine: vídeo de $w por $h"); _state.update { it.copy(size = w to h) }; video.setup(w, h, b.slice()) }
                    Parcel.FRAME -> p.buffer().let { b -> video.frame(b.get().toInt() == 1, b.long, b.slice()) }
                    Parcel.SOUND -> sound.play(p.buffer())
                }
            }
        } catch (e: IOException) {
            Log.i(TAG, "FG Cine: ${e.message}")
        } finally {
            beat.cancel()
            if (line === m) {
                line = null
                sound.stop(); video.stop()
                _state.update { it.copy(phone = null, picture = false, sound = false, camera = CineCamera()) }
                if (_state.value.where != CineWhere.NONE) { trouble(if (bye) CineTrouble.CLOSED else CineTrouble.LOST, ""); hub.scope.launch { giveUp() } }
            }
            m.wire.close()
        }
    }

    /** O celular sumiu com a imagem na tela. Ele costuma voltar em segundos; se não voltar, a janela se fecha. */
    private suspend fun giveUp() {
        val why = _state.value.trouble
        delay(if (why == CineTrouble.CLOSED) 6_000 else 30_000)
        if (line == null && _state.value.trouble == why) close()
    }

    private fun hear(n: Note, m: Meeting): Boolean {
        when (n.kind) {
            "state" -> _state.update {
                it.copy(camera = CineCamera(n.flag("ready"), n["mode"].orEmpty(), n["format"].orEmpty(), n.flag("photo"), n.flag("rec"), n.flag("paused"), n.int("s"), n.flag("busy"), n["look"].orEmpty(), n.flag("looks"), n.flag("mic"), n.flag("mirror")))
            }
            "looks" -> _state.update { it.copy(looks = (0 until n.int("n").coerceIn(0, 300)).mapNotNull { i -> CineLook(n["i$i"] ?: return@mapNotNull null, n["n$i"].orEmpty()) }) }
            "show" -> hub.scope.launch { open(CineWhere.FULL) }
            "hold" -> { _state.update { it.copy(picture = false) }; trouble(CineTrouble.HELD, n["why"].orEmpty()) }
            "mute" -> { sound.stop(); _state.update { it.copy(sound = false) }; hub.toast(n["why"].orEmpty()) }
            "forget" -> { store.forget(m.peer.id); _state.update { it.copy(phones = store.all()) }; return true }
            "bye" -> return true
        }
        return false
    }

    private fun trouble(kind: CineTrouble, reason: String) { _state.update { it.copy(trouble = kind, reason = reason) } }

    private fun say(kind: String, vararg fields: Pair<String, Any?>) {
        val m = line ?: return
        mouth.execute { runCatching { m.wire.send(Note.of(kind, *fields)) } }
    }

    // ---- O que a pessoa manda ----

    /** Abre a imagem em tela cheia ou na janela pequena. Passar de uma para a outra não corta o vídeo. */
    fun open(where: CineWhere) {
        if (where == CineWhere.NONE) return close()
        val before = _state.value.where
        if (where == CineWhere.FLOAT && !CineWindows.canFloat(hub)) { CineWindows.needPermission(hub); return }
        _state.update { it.copy(where = where) }
        if (where == CineWhere.FLOAT) CineWindows.float(hub) else CineWindows.full(hub)
        // A janela pequena só sai quando a tela cheia já recebe a imagem (attach). Se ela não abrir, sai assim mesmo.
        if (where == CineWhere.FULL && before == CineWhere.FLOAT) hub.scope.launch { delay(2_500); if (_state.value.where == CineWhere.FULL) CineWindows.closeFloat() }
    }

    /** Fecha a imagem. O celular continua conectado, e um toque a traz de volta. */
    fun close() {
        _state.update { it.copy(where = CineWhere.NONE, picture = false, trouble = CineTrouble.NONE, reason = "") }
        CineWindows.closeFloat()
        if (_state.value.sound) setSound(false)
    }

    /** O lugar da tela onde a imagem aparece. Ao trocar de janela, o novo chega antes de o antigo sair. */
    fun attach(s: Surface) {
        idle?.cancel()
        val first = surface == null
        surface = s
        video.show(s)
        if (_state.value.where == CineWhere.FULL) hub.scope.launch { CineWindows.closeFloat() }
        if (first) play()
    }

    fun detach(s: Surface) {
        if (surface !== s) { video.settle(); return }
        surface = null
        video.show(null)
        video.settle()
        // A janela pode estar só trocando de lugar: espera um instante antes de mandar o celular parar.
        idle = scope.launch { delay(700); if (surface == null) { say("stop"); video.stop(); _state.update { it.copy(picture = false, size = null) } } }
    }

    private fun play() {
        if (line == null) return
        _state.update { it.copy(trouble = CineTrouble.NONE, reason = "") }
        Log.i(TAG, "FG Cine: pedindo a imagem (em pé: ${CineVideo.takesTall})")
        say("play", "tall" to CineVideo.takesTall)
    }

    /** Pede a imagem de novo, depois de uma pausa ou de um erro. */
    fun retry() = play()

    fun shutter() = say("record")
    fun look(id: String) = say("look", "id" to id)
    fun mirror(on: Boolean) = say("mirror", "on" to on)

    /** Há um fone na TV? Sem ele, o som voltaria para o microfone. */
    val hasEars: Boolean get() = sound.ears() != null

    /** @param sure a pessoa garante que está de fone, mesmo que a TV não o enxergue. @return falso se falta um fone. */
    fun setSound(on: Boolean, sure: Boolean = false): Boolean {
        if (on && !sound.start(sure)) return false
        if (!on) sound.stop()
        _state.update { it.copy(sound = on) }
        say("sound", "on" to on)
        return true
    }

    fun forget(id: String) {
        if (_state.value.phone?.id == id) say("forget")
        store.forget(id)
        _state.update { it.copy(phones = store.all()) }
    }

    private fun hangUp() { line?.let { m -> mouth.execute { runCatching { m.wire.send(Note("bye")) }; m.wire.close() } }; hub.scope.launch { close() } }

    private companion object {
        const val TAG = "FG"
        const val PAIR_MS = 90_000
        const val PATIENCE_MS = 7_000
    }
}
