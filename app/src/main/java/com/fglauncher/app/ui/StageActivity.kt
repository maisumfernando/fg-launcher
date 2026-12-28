package com.fglauncher.app.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fglauncher.app.core.t
import com.fglauncher.app.pdf.Passage
import com.fglauncher.app.slides.Aim
import com.fglauncher.app.slides.DeckKind
import com.fglauncher.app.slides.DeckNote
import com.fglauncher.app.slides.Decks
import com.fglauncher.app.slides.HtmlShow
import com.fglauncher.app.slides.OfficeShow
import com.fglauncher.app.slides.PdfShow
import com.fglauncher.app.slides.Show
import com.fglauncher.app.slides.Talk
import com.fglauncher.app.theme.isDark
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Bud
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Empty
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.HaloHost
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Meter
import com.fglauncher.app.ui.kit.Modals
import com.fglauncher.app.ui.kit.OnBack
import com.fglauncher.app.ui.kit.Palco
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * O palco de uma apresentação: HTML, PDF, PowerPoint ou LibreOffice, um slide de cada vez, com a tela toda. As setas para os lados trocam
 * de slide, OK avança e, segurado, abre as ferramentas; Voltar fecha o que estiver aberto e, apertado duas vezes, a apresentação.
 */
class StageActivity : ScreenActivity() {
    override val lent = "slides"
    override val staged = true
    override val keepOn = true
    private var path by mutableStateOf("")
    /** Muda quando o mesmo arquivo volta com outro conteúdo, como o que foi corrigido e enviado de novo pelo celular. */
    private var take by mutableStateOf("")
    private fun sign(p: String) = File(p).let { "$p ${it.length()} ${it.lastModified()}" }
    private var talk by mutableStateOf<Talk?>(null)
    /** A apresentação aberta, para os testes. */
    internal val open: Talk? get() = talk

