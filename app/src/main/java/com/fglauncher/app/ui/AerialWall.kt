package com.fglauncher.app.ui

import android.os.SystemClock
import android.view.KeyEvent
import android.view.Surface
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.AndroidExternalSurface
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.fglauncher.app.Hub
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.data.AerialRepo
import com.fglauncher.app.desk.Pictures
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Txt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Por que há uma imagem parada no lugar do vídeo. A pessoa lê o motivo na tela. */
internal enum class Trouble(val text: String) {
    /** A TV travou, ou o launcher caiu, da última vez que um vídeo ia abrir. */
    HALTED(k("Da última vez, a TV parou enquanto um vídeo abria. Por segurança, fica uma imagem parada. Para tentar de novo, use \"Ver agora\", em Papel de parede, Vídeo aéreo.")),
    REFUSED(k("Esta TV não conseguiu abrir os vídeos. Fica uma imagem parada no lugar.")),
    OFFLINE(k("Os vídeos não chegaram. Confira a internet da TV. O launcher tenta de novo daqui a pouco.")),
    EMPTY(k("Nenhuma coleção de vídeos está ligada.")),
}

/**
 * Um vídeo de fundo por vez. A proteção de tela da TV pode abrir por cima do modo calmo, e muitas TVs só têm um decodificador
 * de 4K: quem chegou por último toca, e quem ficou embaixo devolve o seu.
 */
internal object Turn {
    private val line = MutableStateFlow(emptyList<Any>())
    /** Há um vídeo de fundo tocando ou abrindo. */
    val busy: Boolean get() = line.value.isNotEmpty()

    suspend fun hold(me: Any, block: suspend () -> Unit) {
        line.update { l -> l.filter { it !== me } + listOf(me) }
        try { line.map { it.lastOrNull() === me }.distinctUntilChanged().collectLatest { if (it) block() } } finally { line.update { l -> l.filter { it !== me } } }
    }
}

/** Vídeos em sequência, com escurecimento suave na troca. Se eles não abrem, fica uma imagem parada e o motivo. */
@Composable
fun AerialWall(hub: Hub, onPlace: (Pair<String, String>?) -> Unit) {
    val halted by hub.aerial.guard.halted.collectAsState()
    var trouble by remember { mutableStateOf<Trouble?>(null) }
    val why = if (halted) Trouble.HALTED else trouble
    if (why == null) { Aerials(hub, onPlace) { trouble = it }; return }
    // Uma das paisagens que acompanham o launcher: não depende da internet nem do decodificador.
    val view = remember { Pictures.all(hub).randomOrNull() }
    val still by produceState<ImageBitmap?>(null) { view?.let { value = Pictures.load(hub, "pic:" + it.id, 1920) } }
    LaunchedEffect(why, still) { onPlace(view?.takeIf { still != null }?.let { listOf(t(it.name), t(it.place)).filter(String::isNotBlank).joinToString(", ") to it.author + ", " + it.license }) }
    LaunchedEffect(why) { if (why == Trouble.OFFLINE) { delay(180_000); trouble = null } }
    // Três vídeos seguidos não abriram. Quem aperta uma seta quer outro: tenta de novo, a partir dele.
    if (why == Trouble.OFFLINE || why == Trouble.REFUSED) {
        val reel = hub.aerial.reel
        DisposableEffect(why) { reel.live = true; onDispose { reel.live = false } }
        LaunchedEffect(why) { reel.steps.collect { trouble = null } }
    }
    LivingWall(rememberLook(Fg.conf.living), Modifier.fillMaxSize())
    still?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    // O aviso sai depois de um tempo: nada fica marcado na tela.
    var told by remember(why) { mutableStateOf(true) }
    LaunchedEffect(why) { delay(20_000); told = false }
    Box(Modifier.fillMaxSize().padding(top = 44.dp), Alignment.TopCenter) { AnimatedVisibility(told, enter = fadeIn(), exit = fadeOut(tween(1_500))) { Note(t(why.text)) } }
}

