package com.fglauncher.app.system

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaCodecList
import android.media.MediaRouter
import android.net.TrafficStats
import android.os.Build
import android.os.Debug
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.UiEvent
import com.fglauncher.app.core.Diag
import com.fglauncher.app.core.Herald
import com.fglauncher.app.core.Range
import com.fglauncher.app.core.Stats
import com.fglauncher.app.core.t
import com.fglauncher.app.ui.StatsBadge
import com.fglauncher.app.ui.StatsCard
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * As estatísticas do que está passando. O painel e a saída de som qualquer aplicativo pode ver. O tamanho do vídeo, o formato dele e o do som moram
 * nos relatórios de diagnóstico do Android, que pedem uma licença à parte ("DUMP"). Ela é dada uma vez, com a depuração ligada só naquele minuto, e
 * continua valendo com ela desligada. Sem a licença, esses campos não aparecem. Nada sai da TV, e fora do painel e do aviso nada disto roda.
 */
class Nerd(private val hub: Hub) {
    private val state = MutableStateFlow(Stats())
    val now: StateFlow<Stats> = state
    val allowed: Boolean get() = hub.app.checkSelfPermission(DUMP) == PackageManager.PERMISSION_GRANTED

    // ---- Na tela ----

    private var card: OverlayWindow? = null
    private var badge: OverlayWindow? = null
    private var reading: Job? = null
    val open: Boolean get() = card != null
    /** O Voltar fecha o painel: dentro do launcher ele é uma janela comum, e por cima dos outros aplicativos quem ouve o botão é o assistente. */
    val backs: Boolean get() = card == null || HelperService.instance != null
    /** O aviso do vídeo está na tela. */
    val telling: Boolean get() = badge != null

    /** O mesmo botão abre e fecha. */
    fun toggle() {
        if (card != null) { close(); return }
        dismiss()
        // Dentro do launcher também: ali ele mostra o que a TV aceita.
        card = Floats.open(hub, place = { gravity = corner(Gravity.TOP or Gravity.START); x = edge(); y = edge() }) { StatsCard(hub) }
        if (card == null) { if (MainActivity.visible) hub.events.tryEmit(UiEvent.Show { StatsCard(hub) }) else { Actions.needHelper(hub); return } }
        read(card == null)
    }

    /** O canto que a pessoa escolheu, ou o de sempre. */
    private fun corner(usual: Int) = when (hub.store.now.statsSpot) { "topleft" -> Gravity.TOP or Gravity.LEFT; "topright" -> Gravity.TOP or Gravity.RIGHT; "bottomleft" -> Gravity.BOTTOM or Gravity.LEFT; "bottomright" -> Gravity.BOTTOM or Gravity.RIGHT; else -> usual }

    /** O canto mudou com o painel aberto: ele reabre no lugar novo. */
    fun moved() { if (card != null) { close(); toggle() } }

    private fun edge() = (hub.app.resources.displayMetrics.widthPixels * 0.03f).toInt()

    private fun read(brief: Boolean = false) {
        reading?.cancel()
        reading = hub.scope.launch {
            begin()
            try { val from = SystemClock.elapsedRealtime(); while (isActive && (!brief || SystemClock.elapsedRealtime() - from < 30_000)) { state.value = look(); delay(EVERY) } }
            finally { end() }
        }
    }

    fun close() { reading?.cancel(); reading = null; card?.close(); card = null }
    private fun dismiss() { if (badge != null) android.util.Log.i("FG", "aviso do vídeo: saiu"); badge?.close(); badge = null; herald.closed() }

    /** Voltar fecha o painel ou o aviso, antes de chegar ao vídeo. */
    fun key(e: KeyEvent): Boolean {
        if (card == null && badge == null || e.keyCode != KeyEvent.KEYCODE_BACK) { note(e); return false }
        if (e.action == KeyEvent.ACTION_UP) { if (badge != null) dismiss() else close() }
        return true
    }

    // ---- O aviso ao começar um vídeo ----

