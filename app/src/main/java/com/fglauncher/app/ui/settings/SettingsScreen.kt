package com.fglauncher.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.lamp
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalActive
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Modals
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.Pivot
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.SliderLine
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.keepFocus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

class Range(val value: Int, val range: IntRange, val step: Int, val unit: String = "%", val set: (Int) -> Unit)

/** Uma linha de ajuste. Os textos chegam aqui já traduzidos. */
/** [needs]: a peça da TV de que a linha depende existe. Sem ela, a linha não aparece: ver [com.fglauncher.app.system.Device]. */
class Item(val title: String, val detail: String? = null, val glyph: Glyph? = null, val value: String? = null, val on: Boolean? = null, val slide: Range? = null, val needs: Boolean = true, val run: () -> Unit = {})

class Section(val id: String, val title: String, val glyph: Glyph, val note: String, val head: (@Composable () -> Unit)? = null, val items: List<Item>)

/** Seção a abrir ao entrar nos ajustes, quando o caminho veio da busca. */
val openAt = MutableStateFlow<String?>(null)

/** Todos os ajustes, para a busca: seção e título. */
fun settingsIndex(): List<Pair<String, String>> {
    val hub = com.fglauncher.app.MainActivity.current?.let { Hub.get(it) } ?: return emptyList()
    return sections(hub, hub.store.now, Modals()) {}.flatMap { s -> s.items.map { s.id to it.title } + (s.id to s.title) }.distinct()
}

@Composable
fun SettingsScreen(hub: Hub) {
    val conf = Fg.conf
    val modals = LocalModals.current
    val active = LocalActive.current
    val access by hub.tv.access.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    var at by rememberSaveable { mutableStateOf(openAt.value ?: "aparencia") }
    // A seção só troca quando o foco descansa nela: passar depressa pela lista não monta uma por uma.
    var shown by remember { mutableStateOf(at) }
    var enter by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { hub.tv.refresh(); tick++ }
    val news by hub.updater.state.collectAsState()
    val lamp = hub.store.lamp()
    val all = remember(conf, lamp, access, tick, news::class) { sections(hub, conf.copy(warmth = lamp.warmth, dim = lamp.dim), modals) { tick++ } }
    val first = remember { FocusRequester() }
    val inside = remember { FocusRequester() }
    val wanted by openAt.collectAsState()
    LaunchedEffect(active, wanted) {
        if (!active) return@LaunchedEffect
        wanted?.let { at = it; shown = it; openAt.value = null; repeat(2) { withFrameNanos { } } }
        repeat(20) { if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect; delay(24) }
    }
    LaunchedEffect(at) { if (shown != at) { delay(90); shown = at } }
    LaunchedEffect(shown, enter) { if (enter) { repeat(10) { withFrameNanos { }; if (runCatching { inside.requestFocus() }.isSuccess) { enter = false; return@LaunchedEffect } }; enter = false } }
    Row(Modifier.fillMaxSize().padding(start = 36.dp)) {
        Column(Modifier.width(262.dp).fillMaxHeight().onPreviewKeyEvent { e ->
            val k = e.nativeKeyEvent
            val toward = if (com.fglauncher.app.core.I18n.rtl) android.view.KeyEvent.KEYCODE_DPAD_LEFT else android.view.KeyEvent.KEYCODE_DPAD_RIGHT
            if (k.keyCode == toward && k.action == android.view.KeyEvent.ACTION_DOWN && shown != at) { shown = at; enter = true; true } else false
        }) {
            Txt(t("Ajustes"), Type.hero, modifier = Modifier.padding(start = 16.dp, top = 30.dp, bottom = 8.dp))
            Pivot(0.4f) {
                Column(Modifier.fillMaxSize().keepFocus().verticalScroll(rememberScrollState()).padding(bottom = 40.dp), Arrangement.spacedBy(1.dp)) {
                    all.forEachIndexed { i, s -> key(s.id) { Line(s.title, glyph = s.glyph, requester = if (s.id == at) first else null, onFocus = { at = s.id }) { at = s.id; shown = s.id; enter = true } } }
                }
            }
        }
        Glass(Modifier.fillMaxSize().padding(start = 18.dp, end = 40.dp, top = 28.dp, bottom = 26.dp), corner = 30.dp) {
            val n = all.indexOfFirst { it.id == shown }.coerceAtLeast(0)
            key(shown) { Page(all[n], Modifier.focusRequester(inside)) }
        }
    }
}

/** O miolo de uma seção. Entra deslizando um pouco, já com tudo montado. */
@Composable
private fun Page(s: Section, modifier: Modifier) {
    val k = remember { Mola(0f, 900f) }
    LaunchedEffect(Unit) { k.to(1f) }
    Pivot(0.42f) {
        Column(modifier.fillMaxSize().keepFocus().graphicsLayer { alpha = k.value.coerceIn(0f, 1f); translationX = (1 - k.value) * 18.dp.toPx(); compositingStrategy = CompositingStrategy.ModulateAlpha }
            .verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 22.dp, bottom = 40.dp), Arrangement.spacedBy(2.dp)) {
            Txt(s.note, Type.text, Fg.c.muted, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
            s.head?.invoke()
            s.items.forEach { i ->
                val r = i.slide
                if (r != null) SliderLine(i.title, r.value, r.range, r.step, r.unit, i.glyph, i.detail) { r.set(it) }
                else Line(i.title, i.detail, i.glyph, i.value, on = i.on) { i.run() }
            }
        }
    }
}

/** Depois de mudar a taxa da tela: se a imagem sumir, ninguém responde, e tudo volta sozinho. */
@Composable
fun KeepRate(close: () -> Unit, undo: () -> Unit) {
    var left by remember { mutableIntStateOf(12) }
    LaunchedEffect(Unit) { while (left > 0) { delay(1_000); left-- }; undo(); close() }
    Sheet(t("A imagem ficou boa?"), t("Sem resposta, volta ao que era em {0} segundos.", left)) { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Button(t("Voltar ao que era")) { undo(); close() }; Button(t("Ficou boa"), primary = true) { close() } } }
}