@Composable
private fun Note(text: String) = Txt(text, Type.label, Color.White, Modifier.widthIn(max = 620.dp).background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(22.dp)).padding(horizontal = 24.dp, vertical = 14.dp), lines = 5, align = TextAlign.Center)

private enum class Opened { YES, REFUSED, LATE, LEFT }

/**
 * Na proteção de tela, a seta da direita passa para o próximo vídeo, e a da esquerda volta ao anterior. Falso quando a tecla não é uma
 * delas, ou quando não há vídeo na tela: aí ela segue o caminho de sempre, que é sair.
 */
internal fun Hub.steers(e: KeyEvent): Boolean {
    val by = when (e.keyCode) { KeyEvent.KEYCODE_DPAD_RIGHT -> 1; KeyEvent.KEYCODE_DPAD_LEFT -> -1; else -> return false }
    if (store.now.calmStyle != AmbientKind.AERIAL || !aerial.reel.live) return false
    if (e.action == KeyEvent.ACTION_DOWN) aerial.reel.step(by, e.repeatCount > 0)
    return true
}

/** Quanto se espera, depois da última seta, para abrir o vídeo em que a pessoa parou. */
private const val REST = 420L
/** O menor tempo entre uma abertura e outra. Abrir e largar vídeos um atrás do outro é o que já travou o decodificador de uma TV. */
private const val APART = 1_300L

/** Faltou a internet. Qualquer outro erro é da TV com o arquivo: o decodificador recusou, ou o vídeo não presta. */
private val PlaybackException.lost get() = errorCode in 2_000..2_999 || errorCode == PlaybackException.ERROR_CODE_TIMEOUT

/** Quanto se espera por um vídeo antes de tentar outro. */
private const val PATIENCE = 14_000L
/** Só depois de tocar este tanto, sem parar, o vídeo é dado como seguro. */
private const val SETTLED = 20_000L