    /** Quem decide quando ele aparece, muda e sai: ver [Herald]. Aqui só se olha a tela, e só enquanto pode haver novidade. */
    private var herald = Herald()
    private var on = false; private var watching: Job? = null
    /** O último OK, e em que aplicativo: ele costuma vir antes do som, quando ainda não se olha nada. */
    private var pick = -1L; private var pickIn: String? = null
    private var tries = 0; private var checks = 0; private var doubts = 0; private var until = 0L
    private val nudge = Channel<Unit>(Channel.CONFLATED)
    /** Só para quem ligou, e só com som tocando: sem isso, nada disto roda. */
    fun watch() {
        hub.scope.launch {
            combine(hub.vigil.music, Notices.playing, hub.store.config) { m, p, c -> Triple(c.statsBanner && (m || p?.playing == true), p?.let { it.pkg + "|" + it.title + "|" + it.playing }.orEmpty(), c.statsBanner) }.distinctUntilChanged().collect { (go, _, _) ->
                if (go && !on) herald = Herald(hub.app.packageName, HelperService.instance == null).also { if (pick >= 0) it.chosen(pick, pickIn) }
                on = go
                if (go) wake() else { watching?.cancel(); watching = null }
            }
        }
    }

    /** Algo mudou: um som, um nome, um OK. Olha-se de novo, primeiro depressa e depois cada vez menos. */
    private fun wake(from: Int = 0) {
        if (!on || !allowed) return
        tries = minOf(tries, from); checks = 0; until = SystemClock.elapsedRealtime() + SEEK
        if (watching?.isActive == true) { nudge.trySend(Unit); return }
        watching = hub.scope.launch { try { while (true) { val rest = pace() ?: break; withTimeoutOrNull(rest) { nudge.receive() }; step() } } finally { dismiss() } }
    }

    /** Daqui a quanto olhar de novo. Nulo: nada a esperar, até algo mudar. */
    private fun pace(): Long? = when {
        herald.up -> 700
        herald.reading -> if (herald.calm) 1_500 else 450
        herald.doubting && doubts++ < 8 -> 600
        herald.told != null && !herald.left -> { doubts = 0; CHECKS.getOrNull(checks++) }
        SystemClock.elapsedRealtime() > until -> null
        else -> LOOKS[minOf(tries++, LOOKS.lastIndex)]
    }

    private suspend fun step() {
        if (card != null) { dismiss(); return }
        val pkg = if (MainActivity.visible) null else front(); val p = Notices.playing.value?.takeIf { it.pkg == pkg }
        // Depois do aviso dado, basta conferir se os quadros ainda são os mesmos: uma pergunta leve, no lugar de quatro.
        val old = herald.told
        if (!herald.up && old != null && p?.playing != false && herald.follows(pkg, p?.title.orEmpty())) {
            val f = withContext(Dispatchers.IO) { herald.layer?.let { dump("SurfaceFlinger", "--latency", it)?.let(Diag::fps) } }
            if (f != null && Herald.steady(f) != null && Herald.steady(f) == Herald.steady(old.fps)) return
        }
        var layer: String? = null
        val s = if (pkg == null || !coding()) null else withContext(Dispatchers.IO) { look(herald.from) { layer = it } }.takeIf { layer != null }
        val say = herald.see(SystemClock.uptimeMillis(), Herald.Look(pkg, p?.title.orEmpty(), if (p == null) Herald.Voice.SILENT else if (p.playing) Herald.Voice.PLAYING else Herald.Voice.STILL, layer, s))
        if (com.fglauncher.app.BuildConfig.DEBUG) android.util.Log.d("FG", "olhada: ${SystemClock.uptimeMillis() % 100_000} ${if (herald.calm) "sozinho" else "escolhido"} ${p?.playing} ${p?.title} camada=${layer?.takeLast(24)} ${s?.short()} fps=${s?.fps}")
        when (say) {
            is Herald.Say.Show -> {
                state.value = say.stats
                if (badge == null) badge = Floats.open(hub, place = { gravity = corner(Gravity.TOP or Gravity.CENTER_HORIZONTAL); if (hub.store.now.statsSpot.isNotEmpty()) x = edge(); y = edge() }) { StatsBadge(hub) }
                android.util.Log.i("FG", "aviso do vídeo: ${say.stats.short()}")
            }
            is Herald.Say.Drop -> dismiss()
            is Herald.Say.Nothing -> Unit
        }
    }

