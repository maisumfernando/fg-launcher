package com.fglauncher.app.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Modals
import com.fglauncher.app.ui.kit.Pivot
import com.fglauncher.app.ui.kit.SliderLine
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.keepFocus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

class Range(val value: Int, val range: IntRange, val step: Int, val unit: String = "%", val set: (Int) -> Unit)

/** Uma linha de ajuste. Os textos chegam aqui já traduzidos. */
class Item(val title: String, val detail: String? = null, val glyph: Glyph? = null, val value: String? = null, val on: Boolean? = null, val slide: Range? = null, val run: () -> Unit = {})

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
    val access by hub.tv.access.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    var at by rememberSaveable { mutableStateOf(openAt.value ?: "aparencia") }
    LaunchedEffect(Unit) { openAt.value = null }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { hub.tv.refresh(); tick++ }
    val all = remember(conf, access, tick) { sections(hub, conf, modals) { tick++ } }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { repeat(20) { if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect; delay(40) } }
    Row(Modifier.fillMaxSize().padding(start = 40.dp)) {
        Column(Modifier.width(262.dp).fillMaxHeight()) {
            Txt(t("Ajustes"), Type.hero, modifier = Modifier.padding(start = 16.dp, top = 30.dp, bottom = 8.dp))
            Pivot(0.4f) {
                val rail = rememberLazyListState((all.indexOfFirst { it.id == at } - 3).coerceAtLeast(0))
                LazyColumn(Modifier.fillMaxSize().keepFocus(), rail, contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    itemsIndexed(all, key = { _, s -> s.id }) { _, s -> Line(s.title, glyph = s.glyph, requester = if (s.id == at) first else null, onFocus = { at = s.id }) { at = s.id } }
                }
            }
        }
        AnimatedContent(at, Modifier.fillMaxSize(), transitionSpec = { (fadeIn(tween(200, 40)) + slideInHorizontally(tween(260)) { it / 18 }) togetherWith fadeOut(tween(90)) }, label = "seção") { id ->
            val s = all.first { it.id == id }
            Pivot(0.42f) {
                LazyColumn(Modifier.fillMaxSize().keepFocus(), contentPadding = PaddingValues(start = 34.dp, end = 52.dp, top = 36.dp, bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    item("nota") { Txt(s.note, Type.text, Fg.c.muted, Modifier.padding(start = 16.dp, bottom = 12.dp)) }
                    s.head?.let { h -> item("topo") { h() } }
                    itemsIndexed(s.items) { _, i ->
                        val r = i.slide
                        if (r != null) SliderLine(i.title, r.value, r.range, r.step, r.unit, i.glyph, i.detail) { r.set(it) }
                        else Line(i.title, i.detail, i.glyph, i.value, on = i.on) { i.run() }
                    }
                }
            }
        }
    }
}