@OptIn(UnstableApi::class)
@Composable
private fun Aerials(hub: Hub, onPlace: (Pair<String, String>?) -> Unit, onTrouble: (Trouble) -> Unit) {
    val context = LocalContext.current
    val conf = Fg.conf
    val life = LocalLifecycleOwner.current.lifecycle
    val cover = remember { Animatable(1f) }
    var waiting by remember { mutableStateOf(false) }
    var ratio by remember { mutableStateOf(16f / 9) }
    /** O primeiro quadro apareceu; quantos quadros a TV deixou de mostrar; o reprodutor já foi solto. */
    val seen = remember { object { var drawn = false; var lost = 0; var gone = false } }
    val chooser = remember { DefaultTrackSelector(context) }
    val player = remember {
        ExoPlayer.Builder(context).setTrackSelector(chooser)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, DefaultHttpDataSource.Factory().setUserAgent(Http.AGENT).setAllowCrossProtocolRedirects(true))))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(8_000, 24_000, 1_200, 2_500).setTargetBufferBytes(28 * 1024 * 1024).build())
            .build().apply {
                volume = 0f; playWhenReady = true; repeatMode = Player.REPEAT_MODE_OFF
                addListener(object : Player.Listener {
                    override fun onVideoSizeChanged(v: VideoSize) { if (v.height > 0) ratio = (v.width * v.pixelWidthHeightRatio / v.height).coerceIn(1.2f, 3f) }
                    override fun onRenderedFirstFrame() { seen.drawn = true }
                })
                addAnalyticsListener(object : AnalyticsListener { override fun onDroppedVideoFrames(at: AnalyticsListener.EventTime, dropped: Int, elapsedMs: Long) { if (elapsedMs in 1..12_000) seen.lost += dropped } })
            }
    }
    DisposableEffect(player) { onDispose { seen.gone = true; player.release() } }

    val reel = hub.aerial.reel

    suspend fun open(url: String, care: Int, at: Int): Opened {
        seen.drawn = false; seen.lost = 0
        // De saída, só toca o que o decodificador diz que aguenta. Quem escolheu 4K à mão, ou já caiu para o leve, passa por cima disso.
        chooser.parameters = chooser.buildUponParameters().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).setExceedRendererCapabilitiesIfNecessary(care > 0 || hub.store.now.aerialQuality != "auto").build()
        player.setMediaItem(MediaItem.fromUri(url)); player.prepare()
        val limit = SystemClock.elapsedRealtime() + PATIENCE
        while (SystemClock.elapsedRealtime() < limit) {
            if (reel.aim.value != at) return Opened.LEFT
            player.playerError?.let { return if (it.lost) Opened.LATE else Opened.REFUSED }
            if (player.playbackState == Player.STATE_READY) { if (!player.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO)) return Opened.REFUSED; if (seen.drawn) return Opened.YES }
            delay(60)
        }
        // Chegou, mas nenhum quadro apareceu: foi o decodificador que parou, e não a internet.
        return if (player.playbackState == Player.STATE_READY) Opened.REFUSED else Opened.LATE
    }

    suspend fun show(): Trouble = coroutineScope {
        val guard = hub.aerial.guard
        val list = runCatching { hub.aerial.list() }.getOrDefault(emptyList()).filter { it.uhd != null || it.hd != null || it.safe != null }
        if (list.isEmpty()) return@coroutineScope Trouble.EMPTY
        reel.fill(list); reel.live = true
        var care = guard.care
        var refused = 0; var late = 0; var asked = false; var opened = 0L
        while (true) {
            if (asked) {
                // A pessoa trocou: escurece depressa e espera ela parar de apertar. Só o último vídeo escolhido é aberto.
                fun name() = reel.at(reel.aim.value).let { onPlace(AerialRepo.place(it, 0) to it.credit) }
                name(); cover.animateTo(1f, tween(240)); player.pause()
                while (true) { val now = reel.aim.value; name(); if (withTimeoutOrNull(maxOf(REST, opened + APART - SystemClock.elapsedRealtime())) { reel.aim.first { it != now } } == null) break }
                asked = false
            }
            val at = reel.aim.value; val a = reel.at(at)
            // Uma segunda chance no arquivo mais compatível antes de pular para outro vídeo.
            val ways = listOfNotNull(hub.aerial.pick(a, care), hub.aerial.pick(a, 2)).distinct()
            onPlace(AerialRepo.place(a, 0) to a.credit)
            waiting = true; opened = SystemClock.elapsedRealtime(); reel.opened++
            guard.opening(ways.first()); player.playWhenReady = true
            var got = Opened.LATE
            for (u in ways) { got = open(u, care, at); if (got == Opened.YES || got == Opened.LEFT) break; if (got == Opened.REFUSED) care = minOf(2, care + 1); android.util.Log.w("FG", "vídeo aéreo não abriu ($got): ${a.id} ${player.playerError?.errorCodeName.orEmpty()}") }
            if (got == Opened.LEFT) { asked = true; continue }
            if (got != Opened.YES) {
                player.stop(); guard.settled()
                if (got == Opened.REFUSED) refused++ else late++
                if (refused >= 3) return@coroutineScope Trouble.REFUSED
                if (late >= 3) return@coroutineScope Trouble.OFFLINE
                delay(400); reel.pass(at, reel.way); continue
            }
            android.util.Log.i("FG", "vídeo aéreo: $at, ${a.id}")
            waiting = false; reel.onward(); reel.shown = at
            val clearing = launch { delay(180); cover.animateTo(0f, tween(1_300)) }
            var second = -1; var steady = SystemClock.elapsedRealtime(); val began = steady; var last = -1L; var calm = false; var watch = steady
            while (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING) {
                val now = SystemClock.elapsedRealtime(); val p = player.currentPosition
                if (p != last) { last = p; steady = now }
                val s = (p / 1000).toInt()
                if (s != second) { second = s; onPlace(AerialRepo.place(a, s) to a.credit) }
                if (!calm && now - began > SETTLED) { calm = true; guard.settled(); refused = 0; late = 0 }
                // O vídeo parou no meio, ou a TV está perdendo quadros demais em 4K: o próximo vem mais leve.
                if (now - steady > PATIENCE) { if (player.playbackState == Player.STATE_READY) { refused++; care = minOf(2, care + 1) } else late++; break }
                if (now - watch > 10_000) { watch = now; seen.lost = 0 }
                if (care == 0 && seen.lost > 90) { care = 1; android.util.Log.w("FG", "vídeo aéreo: ${seen.lost} quadros perdidos em 4K, segue em 1080p"); break }
                if (player.duration > 0 && player.duration - p < 1_600) break
                if (withTimeoutOrNull(400) { reel.aim.first { it != at } } != null) { asked = true; break }
            }
            clearing.cancel()
            // Um vídeo que tocou por alguns segundos até a pessoa trocar é um vídeo que abre bem.
            if (asked) { if (SystemClock.elapsedRealtime() - began > 4_000) { refused = 0; late = 0 }; guard.settled(); continue }
            player.playerError?.let { if (it.lost) late++ else { refused++; care = minOf(2, care + 1) } }
            cover.animateTo(1f, tween(1_100))
            if (refused >= 3) return@coroutineScope Trouble.REFUSED
            if (late >= 3) return@coroutineScope Trouble.OFFLINE
            if (reel.aim.value == at) reel.pass(at) else asked = true
        }
        @Suppress("UNREACHABLE_CODE") Trouble.EMPTY
    }

    LaunchedEffect(player, conf.aerialSources, conf.aerialQuality, conf.aerialCustom) {
        // Fora da tela, o vídeo não fica só parado: ele devolve o decodificador, que outro aplicativo pode precisar.
        life.repeatOnLifecycle(Lifecycle.State.STARTED) {
            Turn.hold(seen) {
                try { cover.snapTo(1f); onTrouble(show()) } finally { reel.live = false; reel.shown = null; waiting = false; hub.aerial.guard.settled(); if (!seen.gone) { player.stop(); player.clearMediaItems() } }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        // Cobre a tela sem esticar: o que passa do 16:9 fica para fora das bordas.
        BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), Alignment.Center) {
            val wide = maxWidth / maxHeight
            val w = if (ratio > wide) maxHeight * ratio else maxWidth
            AndroidExternalSurface(Modifier.requiredSize(w, w / ratio)) {
                onSurface { surface: Surface, _, _ -> player.setVideoSurface(surface); surface.onDestroyed { if (!seen.gone) player.setVideoSurface(null) } }
            }
        }
        val dark = Fg.c.deep
        Box(Modifier.fillMaxSize().drawBehind { drawRect(dark.copy(alpha = cover.value)) })
        // Com a tela escura por mais de dois segundos, a pessoa acharia que travou.
        var slow by remember { mutableStateOf(false) }
        LaunchedEffect(waiting) { slow = false; if (waiting) { delay(2_000); slow = true } }
// Ao trocar com as setas, o nome aparece na hora: a pessoa sabe para onde foi antes de o vídeo abrir.
        var moved by remember { mutableStateOf<Pair<Int, String>?>(null) }
        val told = remember { arrayOfNulls<Pair<Int, String>>(1) }; moved?.let { told[0] = it }
        LaunchedEffect(Unit) { reel.steps.collectLatest { by -> moved = by to AerialRepo.place(reel.at(reel.aim.value), 0); delay(2_800); moved = null } }
        Column(Modifier.align(Alignment.Center), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
            AnimatedVisibility(moved != null, enter = fadeIn(tween(120)), exit = fadeOut(tween(500))) { told[0]?.let { (by, name) ->
                Row(Modifier.widthIn(max = 640.dp).background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(26.dp)).padding(horizontal = 22.dp, vertical = 13.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    if (by < 0) Icon(Ic.left, 22.dp, Color.White)
                    Txt(name, Type.heading, Color.White, Modifier.weight(1f, fill = false), lines = 1)
                    if (by > 0) Icon(Ic.right, 22.dp, Color.White)
                }
            } }
            AnimatedVisibility(slow, enter = fadeIn(), exit = fadeOut()) { Txt(t("Abrindo o vídeo. As setas para os lados trocam, e Voltar sai."), Type.label, Color.White.copy(alpha = 0.8f)) }
        }
    }
}