    /** Um OK pode ter aberto um vídeo, e Voltar, fechado um. Só quem sabe disso distingue o vídeo escolhido da amostra que toca sozinha na lista. */
    private fun note(e: KeyEvent) {
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) pressed(e.keyCode)
    }

    /** O mesmo, com a tecla que veio do celular ou com o clique do ponteiro, que faz o papel do OK. */
    fun pressed(code: Int) {
        if (MainActivity.visible) { pick = -1; herald.away(); return }
        // A mesma hora em que o Android anota os quadros.
        val now = SystemClock.uptimeMillis()
        when (code) {
            KeyEvent.KEYCODE_BACK -> { pick = -1; if (on) { herald.back(now); wake() } }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_NEXT -> { pick = now; pickIn = front(); if (on) { herald.chosen(now, pickIn); wake(3) } }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> herald.wander(now)
        }
    }

    /** Há um decodificador de vídeo trabalhando? É a pergunta mais barata, e num jogo ou numa música a resposta poupa as outras. */
    private suspend fun coding(): Boolean = withContext(Dispatchers.IO) { dump("media.resource_manager")?.let { t -> Diag.codecs(t).let { l -> l.isEmpty() && "Name:" !in t || l.any(::isVideo) } } ?: true }

    // ---- As leituras ----

    private fun front(): String? = HelperService.instance?.front?.takeIf { it != hub.app.packageName } ?: Notices.playing.value?.pkg.takeIf { !MainActivity.visible } ?: hub.app.packageName.takeIf { com.fglauncher.app.remote.Front.now is com.fglauncher.app.ui.PlayerActivity }

    private var bytes = -1L; private var bytesAt = 0L; private val flow = ArrayDeque<Pair<Long, Long>>()
    private var pacing = false

    private suspend fun begin() = withContext(Dispatchers.IO) { flow.clear(); if (allowed) { dump("SurfaceFlinger", "--timestats", "-clear", "-enable"); pacing = true } }
    private fun end() { if (pacing) { pacing = false; thread { dump("SurfaceFlinger", "--timestats", "-disable") } } }

    /** [whole] recebe a camada do vídeo, quando ele toma a tela inteira: as amostras que tocam sozinhas na tela de escolha ficam num quadro, e não contam. */
    private suspend fun look(from: Long = 0, whole: (String) -> Unit = {}): Stats = withContext(Dispatchers.IO) {
        val pkg = front(); var s = Stats(app = pkg?.let { hub.apps.labelOf(it) }); s = screen(s); s = s.copy(output = route(), mbps = net())
        if (!allowed) return@withContext s
        val flinger = dump("SurfaceFlinger").orEmpty(); val layer = Diag.layers(flinger, pkg ?: hub.app.packageName).firstOrNull() ?: return@withContext s.copy(sound = dump("media.audio_flinger")?.let(Diag::sound))
        if (Diag.fills(flinger, layer)) whole(layer.name)
        val pace = (if (pacing) dump("SurfaceFlinger", "--timestats", "-dump", "-maxlayers", "24") else null)?.let(Diag::pace).orEmpty().filter { Diag.video(it.layer) && Diag.same(it.layer, layer.name) }.maxByOrNull { it.shown }
        val names = dump("media.resource_manager")?.let(Diag::codecs).orEmpty().filter(::isVideo); val codec = names.singleOrNull() ?: names.takeIf { it.map(::codecOf).distinct().size == 1 }?.first()
        val video = codec?.let(::codecOf)
        s.copy(
            width = layer.width, height = layer.height, fps = dump("SurfaceFlinger", "--latency", layer.name)?.let { Diag.fps(it, from * 1_000_000) },
            lost = pace?.lost, shown = pace?.let { it.shown + it.lost }, range = if (video == "Dolby Vision") Range.DOLBY else layer.range,
            video = video, secure = codec?.endsWith(".secure") == true, sound = dump("media.audio_flinger")?.let(Diag::sound),
        )
    }

    private val screens by lazy { hub.app.getSystemService(DisplayManager::class.java) }
    @Suppress("DEPRECATION")
    private fun screen(s: Stats): Stats {
        val d = screens.getDisplay(Display.DEFAULT_DISPLAY) ?: return s; val m = d.mode
        val types = runCatching { if (Build.VERSION.SDK_INT >= 34) m.supportedHdrTypes else d.hdrCapabilities?.supportedHdrTypes }.getOrNull() ?: IntArray(0)
        return s.copy(panelWidth = m.physicalWidth, panelHeight = m.physicalHeight, hertz = m.refreshRate, panelRanges = types.sorted().mapNotNull { RANGES[it] })
    }

    /** Por onde o som está saindo, pelo que o Android escolheu. */
    private fun route(): String? {
        val audio = hub.app.getSystemService(AudioManager::class.java)
        if (Build.VERSION.SDK_INT >= 33) runCatching { audio.getAudioDevicesForAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE).build()).firstOrNull() }.getOrNull()?.let { return named(it) }
        val outs = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter { it.type != AudioDeviceInfo.TYPE_TELEPHONY }
        if (outs.size == 1) return named(outs[0])
        return runCatching { hub.app.getSystemService(MediaRouter::class.java).getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO)?.getName(hub.app)?.toString() }.getOrNull()?.takeIf { it.isNotBlank() }
    }
    private fun named(d: AudioDeviceInfo): String? = when (d.type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> t("Alto-falantes da TV"); AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI ARC"; 29 -> "HDMI eARC"; AudioDeviceInfo.TYPE_HDMI -> "HDMI"
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> t("Saída óptica"); AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> t("Fone com fio")
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 26 -> d.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth"; AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB"; else -> null
    }

    /** Tudo o que a TV baixou nos últimos segundos, de todos os aplicativos: o Android não separa por aplicativo. Os vídeos chegam aos pedaços; a média de meio minuto diz mais que a do instante. */
    private fun net(): Float? {
        val b = TrafficStats.getTotalRxBytes(); if (b == TrafficStats.UNSUPPORTED.toLong()) return null
        val at = SystemClock.elapsedRealtime(); flow += at to b; while (flow.size > 2 && at - flow.first().first > 30_000) flow.removeFirst()
        val (t0, b0) = flow.first(); return if (at - t0 < 4_000) null else ((b - b0) * 8f / (at - t0) / 1000f).takeIf { it >= 0.1f }
    }

    private val all by lazy { runCatching { MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.associate { it.name to it.supportedTypes.toList() } }.getOrDefault(emptyMap()) }
    private fun types(name: String) = all[name] ?: all[name.removeSuffix(".secure")] ?: all[name.removeSuffix(".secure").removeSuffix(".tunneled")] ?: emptyList()
    private fun isVideo(name: String) = types(name).let { l -> if (l.isEmpty()) ".video." in name.lowercase() || Diag.codec(name, l) != null else l.any { it.startsWith("video/") } } && "encoder" !in name.lowercase()
    private fun codecOf(name: String) = Diag.codec(name, types(name))

    // ---- Relatórios ----

    /** Pede um relatório a um serviço do Android. Nulo quando ele recusa. Um serviço ocupado não prende o painel: depois de dois segundos, segue-se sem ele. */
    private fun dump(service: String, vararg args: String): String? = runCatching {
        val (read, write) = ParcelFileDescriptor.createPipe().let { it[0] to it[1] }
        var text = ""; val reader = thread { text = runCatching { ParcelFileDescriptor.AutoCloseInputStream(read).bufferedReader().readText() }.getOrDefault("") }
        val ask = thread { try { runCatching { Debug.dumpService(service, write.fileDescriptor, args) } } finally { runCatching { write.close() } } }
        ask.join(2_500); reader.join(TimeUnit.SECONDS.toMillis(1))
        text.takeIf { it.isNotBlank() && "Permission Denial" !in it.take(200) && "can't dump" !in it.take(200) }
    }.getOrNull()

    /** Para o dono da TV mandar a quem conserta: o que o painel mostrou e os trechos de onde tirou. Fica na TV, junto das capturas, até a pessoa o baixar. */
    suspend fun report(): File? = withContext(Dispatchers.IO) {
        begin(); delay(3_000)
        val s = try { look() } finally { end() }
        fun part(title: String, text: String?) = "\n===== $title =====\n" + (text ?: "(sem resposta)")
        runCatching { File(Actions.shots(hub.app), "estatisticas-${System.currentTimeMillis()}.txt").apply { writeText("$s\n${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n" +
            part("SurfaceFlinger", dump("SurfaceFlinger")) + part("ritmo", dump("SurfaceFlinger", "--timestats", "-dump", "-maxlayers", "24")) + part("decodificadores", dump("media.resource_manager")) + part("som", dump("media.audio_flinger")) + part("tela", dump("display"))) } }.getOrNull()
    }

    companion object {
        const val DUMP = "android.permission.DUMP"
        private const val EVERY = 1_500L
        /** Quando olhar, enquanto não há vídeo: logo, e depois cada vez mais devagar, enquanto ele ainda carrega. E até quando insistir. */
        private val LOOKS = longArrayOf(250, 400, 500, 700, 900, 1_200, 1_500, 2_000)
        private const val SEEK = 18_000L
        /** Depois do aviso, o vídeo ainda pode mudar de 30 para 60 quadros, quase sempre no primeiro minuto. */
        private val CHECKS = longArrayOf(4_000, 6_000, 10_000, 20_000, 30_000, 60_000)
        private val RANGES = mapOf(Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION to "Dolby Vision", Display.HdrCapabilities.HDR_TYPE_HDR10 to "HDR10", Display.HdrCapabilities.HDR_TYPE_HLG to "HLG", 4 to "HDR10+")
    }
}
