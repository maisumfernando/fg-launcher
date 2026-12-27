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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    /** O aviso do vídeo está na tela. */
    val telling: Boolean get() = badge != null

    /** O mesmo botão abre e fecha. */
    fun toggle() {
        if (card != null) { close(); return }
        dismiss()
        // Dentro do launcher também: ali ele mostra o que a TV aceita.
        card = Floats.open(hub, place = { gravity = Gravity.TOP or Gravity.START; x = edge(); y = edge() }) { StatsCard(hub) }
        if (card == null) { if (MainActivity.visible) hub.events.tryEmit(UiEvent.Show { StatsCard(hub) }) else { Actions.needHelper(hub); return } }
        read(card == null)
    }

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
    private fun dismiss() { badge?.close(); badge = null }

    /** Voltar fecha o painel ou o aviso, antes de chegar ao vídeo. */
    fun key(e: KeyEvent): Boolean {
        if (card == null && badge == null || e.keyCode != KeyEvent.KEYCODE_BACK) return false
        if (e.action == KeyEvent.ACTION_UP) { if (badge != null) dismiss() else close() }
        return true
    }

    // ---- O aviso ao começar um vídeo ----

    private var told = ""; private var nameless = false
    /** Só para quem ligou, e só quando há mesmo um vídeo na tela: música não abre aviso nenhum. */
    fun watch() {
        hub.scope.launch {
            combine(hub.vigil.music, Notices.playing, hub.store.config) { on, p, c -> Triple(on && c.statsBanner, p?.takeIf { it.playing }?.let { it.pkg + it.title }.orEmpty(), c.statsBanner) }.distinctUntilChanged().collect { (on, what, _) ->
                waiting?.cancel()
                // O aplicativo que não diz o nome do vídeo só se distingue pelo silêncio entre um e outro.
                if (!on && nameless) told = ""
                if (on && allowed) waiting = launch { announce(what) }
            }
        }
    }
    private var waiting: Job? = null

    /**
     * O vídeo aparece antes de a TV saber tudo sobre ele, e os aplicativos começam com uma imagem pequena, que melhora nos primeiros segundos. O aviso
     * sai assim que há um vídeo na tela inteira, com o que a TV já conta, e se completa e se corrige à vista de quem olha.
     */
    private suspend fun announce(what: String) {
        var pkg: String? = null; var s: Stats? = null
        for (wait in LOOKS) {
            delay(wait)
            pkg = front() ?: continue
            if (pkg + what == told || card != null || MainActivity.visible) return
            if (onScreen(pkg)) { s = look().takeIf { it.width != null || it.video != null }; if (s != null) break }
        }
        if (s == null || pkg == null || front() != pkg || card != null) return
        told = pkg + what; nameless = what.isEmpty(); state.value = s; dismiss()
        val t0 = SystemClock.elapsedRealtime()
        badge = Floats.open(hub, place = { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = edge() }) { StatsBadge(hub) } ?: return
        android.util.Log.i("FG", "aviso do vídeo: ${s.short()}")
        // O vídeo pode mudar ou parar enquanto o aviso está na tela, e isso cancela esta espera: o aviso sai do mesmo jeito.
        try {
            var fresh = t0; var calm = 0
            while (badge != null) {
                delay(1_000); val now = SystemClock.elapsedRealtime()
                if (now - fresh > 5_500 || now - t0 > 15_000 || front() != pkg) break
                // Quando já não falta nada e nada muda, a TV não é mais perguntada.
                if (calm >= 2) continue
                val new = look().let { it.copy(fps = it.fps ?: state.value.fps, video = it.video ?: state.value.video, sound = it.sound ?: state.value.sound, range = it.range ?: state.value.range) }
                if (new.width == null && state.value.width != null) continue
                // A conta de quadros oscila sozinha, e não é novidade que prenda o aviso na tela.
                if (new.copy(fps = null).short() != state.value.copy(fps = null).short() || (new.fps == null) != (state.value.fps == null)) { fresh = now; calm = 0 } else if (new.fps != null && new.video != null && new.sound != null) calm++
                state.value = new
            }
        } finally { dismiss() }
    }

    /** Há um vídeo deste aplicativo na tela inteira? As amostras que tocam sozinhas na tela de escolha ficam num quadro, e não contam. */
    private suspend fun onScreen(pkg: String): Boolean = withContext(Dispatchers.IO) { dump("SurfaceFlinger")?.let { f -> Diag.layers(f, pkg).firstOrNull()?.let { Diag.fills(f, it) } } == true }

    // ---- As leituras ----

    private fun front(): String? = HelperService.instance?.front?.takeIf { it != hub.app.packageName } ?: Notices.playing.value?.pkg.takeIf { !MainActivity.visible } ?: hub.app.packageName.takeIf { com.fglauncher.app.remote.Front.now is com.fglauncher.app.ui.PlayerActivity }

    private var bytes = -1L; private var bytesAt = 0L; private val flow = ArrayDeque<Pair<Long, Long>>()
    private var pacing = false

    private suspend fun begin() = withContext(Dispatchers.IO) { flow.clear(); if (allowed) { dump("SurfaceFlinger", "--timestats", "-clear", "-enable"); pacing = true } }
    private fun end() { if (pacing) { pacing = false; thread { dump("SurfaceFlinger", "--timestats", "-disable") } } }

    private suspend fun look(): Stats = withContext(Dispatchers.IO) {
        val pkg = front(); var s = Stats(app = pkg?.let { hub.apps.labelOf(it) }); s = screen(s); s = s.copy(output = route(), mbps = net())
        if (!allowed) return@withContext s
        val flinger = dump("SurfaceFlinger").orEmpty(); val layer = Diag.layers(flinger, pkg ?: hub.app.packageName).firstOrNull() ?: return@withContext s.copy(sound = dump("media.audio_flinger")?.let(Diag::sound))
        val pace = (if (pacing) dump("SurfaceFlinger", "--timestats", "-dump", "-maxlayers", "24") else null)?.let(Diag::pace).orEmpty().filter { Diag.video(it.layer) && Diag.same(it.layer, layer.name) }.maxByOrNull { it.shown }
        val names = dump("media.resource_manager")?.let(Diag::codecs).orEmpty().filter(::isVideo); val codec = names.singleOrNull() ?: names.takeIf { it.map(::codecOf).distinct().size == 1 }?.first()
        val video = codec?.let(::codecOf)
        s.copy(
            width = layer.width, height = layer.height, fps = dump("SurfaceFlinger", "--latency", layer.name)?.let(Diag::fps),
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
        /** Quando olhar, depois de um som começar: logo, e depois cada vez mais devagar, enquanto o vídeo ainda carrega. */
        private val LOOKS = longArrayOf(350, 650, 800, 1_000, 1_200, 1_500, 2_000, 2_500, 3_000, 4_000)
        private val RANGES = mapOf(Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION to "Dolby Vision", Display.HdrCapabilities.HDR_TYPE_HDR10 to "HDR10", Display.HdrCapabilities.HDR_TYPE_HLG to "HLG", 4 to "HDR10+")
    }
}
