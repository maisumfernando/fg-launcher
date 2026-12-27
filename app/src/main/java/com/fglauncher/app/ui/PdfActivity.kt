package com.fglauncher.app.ui

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fglauncher.app.core.t
import com.fglauncher.app.desk.said
import com.fglauncher.app.pdf.PagesView
import com.fglauncher.app.pdf.Reader
import com.fglauncher.app.pdf.Trouble
import com.fglauncher.app.pdf.leafed
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Bud
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Chip
import com.fglauncher.app.ui.kit.Empty
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.HaloHost
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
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
import com.fglauncher.app.ui.kit.type
import kotlinx.coroutines.delay
import java.io.File

/**
 * O leitor de PDF na tela da TV, para ler do sofá. Lendo, as setas são da página: para cima e para baixo rolam, para os
 * lados trocam de página. OK abre as ferramentas, que se percorrem com as mesmas setas; Voltar fecha o que estiver aberto e,
 * depois, o documento.
 */
class PdfActivity : ScreenActivity(), com.fglauncher.app.remote.Pinched {
    override val staged = true
    private var path by mutableStateOf("")
    private var reader: Reader? = null
    /** O documento aberto, para os testes. */
    internal val open: Reader? get() = reader

    override fun onCreate(state: android.os.Bundle?) { path = intent.getStringExtra("arquivo").orEmpty(); super.onCreate(state); stir() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); path = intent.getStringExtra("arquivo").orEmpty() }
    override fun onDestroy() { rest.removeCallbacksAndMessages(null); reader?.close(); reader = null; super.onDestroy() }

    // Ler uma página longa não pode chamar a proteção de tela; esquecer o documento aberto, sim.
    private val rest = Handler(Looper.getMainLooper())
    private fun stir() { window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); rest.removeCallbacksAndMessages(null); rest.postDelayed({ window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }, 25 * 60_000L) }
    override fun dispatchKeyEvent(event: KeyEvent): Boolean { stir(); return super.dispatchKeyEvent(event) }

    /** A pinça no trackpad do celular. Soma os passos pequenos até valerem um ponto de tamanho. */
    private var spread = 1f
    override fun pinch(by: Float) { val r = reader ?: return; spread *= by; val z = (r.zoom * spread).toInt(); if (kotlin.math.abs(z - r.zoom) >= 2) { r.zoomTo(z); spread = 1f } }

    @Composable
    override fun Content() {
        LaunchedEffect(Unit) { Palco.of(this@PdfActivity)?.crisp = hub.desk.canFine }
        var part by remember(path) { mutableFloatStateOf(0f) }; var trouble by remember(path) { mutableStateOf<Trouble?>(null) }
        val r by produceState<Reader?>(null, path) { value = null; reader?.close(); reader = null; val o = Reader.open(hub, File(path), sofa = true) { part = it }; trouble = o.trouble; reader = o.reader; value = o.reader }
        val now = r
        if (now != null) return Document(now)
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            when (trouble) {
                Trouble.LOCKED -> Empty(Ic.lock, t("Este PDF pede uma senha"), t("O leitor ainda não abre PDFs com senha."), t("Abrir com outro aplicativo")) { hub.files.openWith(File(path)) }
                Trouble.GONE -> Empty(Ic.usb, t("O arquivo não está mais aqui"), t("Se ele está num pendrive, ligue o pendrive e abra de novo."), t("Voltar")) { finish() }
                Trouble.BROKEN -> Empty(Ic.pdf, t("Este PDF não abriu"), t("Ele pode estar incompleto."), t("Abrir com outro aplicativo")) { hub.files.openWith(File(path)) }
                null -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) { Busy(); if (part in 0.01f..0.99f) { Meter(part, Modifier.width(240.dp)); Txt(t("Trazendo do pendrive…"), Type.text, Fg.c.muted) } }
            }
        }
    }

    /** De fundo cheio: sobre uma página de letras, o vidro as deixaria aparecer por trás das daqui. */
    @Composable
    private fun BoxScope.Pill(modifier: Modifier, content: @Composable () -> Unit) = Plate(modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp), 30.dp) { Box(Modifier.padding(horizontal = 20.dp, vertical = 11.dp)) { content() } }

    @Composable
    private fun Plate(modifier: Modifier, corner: androidx.compose.ui.unit.Dp, content: @Composable BoxScope.() -> Unit) = HaloHost(modifier.background(Fg.c.raised, RoundedCornerShape(corner)).border(1.dp, Fg.c.line, RoundedCornerShape(corner)), content)

    @Composable
    private fun Document(r: Reader) {
        val modals = LocalModals.current
        var tools by remember { mutableStateOf(false) }; var finding by remember { mutableStateOf(false) }
        var hint by remember { mutableStateOf(true) }; var shown by remember { mutableStateOf(false) }
        val base = remember { FocusRequester() }
        /** A ferramenta usada por último: a barra abre nela. */
        var last by remember { mutableStateOf("ir") }
        LaunchedEffect(tools, finding, modals.stack.size) { if (!tools && !finding && modals.stack.isEmpty()) repeat(12) { if (runCatching { base.requestFocus() }.isSuccess) return@LaunchedEffect; delay(40) } }
        LaunchedEffect(Unit) { delay(if (r.resumed) 5_500 else 7_000); hint = false }
        LaunchedEffect(r.page) { shown = true; delay(1_600); shown = false }
        OnBack(finding) { finding = false; r.stopFinding() }
        OnBack(tools && !finding) { tools = false }
        var rolling by remember { mutableIntStateOf(0) }

        fun key(e: KeyEvent): Boolean {
            val down = e.action == KeyEvent.ACTION_DOWN; val code = e.keyCode
            val way = when (code) { KeyEvent.KEYCODE_DPAD_DOWN -> 1; KeyEvent.KEYCODE_DPAD_UP -> -1; else -> 0 }
            if (way != 0) {
                // Um toque anda um pedaço; segurar rola sem parar até soltar.
                if (!down) { if (rolling != 0) { rolling = 0; r.rest() } } else if (e.repeatCount == 0) r.glide(way * 0.32f) else if (r.whole) { if (e.repeatCount % 6 == 0) r.turnPage(way) } else if (rolling != way) { rolling = way; r.roll(way) }
                hint = false; return true
            }
            when (code) {
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT -> { val by = if (code == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1; if (down && (e.repeatCount == 0 || e.repeatCount % 4 == 0)) { if (r.spills) r.pan(by * 0.25f) else r.turnPage(by) }; hint = false; return true }
                KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_REWIND -> { if (down) r.turnPage(-1); return true }
                KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { if (down) r.turnPage(1); return true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_A -> { if (!down) { hint = false; tools = true }; return true }
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> { if (down && e.repeatCount == 0) modals.page(r, code - KeyEvent.KEYCODE_0); return true }
                KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_ZOOM_IN, KeyEvent.KEYCODE_NUMPAD_ADD -> { if (down) r.step(1); return true }
                KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_ZOOM_OUT, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> { if (down) r.step(-1); return true }
            }
            return false
        }

        Box(Modifier.fillMaxSize().background(if (r.dark || Fg.c.dark) Fg.c.deep else Fg.c.raised)) {
            Box(Modifier.fillMaxSize().focusRequester(base).onPreviewKeyEvent { if (tools || finding) false else key(it.nativeKeyEvent) }.focusable().leafed(r) { hint = false; if (!finding) tools = !tools }) { PagesView(r, Modifier.fillMaxSize(), pad = 0.dp, gap = 14.dp) }

            // Em que página se está: aparece ao mudar e some sozinho.
            if (!tools && !finding && !hint) AnimatedVisibility(shown, Modifier.align(Alignment.BottomEnd).padding(24.dp), enter = fadeIn(tween(120)), exit = fadeOut(tween(300))) { Box(Modifier.background(Color(0xCC181210), RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 7.dp)) { Txt("${r.page + 1} / ${r.count}", Type.label, Color.White, lines = 1) } }

            if (hint && !tools && !finding) Pill(Modifier) { Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) { if (r.resumed) Txt(t("Página {0} de {1}", r.page + 1, r.count), Type.label, Fg.c.accent, lines = 1); Say("▲ ▼", t("rolar")); Say("◀ ▶", t("trocar de página")); Say("OK", t("ferramentas")); Say(t("Voltar"), t("sair")) } }

            AnimatedVisibility(tools && !finding, Modifier.align(Alignment.BottomCenter), enter = slideInVertically(tween(180)) { it / 2 } + fadeIn(tween(140)), exit = slideOutVertically(tween(140)) { it / 2 } + fadeOut(tween(120))) {
                Tools(r, last, { last = it }, onPage = { modals.page(r) { tools = false } }, onPages = { modals.pages(r) { tools = false } }, onFind = { ask(modals, r) { finding = true; tools = false } }) { tools = false }
            }
            if (finding) Pill(Modifier) { Finding(r, { ask(modals, r) {} }) { finding = false; r.stopFinding() } }
        }
        LaunchedEffect(finding, r.searching) { if (finding && !r.searching && r.hits.isEmpty() && r.asked.isEmpty()) finding = false }
    }

    @Composable private fun Say(key: String, does: String) = Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) { Txt(key, Type.label, Fg.c.accent, lines = 1); Txt(does, Type.text, lines = 1) }

    private fun ask(modals: Modals, r: Reader, onGo: () -> Unit) = modals.type(t("Procurar no documento"), r.asked, t("Palavra ou frase"), action = t("Procurar")) { q -> if (q.isNotBlank()) { r.find(q); onGo() } }

    /** A barra de ferramentas. O nome de cada botão aparece quando ele recebe o foco. */
    @Composable
    private fun Tools(r: Reader, last: String, onLast: (String) -> Unit, onPage: () -> Unit, onPages: () -> Unit, onFind: () -> Unit, onClose: () -> Unit) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { repeat(12) { delay(30); if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect } }
        fun at(id: String) = if (id == last) first else null
        Plate(Modifier.padding(bottom = 24.dp), 32.dp) { Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            Row(Modifier.widthIn(max = 700.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Txt(r.name, Type.label, modifier = Modifier.weight(1f, fill = false), lines = 1); Txt(t("Página {0} de {1}", r.page + 1, r.count) + "  •  " + if (r.whole) t("Folha inteira") else "${r.zoom}%", Type.text, Fg.c.muted, lines = 1) }
            Row(Modifier.keepFocus(), Arrangement.spacedBy(8.dp)) {
                Bud(Ic.hash, t("Ir para a página"), requester = at("ir")) { onLast("ir"); onPage() }
                Bud(Ic.grid, t("Páginas e sumário"), requester = at("paginas")) { onLast("paginas"); onPages() }
                Spacer(Modifier.width(6.dp))
                Bud(Ic.minus, t("Diminuir"), requester = at("menos")) { onLast("menos"); r.step(-1) }
                Bud(Ic.plus, t("Aumentar"), requester = at("mais")) { onLast("mais"); r.step(1) }
                Bud(if (r.whole) Ic.space else Ic.file, if (r.whole) t("Largura da tela") else t("Folha inteira"), requester = at("caber")) { onLast("caber"); if (r.whole) r.fitWidth() else r.fitPage() }
                Bud(Ic.refresh, t("Girar"), requester = at("girar")) { onLast("girar"); r.rotate() }
                Bud(Ic.bookOpen, t("Duas páginas"), on = r.pair, requester = at("duas")) { onLast("duas"); r.book(!r.pair) }
                Spacer(Modifier.width(6.dp))
                Bud(Ic.search, t("Procurar palavras"), requester = at("procurar")) { onLast("procurar"); onFind() }
                Bud(Ic.bookmark, if (r.marked()) t("Tirar a marca") else t("Marcar esta página"), on = r.marked(), requester = at("marcar")) { onLast("marcar"); r.mark() }
                Bud(Ic.slides, t("Apresentar em tela cheia"), requester = at("apresentar")) { onLast("apresentar"); val f = File(path); val n = hub.decks.of(f); hub.decks.save(n.copy(tone = 0, time = System.currentTimeMillis())); StageActivity.open(this@PdfActivity, f, r.page); finishAndRemoveTask() }
                Bud(Ic.moon, t("Fundo escuro"), on = r.dark, requester = at("escuro")) { onLast("escuro"); r.night(!r.dark) }
                Spacer(Modifier.width(6.dp))
                Bud(Ic.x, t("Voltar a ler"), requester = at("fechar")) { onClose() }
            }
        } }
    }

    @Composable
    private fun Finding(r: Reader, onAgain: () -> Unit, onClose: () -> Unit) {
        val next = remember { FocusRequester() }
        LaunchedEffect(Unit) { repeat(14) { delay(40); if (runCatching { next.requestFocus() }.isSuccess) return@LaunchedEffect } }
        Row(Modifier.keepFocus(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Column(Modifier.width(250.dp)) { Txt(r.asked, Type.label, lines = 1); Txt(said(r), Type.small, Fg.c.muted, lines = 2) }
            Bud(Ic.up, t("Anterior")) { r.next(-1) }; Bud(Ic.down, t("Seguinte"), requester = next) { r.next(1) }
            Bud(Ic.pencil, t("Outra palavra"), onClick = onAgain); Bud(Ic.x, t("Fechar a busca"), onClick = onClose)
        }
    }

    companion object {
        fun open(c: Context, f: File) = c.startActivity(Intent(c, PdfActivity::class.java).putExtra("arquivo", f.path).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Escolher a página só com as setas: para os lados, uma a uma; para cima e para baixo, de dez em dez. Os números também servem. */
fun Modals.page(r: Reader, start: Int = -1, onGo: () -> Unit = {}) = open { close ->
    var n by remember { mutableIntStateOf(if (start > 0) start.coerceAtMost(r.count) else r.page + 1) }; var typed by remember { mutableStateOf(if (start > 0) "$start" else "") }
    val at = remember { FocusRequester() }; LaunchedEffect(Unit) { repeat(12) { delay(30); if (runCatching { at.requestFocus() }.isSuccess) return@LaunchedEffect } }
    Sheet(t("Ir para a página"), width = 430.dp) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp).focusRequester(at).onPreviewKeyEvent { k ->
            val e = k.nativeKeyEvent; val c = e.keyCode; val fast = if (e.repeatCount > 12) 5 else 1
            val by = when (c) { KeyEvent.KEYCODE_DPAD_RIGHT -> fast; KeyEvent.KEYCODE_DPAD_LEFT -> -fast; KeyEvent.KEYCODE_DPAD_UP -> 10 * fast; KeyEvent.KEYCODE_DPAD_DOWN -> -10 * fast; else -> 0 }
            when {
                by != 0 -> { if (e.action == KeyEvent.ACTION_DOWN) { typed = ""; n = (n + by).coerceIn(1, r.count) }; true }
                c in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> { if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) { typed = (typed + (c - KeyEvent.KEYCODE_0)).takeLast(5); val v = typed.toIntOrNull() ?: 0; if (v > r.count) typed = "${c - KeyEvent.KEYCODE_0}"; (typed.toIntOrNull() ?: 0).takeIf { it in 1..r.count }?.let { n = it } }; true }
                c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER || c == KeyEvent.KEYCODE_NUMPAD_ENTER -> { if (e.action == KeyEvent.ACTION_UP) { close(); onGo(); r.go(n - 1) }; true }
                else -> false
            }
        }.focusable(), Arrangement.spacedBy(24.dp), Alignment.CenterVertically) {
            Leaflet(r, n - 1, Modifier.height(200.dp), true)
            Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                Txt("$n", Type.hero.copy(fontSize = Type.hero.fontSize * 1.9f), Fg.c.accent, lines = 1); Txt(t("de {0}", r.count), Type.text, Fg.c.muted, lines = 1)
                Txt(t("◀ ▶ de uma em uma, ▲ ▼ de dez em dez. OK vai."), Type.small, Fg.c.muted, align = TextAlign.Center)
            }
        }
    }
}