    override fun onCreate(state: Bundle?) { path = intent.getStringExtra("arquivo").orEmpty(); take = sign(path); super.onCreate(state) }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); val p = intent.getStringExtra("arquivo").orEmpty(); val s = sign(p); if (s != take || talk?.show?.trouble != null) { path = p; take = s } }
    override fun onResume() { super.onResume(); talk?.let { Talk.now.value = it } }
    // Quem volta à lista já acha esta apresentação entre as abertas: a tela de trás se atualiza antes de esta acabar.
    override fun onPause() { stopMoving(); if (isFinishing) talk?.let { keep(it.show, opened) }; if (isFinishing && Talk.now.value === talk) Talk.now.value = null; super.onPause() }
    override fun onStop() { if (Talk.now.value === talk) Talk.now.value = null; super.onStop() }
    override fun onDestroy() { hold.removeCallbacksAndMessages(null); drop(); super.onDestroy() }
    private fun drop() { val t = talk ?: return; keep(t.show, opened); if (Talk.now.value === t) Talk.now.value = null; talk = null; t.show.close(); brought?.let { Passage.drop(it, this) }; brought = null }
    /** A cópia de passagem do que está num pendrive. */
    private var brought: File? = null

    /** Guarda onde a pessoa parou, para a próxima vez. */
    private var opened = ""
    private fun keep(s: Show, from: String) { if (!s.ready || from.isEmpty()) return; val f = File(from); val n = hub.decks.of(f); hub.decks.save(n.copy(name = s.name, at = if (s.at >= s.count - 1) 0 else s.at, count = s.count, time = System.currentTimeMillis(), size = f.length())) }

    // ---- Teclas ----

    private var tools by mutableStateOf(false)
    private var overview by mutableStateOf(false)
    private var busy = false
    private var typed by mutableStateOf("")
    /** Um aviso está por cima do slide: a foto da miniatura espera ele sair. */
    private var saying = false
    private var hint by mutableStateOf(true)
    private val hold = Handler(Looper.getMainLooper())
    private var held = false
    /** A tecla que abriu as ferramentas ainda está apertada: soltá-la não pode apertar o botão que acabou de aparecer. */
    private var eaten = 0
    private fun reach(c: Int) { hold.removeCallbacksAndMessages(null); held = true; eaten = c; hint = false; tools = true }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val t = talk
        if (eaten != 0 && event.keyCode == eaten) { val fresh = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0; if (event.action == KeyEvent.ACTION_UP || fresh) eaten = 0; if (!fresh) return true }
        // Com as ferramentas ou os slides todos na tela, Voltar os fecha aqui: mais adiante, o primeiro toque só levaria o foco para o slide de trás.
        if ((tools || overview) && !busy && (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE)) { if (event.action == KeyEvent.ACTION_UP) { if (tools) tools = false else overview = false }; return true }
        if (t == null || !t.show.ready || busy || tools || overview || com.fglauncher.app.system.HelperService.instance?.owns(event) == true) return super.dispatchKeyEvent(event)
        hub.vigil.touched(); return key(t, event) || super.dispatchKeyEvent(event)
    }

    private fun key(t: Talk, e: KeyEvent): Boolean {
        val down = e.action == KeyEvent.ACTION_DOWN; val first = down && e.repeatCount == 0; val c = e.keyCode
        when (c) {
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_POWER -> return false
            KeyEvent.KEYCODE_ESCAPE -> { if (first) back(t); return true }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> {
                if (first) { held = false; hold.postDelayed({ reach(c) }, HOLD) }
                // Há controles, e o celular, que mandam o toque longo pronto, sem o tempo de segurar.
                else if (down) { if (e.isLongPress && !held) reach(c) }
                else { hold.removeCallbacksAndMessages(null); if (!held) { hint = false; if (typed.isNotEmpty()) jump(t) else t.press() } }
                return true
            }
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_START -> { if (!down) { hint = false; tools = true }; return true }
        }
        val way = when (c) { KeyEvent.KEYCODE_DPAD_LEFT -> -1 to 0; KeyEvent.KEYCODE_DPAD_RIGHT -> 1 to 0; KeyEvent.KEYCODE_DPAD_UP -> 0 to -1; KeyEvent.KEYCODE_DPAD_DOWN -> 0 to 1; else -> null }
        if (way != null && t.aim != Aim.OFF) { if (down) { if (steer != way) { steer = way; if (first) nudge(t, way); if (first && !gliding) { pace = 0f; gliding = true; Choreographer.getInstance().postFrameCallback(glide) } } } else if (steer == way) steer = null; return true }
        if (down) hint = false
        when (c) {
            KeyEvent.KEYCODE_DPAD_RIGHT -> { if (first || down && e.repeatCount % 6 == 0) t.next(); return true }
            KeyEvent.KEYCODE_DPAD_LEFT -> { if (first || down && e.repeatCount % 6 == 0) t.prev(); return true }
            KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_BUTTON_R1 -> { if (first) t.next(); return true }
            KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_BUTTON_L1 -> { if (first) t.prev(); return true }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> { if (first && !t.show.playPause()) t.light(t.dark); return true }
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> if (t.show.count > 0 && (typed.isNotEmpty() || c != KeyEvent.KEYCODE_0)) { if (first) typed = (typed + (c - KeyEvent.KEYCODE_0)).takeLast(3); return true }
        }
        // O resto é da apresentação: numa página, as setas para cima e para baixo e as letras podem ter função.
        if (t.show.key(e)) return true
        when (c) {
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_N -> { if (first) t.next(); return true }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_P -> { if (first) t.prev(); return true }
            KeyEvent.KEYCODE_MOVE_HOME -> { if (first) t.go(0); return true }
            KeyEvent.KEYCODE_MOVE_END -> { if (first) t.go(t.show.count - 1); return true }
            KeyEvent.KEYCODE_B, KeyEvent.KEYCODE_PERIOD -> { if (first) t.light(t.dark); return true }
            KeyEvent.KEYCODE_L -> { if (first) t.aim(Aim.DOT); return true }
        }
        return false
    }

    private fun jump(t: Talk) { val n = typed.toIntOrNull() ?: 0; typed = ""; if (n in 1..t.show.count) t.go(n - 1) else hub.toast(t("Esta apresentação vai até o slide {0}", t.show.count)) }

    /** O apontador anda enquanto a seta estiver apertada: devagar no começo, para acertar, e depressa depois. */
    private var steer: Pair<Int, Int>? = null
    private var gliding = false
    private var pace = 0f
    private var last = 0L
    private val glide = object : Choreographer.FrameCallback {
        override fun doFrame(now: Long) {
            val t = talk; val s = steer
            if (t == null || s == null || t.aim == Aim.OFF) { gliding = false; last = 0; return }
            val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceIn(0.004f, 0.05f); last = now; pace = (pace + dt * 1.25f).coerceAtMost(1f)
            val v = (0.10f + 0.62f * pace * pace) * dt; t.point(t.x + s.first * v, t.y + s.second * v * 16 / 9); Choreographer.getInstance().postFrameCallback(this)
        }
    }
    /** Um toque curto também anda um pouco, mesmo numa TV lenta, em que ele acaba antes do quadro seguinte. */
    private fun nudge(t: Talk, way: Pair<Int, Int>) = t.point(t.x + way.first * 0.004f, t.y + way.second * 0.004f * 16 / 9)
    private fun stopMoving() { steer = null }

    /** Voltar desfaz uma coisa de cada vez, e só na segunda vez seguida fecha: um toque sem querer não acaba com a aula. */
    private var armed by mutableStateOf(false)
    private fun back(t: Talk) = when {
        typed.isNotEmpty() -> typed = ""
        t.aim != Aim.OFF -> t.aim(Aim.OFF)
        t.dark -> t.light(true)
        armed || !t.show.ready -> finish()
        else -> { t.show.escape(); hint = false; armed = true }
    }

    // ---- A tela ----

    @Composable
    override fun Content() {
        val modals = LocalModals.current
        LaunchedEffect(Unit) { Palco.of(this@StageActivity)?.crisp = hub.desk.canFine }
        LaunchedEffect(modals.stack.size) { busy = modals.stack.isNotEmpty() }
        var part by remember(take) { mutableFloatStateOf(0f) }; var trouble by remember(take) { mutableStateOf<Pair<String, String>?>(null) }; var old by remember(take) { mutableStateOf(false) }
        LaunchedEffect(take) {
            drop(); tools = false; overview = false; armed = false; hint = true; typed = ""; val f = File(path); val note = hub.decks.of(f)
            if (!withContext(Dispatchers.IO) { f.isFile && f.canRead() }) { trouble = t("O arquivo não está mais aqui") to t("Se ele está num pendrive, ligue o pendrive e abra de novo."); return@LaunchedEffect }
            val kind = withContext(Dispatchers.IO) { val b = ByteArray(4_096); val n = f.inputStream().use { it.read(b) }.coerceAtLeast(0); Decks.kindOf(b.copyOf(n), f.name) ?: Decks.kindOf(f) }
            if (kind == DeckKind.OLD) { old = true; return@LaunchedEffect }
            // De um pendrive, abre-se uma cópia de passagem: sem ela, tirar o pendrive no meio fecharia o launcher.
            var copy: File? = null
            try {
                val from = Passage.take(hub, f) { part = it }.also { copy = it }; val name = f.nameWithoutExtension
                val night = when (note.tone) { 1 -> false; 2 -> true; else -> hub.store.now.isDark() }; val start = intent.getIntExtra("slide", -1).takeIf { it >= 0 } ?: note.at
                val show = when (kind) { DeckKind.HTML -> HtmlShow.open(hub, this@StageActivity, from, name, start, note.online, night); DeckKind.OFFICE -> OfficeShow.open(hub, this@StageActivity, from, name, start); DeckKind.PDF -> withContext(Dispatchers.IO) { PdfShow(hub, from, name) }.also { if (start in 1 until it.count) it.go(start) }; else -> throw IllegalStateException() }
                val t = Talk(show, ::finish); talk = t; opened = path; Talk.now.value = t; brought = copy?.takeIf { it != f }; copy = null
            } catch (e: CancellationException) { copy?.let { if (it != f) Passage.drop(it, this@StageActivity) }; throw e } catch (e: Throwable) {
                android.util.Log.w("FG", "apresentação não abriu", e); copy?.let { if (it != f) Passage.drop(it, this@StageActivity) }
                trouble = t("Esta apresentação não abriu") to if (e is SecurityException) t("Ela pede uma senha, e o leitor ainda não abre arquivos com senha.") else t("O arquivo pode estar incompleto ou ser de um tipo que o leitor não conhece.")
            }
        }
        val now = talk
        if (now != null && now.show.trouble == null) return Speech(now, modals)
        HaloHost(Modifier.fillMaxSize().background(Color.Black)) { Box(Modifier.fillMaxSize(), Alignment.Center) {
            val bad = now?.show?.trouble?.let { it to "" } ?: trouble
            when {
                old -> OldFormat()
                bad != null -> Empty(Ic.slides, bad.first, bad.second, if (File(path).isFile) t("Abrir com outro aplicativo") else t("Voltar")) { if (File(path).isFile) { if (!hub.files.openWith(File(path))) hub.toast(t("Nenhum aplicativo abre este arquivo")) } else finish() }
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) { Busy(); if (part in 0.01f..0.99f) { Meter(part, Modifier.width(240.dp)); Txt(t("Trazendo do pendrive…"), Type.text, Fg.c.muted) } }
            }
        } }
    }

    /** O .ppt guarda os slides numa forma fechada, de antes de 2007. Em vez de abrir pela metade, a tela diz como resolver. */
    @Composable
    private fun OldFormat() = Column(Modifier.width(620.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Icon(Ic.slides, 54.dp, Fg.c.accent, true)
        Txt(t("Este é um PowerPoint antigo"), Type.title, align = TextAlign.Center)
        Txt(t("O formato .ppt, de antes de 2007, não abre no leitor. No computador, abra o arquivo no PowerPoint, no LibreOffice ou no Google Apresentações e salve de novo como .pptx ou PDF. O PDF guarda a aparência exata; o .pptx guarda também as animações."), Type.text, Fg.c.muted, align = TextAlign.Center)
        val at = remember { FocusRequester() }; LaunchedEffect(Unit) { repeat(12) { delay(30); if (runCatching { at.requestFocus() }.isSuccess) return@LaunchedEffect } }
        Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp)) { Button(t("Voltar"), requester = at) { finish() }; Button(t("Abrir com outro aplicativo")) { if (!hub.files.openWith(File(path))) hub.toast(t("Nenhum aplicativo abre este arquivo")) } }
    }

    @Composable
    private fun Speech(t: Talk, modals: Modals) {
        val s = t.show; val base = remember { FocusRequester() }
        OnBack { back(t) }
        OnBack(tools) { tools = false }
        OnBack(overview) { overview = false }
        LaunchedEffect(tools, overview, modals.stack.size, s.ready) { if (!tools && !overview && modals.stack.isEmpty()) repeat(12) { if (runCatching { base.requestFocus() }.isSuccess) return@LaunchedEffect; delay(40) } }
        LaunchedEffect(s.ready) { if (s.ready) { delay(6_500); hint = false } }
        LaunchedEffect(armed) { if (armed) { delay(2_800); armed = false } }
        LaunchedEffect(typed) { if (typed.isNotEmpty()) { delay(2_600); if (typed.isNotEmpty()) jump(t) } }
        LaunchedEffect(t.bound, s.at) { if (t.bound >= 0) { if (t.bound == s.at) t.bound = -1 else { delay(12_000); t.bound = -1 } } }
        // A cada mudança, o celular é avisado; e, com um celular por perto, a TV manda a imagem do slide.
        LaunchedEffect(s) { snapshotFlow { listOf(s.at, s.step, s.count, s.ready, s.playing, s.title(s.at), s.notes(s.at)) }.collect { t.bump() } }
        LaunchedEffect(s, s.at, s.step, s.ready, t.guests) {
            if (!s.ready) return@LaunchedEffect
            // Com a dica na tela, a foto sairia com ela: até lá, o celular recebe o slide inteiro.
            if (t.live && hint && s !is HtmlShow) s.picture(s.at, 640)?.let { t.see(it) }
            // Fotografar a tela interrompe o desenho dela. Uma página em HTML ainda está na passagem nessa hora: espera-se que ela pare, e sem celular por perto basta uma foto, para a visão geral.
            for (wait in if (s !is HtmlShow) longArrayOf(150, 700, 2_400) else if (t.live) longArrayOf(1_100, 2_000) else longArrayOf(2_600)) {
                delay(wait); var calm = 0; var said = 0
                // O que está por cima do slide ainda leva um instante para sair depois de fechado.
                while (calm < 2) { calm = if (tools || overview || busy || hint || t.dark || saying && said++ < 20) 0 else calm + 1; delay(150) }
                if (s !is HtmlShow && !t.live) continue; val b = Palco.shot(this@StageActivity, 640, 360) ?: continue; if (tools || overview || busy || saying && said < 20) continue
                if (s is HtmlShow && t.aim == Aim.OFF) s.keep(s.at, b); if (t.live) t.see(b)
            }
        }
        LaunchedEffect(t) { snapshotFlow { t.dark }.collect { t.bump() } }
        if (s is HtmlShow) LaunchedEffect(s.wants) { if (s.wants) modals.net { yes -> s.allow(yes); note { it.copy(online = if (yes) 1 else 2) } } }

        Box(Modifier.fillMaxSize().background(Color.Black).focusRequester(base).focusable().mouse(t)) {
            s.Face(Modifier.fillMaxSize())
            Pointer(t)
            val dim by animateFloatAsState(if (t.dark) 1f else 0f, tween(260), label = "escuro"); if (dim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)))
            if (!s.ready) Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) { Busy() }

            var shown by remember { mutableStateOf(false) }; LaunchedEffect(s.at) { shown = true; delay(1_700); shown = false }
            var over by remember { mutableStateOf(false) }; LaunchedEffect(s.ends) { if (s.ends > 0) { over = true; delay(2_600); over = false } }
            val pill = when { typed.isNotEmpty() -> t("Ir para o slide {0}", typed); t.bound >= 0 -> t("Indo para o slide {0}…", t.bound + 1); armed -> t("Aperte Voltar de novo para sair"); over -> t("Fim da apresentação"); else -> null }
            val how by remember(t) { derivedStateOf { t.aim != Aim.OFF && t.moved <= 2 } }; SideEffect { saying = pill != null || how }
            if (!tools && !overview) {
                if (pill != null) Pill { Txt(pill, Type.label, Color.White, lines = 1) }
                else if (how) Pill { Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) { Say("▲ ▼ ◀ ▶", t("mover")); Say("OK", if (t.aim == Aim.HAND) t("tocar") else t("avançar")); Say(t("Voltar"), t("guardar")) } }
                else if (hint && s.ready) Pill { Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) { Say("◀ ▶", t("trocar de slide")); Say(t("Segure OK"), t("ferramentas")); Say(t("Voltar"), t("sair")) } }
                else AnimatedVisibility(shown && s.count > 1 && s !is HtmlShow, Modifier.align(Alignment.BottomEnd).padding(24.dp), enter = fadeIn(tween(120)), exit = fadeOut(tween(300))) { Box(Modifier.background(INK, RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 7.dp)) { Txt("\u2066${s.at + 1} / ${s.count}\u2069", Type.label, Color.White, lines = 1) } }
            }
            AnimatedVisibility(tools, Modifier.align(Alignment.BottomCenter), enter = slideInVertically(tween(180)) { it / 2 } + fadeIn(tween(140)), exit = slideOutVertically(tween(140)) { it / 2 } + fadeOut(tween(120))) { Tools(t, modals) }
            if (overview) Overview(t)
        }
    }

    private fun note(f: (DeckNote) -> DeckNote) { val d = hub.decks.of(File(path)); hub.decks.save(f(d).copy(time = System.currentTimeMillis(), count = talk?.show?.count ?: d.count, name = talk?.show?.name ?: d.name)) }

    @Composable private fun BoxScope.Pill(content: @Composable () -> Unit) = Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp).background(INK, RoundedCornerShape(30.dp)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(30.dp)).padding(horizontal = 20.dp, vertical = 11.dp)) { content() }
    @Composable private fun Say(key: String, does: String) = Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) { Txt(key, Type.label, Color(0xFFFFC38A), lines = 1); Txt(does, Type.text, Color.White, lines = 1) }

    /** Com um mouse: o clique avança, a roda troca de slide, o botão direito abre as ferramentas, e o apontador segue a seta dele. */
    private fun Modifier.mouse(t: Talk) = pointerInput(t) {
        awaitPointerEventScope {
            var spun = 0L
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial); val p = e.changes.firstOrNull() ?: continue
                if (tools || overview) continue
                if (e.type == PointerEventType.Press && e.buttons.isSecondaryPressed) { p.consume(); hint = false; tools = true; continue }
                if (t.aim != Aim.OFF && t.aim != Aim.HAND) { if (e.type == PointerEventType.Move || e.type == PointerEventType.Press) t.point(p.position.x / size.width, p.position.y / size.height); if (e.type == PointerEventType.Press) { p.consume(); t.next() } else if (e.type != PointerEventType.Move) p.consume(); if (e.type != PointerEventType.Scroll) continue }
                if (t.show !is PdfShow && !t.dark && t.aim == Aim.OFF) continue
                if (e.type == PointerEventType.Press && t.aim == Aim.OFF) { p.consume(); if (p.type == PointerType.Touch && p.position.x < size.width * 0.25f) t.prev() else t.next() }
                if (e.type == PointerEventType.Scroll) { p.consume(); val d = p.scrollDelta.y; if (t.aim == Aim.SPOT) t.open(if (d < 0) 1.1f else 0.9f) else if (d != 0f && p.uptimeMillis - spun > 260) { spun = p.uptimeMillis; if (d > 0) t.next() else t.prev() } }
            }
        }
    }

    /** O apontador. O ponto brilha como o de um laser e some quando descansa; o holofote deixa só um pedaço do slide aceso. */
    @Composable
    private fun BoxScope.Pointer(t: Talk) {
        if (t.aim == Aim.OFF) return
        var rest by remember { mutableStateOf(false) }; LaunchedEffect(t.moved, t.aim) { rest = false; if (t.aim == Aim.DOT) { delay(6_000); rest = true } }
        val on by animateFloatAsState(if (rest) 0f else 1f, tween(if (rest) 600 else 80), label = "ponto")
        Canvas(Modifier.fillMaxSize()) {
            val at = Offset(t.x * size.width, t.y * size.height)
            when (t.aim) {
                Aim.SPOT -> { val r = t.wide * size.height; drawRect(Brush.radialGradient(0f to Color.Transparent, 0.86f to Color.Transparent, 1f to Color(0xC8000000), center = at, radius = r)) }
                Aim.DOT -> { val r = size.height * 0.011f; drawCircle(Brush.radialGradient(listOf(Color(0xFFFF3B30).copy(alpha = 0.55f * on), Color.Transparent), at, r * 3.4f), r * 3.4f, at); drawCircle(Color(0xFFFF2D20).copy(alpha = on), r, at); drawCircle(Color.White.copy(alpha = 0.85f * on), r * 0.42f, at) }
                else -> { val r = size.height * 0.02f; drawCircle(Color(0x55000000), r * 1.25f, at); drawCircle(Color.White, r, at, style = Stroke(r * 0.24f)); drawCircle(Color.White, r * 0.26f, at) }
            }
        }
    }

    /** A última ferramenta usada: a barra abre nela. */
    private var lastTool = "slides"

    @Composable
    private fun Tools(t: Talk, modals: Modals) {
        val s = t.show; val first = remember { FocusRequester() }; val got = remember { booleanArrayOf(false) }
        // Pedir o foco não garante recebê-lo: a página de trás também o disputa.
        LaunchedEffect(Unit) { repeat(40) { delay(30); if (got[0]) return@LaunchedEffect; runCatching { first.requestFocus() } } }
        val shut = { tools = false }; fun at(id: String) = if (id == lastTool) first else null
        HaloHost(Modifier.padding(bottom = 24.dp).background(Fg.c.raised, RoundedCornerShape(32.dp)).border(1.dp, Fg.c.line, RoundedCornerShape(32.dp))) { Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            Row(Modifier.widthIn(max = 700.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Txt(s.name, Type.label, modifier = Modifier.weight(1f, fill = false), lines = 1); if (s.count > 0) Txt(t("Slide {0} de {1}", s.at + 1, s.count), Type.text, Fg.c.muted, lines = 1) }
            Row(Modifier.onFocusChanged { got[0] = it.hasFocus }.keepFocus(), Arrangement.spacedBy(8.dp)) {
                @Composable fun tool(id: String, glyph: com.fglauncher.app.ui.kit.Glyph, label: String, on: Boolean = false, act: () -> Unit) = Bud(glyph, label, on = on, requester = at(id)) { lastTool = id; shut(); act() }
                if (s.count > 1) tool("slides", Ic.grid, t("Ver todos os slides")) { overview = true }
                tool("laser", Ic.laser, if (t.aim == Aim.DOT) t("Apagar o apontador") else t("Apontador laser"), t.aim == Aim.DOT) { t.aim(if (t.aim == Aim.DOT) Aim.OFF else Aim.DOT) }
                tool("foco", Ic.spotlight, if (t.aim == Aim.SPOT) t("Apagar o holofote") else t("Holofote"), t.aim == Aim.SPOT) { t.aim(if (t.aim == Aim.SPOT) Aim.OFF else Aim.SPOT) }
                if (s is HtmlShow) tool("mao", Ic.pointer, t("Tocar em algo do slide"), t.aim == Aim.HAND) { t.aim(if (t.aim == Aim.HAND) Aim.OFF else Aim.HAND) }
                tool("escuro", Ic.moon, t("Escurecer a tela"), t.dark) { t.light(t.dark) }
                Spacer(Modifier.width(6.dp))
                tool("celular", Ic.phone, t("Celular como controle")) { modals.open { close -> PhoneSheet(hub, close, "#apresentar") } }
                if (s is HtmlShow) tool("tema", Ic.contrast, t("Trocar entre claro e escuro")) { s.flip { night -> note { it.copy(tone = if (night) 2 else 1) } } }
                if (s is PdfShow) tool("ler", Ic.bookOpen, t("Ler como documento")) { val f = File(path); note { it.copy(tone = READ) }; PdfActivity.open(this@StageActivity, f); finishAndRemoveTask() }
                tool("inicio", Ic.undo, t("Voltar ao primeiro slide")) { t.go(0) }
                Spacer(Modifier.width(6.dp))
                tool("sair", Ic.x, t("Encerrar a apresentação")) { finish() }
            }
        } }
    }

    /** Todos os slides lado a lado. Os que ainda não têm imagem aparecem pelo título. */
    @Composable
    private fun BoxScope.Overview(t: Talk) {
        val s = t.show; val at = remember { FocusRequester() }; val grid = rememberLazyGridState((s.at - 8).coerceAtLeast(0) / 4 * 4)
        LaunchedEffect(Unit) { repeat(14) { delay(50); if (runCatching { at.requestFocus() }.isSuccess) return@LaunchedEffect } }
        Box(Modifier.fillMaxSize().background(Fg.c.deep)) {
            LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize().keepFocus(), grid, contentPadding = PaddingValues(36.dp, 30.dp, 36.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(s.count, key = { it }) { i -> val touch = rememberTouch(); val here = i == s.at
                    Column(Modifier.tv(touch, corner = 14.dp, requester = if (here) at else null) { overview = false; t.go(i) }.padding(7.dp), Arrangement.spacedBy(6.dp)) {
                        val pic by produceState<ImageBitmap?>(null, i) { delay(60); value = s.picture(i, 384)?.asImageBitmap() }
                        Box(Modifier.fillMaxWidth().aspectRatio(16 / 9f).clip(RoundedCornerShape(8.dp)).background(if (pic != null) Color.Black else Fg.c.raised).border(if (here && pic != null) 2.dp else 1.dp, if (here && pic != null) Fg.c.accent else Fg.c.line, RoundedCornerShape(8.dp)), Alignment.Center) { pic?.let { Image(it, null, Modifier.fillMaxSize()) } ?: Txt(s.title(i).ifEmpty { "${i + 1}" }, if (s.title(i).isEmpty()) Type.hero else Type.label, if (here) Fg.c.accent else Fg.c.muted, Modifier.padding(12.dp), lines = 3, align = TextAlign.Center) }
                        Txt("${i + 1}" + s.title(i).takeIf { it.isNotEmpty() }?.let { "  $it" }.orEmpty(), Type.small, if (here) Fg.c.accent else Fg.c.muted, lines = 1)
                    } }
            }
        }
    }

    companion object {
        private const val HOLD = 480L
        private val INK = Color(0xD9181210)
        /** Em [DeckNote.tone], marca um PDF que a pessoa prefere ler como documento. */
        const val READ = 9
        /** Um PDF abre como a pessoa o deixou da última vez; na primeira, o que tem forma de slides abre como apresentação, e o resto, para ler. */
        suspend fun paper(hub: com.fglauncher.app.Hub, c: Context, f: File) {
            val n = hub.decks.of(f); val present = when { n.tone == READ -> false; n.time > 0 -> true; hub.readings.of(f) != null -> false; else -> withContext(Dispatchers.IO) { runCatching { android.graphics.pdf.PdfRenderer(android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY)).use { p -> Decks.slideLike(FloatArray(minOf(p.pageCount, 24)) { i -> p.openPage(i).use { it.width / it.height.toFloat() } }) } }.getOrDefault(false) } }
            if (present) open(c, f) else PdfActivity.open(c, f)
        }
        /** Abre qualquer apresentação ou PDF pelo caminho certo. */
        fun show(hub: com.fglauncher.app.Hub, c: Context, f: File) { if (Decks.kindOf(f) == DeckKind.PDF) hub.scope.launch { paper(hub, c, f) } else open(c, f) }
        fun open(c: Context, f: File, slide: Int = -1) = c.startActivity(Intent(c, StageActivity::class.java).putExtra("arquivo", f.path).putExtra("slide", slide).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Uma apresentação sozinha não sai para a internet: quem decide é a pessoa, uma vez para cada arquivo. */
private fun Modals.net(onSay: (Boolean) -> Unit) = open { close ->
    val at = remember { FocusRequester() }; LaunchedEffect(Unit) { repeat(12) { delay(30); if (runCatching { at.requestFocus() }.isSuccess) return@LaunchedEffect } }
    var said by remember { mutableStateOf(false) }; DisposableEffect(Unit) { onDispose { if (!said) onSay(false) } }
    Sheet(t("Buscar partes na internet?"), t("Esta apresentação usa letras ou imagens que ficam na internet. Sem elas, a apresentação abre, mas a aparência pode mudar. A escolha vale só para este arquivo."), glyph = Ic.globe) {
        Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(10.dp)) { Button(t("Buscar"), primary = true, requester = at) { said = true; close(); onSay(true) }; Button(t("Abrir sem internet")) { said = true; close(); onSay(false) } }
    }
}