/** Todas as páginas em miniatura, as marcadas e o sumário, quando o livro traz um. */
fun Modals.pages(r: Reader, onGo: () -> Unit = {}) = open { close ->
    val topics = r.topics.orEmpty(); var tab by remember { mutableStateOf("todas") }
    val at = remember { FocusRequester() }; LaunchedEffect(tab) { repeat(14) { delay(50); if (runCatching { at.requestFocus() }.isSuccess) return@LaunchedEffect } }
    Glass(Modifier.width(820.dp).height(490.dp)) {
        Column(Modifier.padding(start = 26.dp, end = 26.dp, top = 22.dp)) {
            Row(Modifier.keepFocus(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Txt(t("Páginas"), Type.title, modifier = Modifier.weight(1f), lines = 1)
                Chip(t("Todas"), tab == "todas") { tab = "todas" }; if (r.marks.isNotEmpty()) Chip(t("Marcadas"), tab == "marcas") { tab = "marcas" }; if (topics.isNotEmpty()) Chip(t("Sumário"), tab == "sumario") { tab = "sumario" }
            }
            if (tab == "sumario") {
                val here = topics.indexOfLast { it.page in 0..r.page }.coerceAtLeast(0); val s = rememberLazyListState((here - 3).coerceAtLeast(0))
                LazyColumn(Modifier.fillMaxSize().padding(top = 10.dp).keepFocus(), s, contentPadding = PaddingValues(bottom = 24.dp)) { itemsIndexed(topics) { i, x -> Line(x.title, value = if (x.page >= 0) "${x.page + 1}" else null, requester = if (i == here) at else null, modifier = Modifier.padding(start = (18 * x.level.coerceAtMost(4)).dp)) { if (x.page >= 0) { close(); onGo(); r.go(x.page) } } } }
            } else {
                val l = if (tab == "marcas") r.marks.toList() else List(r.count) { it }; val here = l.indexOf(r.page).coerceAtLeast(0); val s = rememberLazyGridState((here - 6).coerceAtLeast(0))
                LazyVerticalGrid(GridCells.Fixed(6), Modifier.fillMaxSize().padding(top = 10.dp).keepFocus(), s, contentPadding = PaddingValues(6.dp, 8.dp, 6.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(l.size, key = { l[it] }) { k -> val i = l[k]; val touch = rememberTouch()
                        Column(Modifier.tv(touch, corner = 12.dp, requester = if (k == here) at else null) { close(); onGo(); r.go(i) }.padding(6.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) { Leaflet(r, i, Modifier.fillMaxWidth(), i == r.page); Txt("${i + 1}", Type.small, if (i == r.page) Fg.c.accent else Fg.c.muted, lines = 1) } }
                }
            }
        }
    }
}

@Composable
private fun Leaflet(r: Reader, i: Int, modifier: Modifier, on: Boolean) {
    val pic by produceState<ImageBitmap?>(r.pages.peek(i, r.turn, 224), i, r.turn) { delay(90); value = r.pages.whole(i, r.turn, 224) }
    Box(modifier.aspectRatio(r.pages.ratio(i, r.turn).coerceIn(0.4f, 2.4f)).clip(RoundedCornerShape(5.dp)).background(Color.White).border(if (on) 2.dp else 1.dp, if (on) Fg.c.accent else Fg.c.line, RoundedCornerShape(5.dp))) { pic?.let { Image(it, null, Modifier.fillMaxSize()) }; if (i in r.marks) Icon(Ic.bookmark, 20.dp, Color(0xFFFF9A3C), true, Modifier.align(Alignment.TopEnd).padding(end = 3.dp)) }
}
