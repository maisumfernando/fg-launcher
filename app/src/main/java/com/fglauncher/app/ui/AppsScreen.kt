package com.fglauncher.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.Place
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.RowKind
import com.fglauncher.app.core.RowSpec
import com.fglauncher.app.core.t
import com.fglauncher.app.data.AppKind
import com.fglauncher.app.data.InputEntry
import com.fglauncher.app.data.detailOf
import com.fglauncher.app.data.nameOf
import com.fglauncher.app.data.shown
import com.fglauncher.app.files.FilesRepo
import com.fglauncher.app.system.ActionInfo
import com.fglauncher.app.system.Actions
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Chip
import com.fglauncher.app.ui.kit.Empty
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalActive
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Modals
import com.fglauncher.app.ui.kit.Pivot
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.Typing
import com.fglauncher.app.ui.kit.body
import com.fglauncher.app.ui.kit.confirm
import com.fglauncher.app.ui.kit.enterOn
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.lane
import com.fglauncher.app.ui.kit.info
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.kit.pin
import com.fglauncher.app.ui.kit.tv
import com.fglauncher.app.ui.kit.type
import com.fglauncher.app.ui.settings.settingsIndex
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Abre um aplicativo, pedindo o código antes se ele estiver trancado. */
fun openApp(hub: Hub, modals: Modals, pkg: String) {
    val c = hub.store.now
    if (pkg in c.locked && c.pinHash.isNotEmpty()) modals.pin(t("Código para abrir {0}", hub.apps.labelOf(pkg)), c.pinHash) { hub.apps.launch(pkg) }
    else if (!hub.apps.launch(pkg)) hub.toast(t("Este aplicativo não pôde ser aberto"))
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) = Txt(text, Type.hero, modifier = modifier.padding(start = 52.dp, top = 30.dp, bottom = 10.dp), lines = 1)

@Composable
fun AppsScreen(hub: Hub) {
    val conf = Fg.conf
    val all by hub.apps.all.collectAsState()
    val modals = LocalModals.current
    var filter by rememberSaveable { mutableStateOf("") }
    val first = remember { FocusRequester() }
    val shown = remember(all, conf.hidden, filter) {
        when (filter) {
            "hidden" -> all.filter { it.pkg in conf.hidden }
            "new" -> all.filter { it.pkg !in conf.hidden && !it.system }.sortedByDescending { it.installed }.take(16)
            "" -> all.filter { it.pkg !in conf.hidden }
            else -> all.filter { it.pkg !in conf.hidden && it.kind.name == filter }
        }
    }
    val active = LocalActive.current
    val grid = rememberLazyGridState()
    LaunchedEffect(active) { if (active) { filter = ""; grid.scrollToItem(0); repeat(20) { if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect; delay(24) } } }
    Column(Modifier.fillMaxSize()) {
        ScreenTitle(t("Aplicativos"))
        LazyRow(Modifier.lane(), contentPadding = PaddingValues(horizontal = 52.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            item { Chip(t("Todos"), filter == "", onFocus = { filter = "" }) { filter = "" } }
            items(AppKind.entries.filter { k -> all.any { it.kind == k && it.pkg !in conf.hidden } }) { k -> Chip(t(k.label), filter == k.name, onFocus = { filter = k.name }) { filter = k.name } }
            item { Chip(t("Instalados há pouco"), filter == "new", onFocus = { filter = "new" }) { filter = "new" } }
            if (conf.hidden.isNotEmpty()) item { Chip(t("Escondidos"), filter == "hidden", Ic.eyeOff) { filter = "hidden" } }
        }
        Pivot(0.32f) {
            LazyVerticalGrid(GridCells.Adaptive(cardWidth() + 4.dp), Modifier.fillMaxSize().keepFocus(), grid, contentPadding = PaddingValues(start = 52.dp, end = 52.dp, top = 18.dp, bottom = 70.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                itemsIndexed(shown, key = { _, a -> a.pkg }) { i, a ->
                    AppCard(hub, a.pkg, requester = if (i == 0) first else null, onLong = { modals.open { close -> AppMenu(hub, a.pkg, null, close, null) } }) { openApp(hub, modals, a.pkg) }
                }
            }
        }
    }
}

/** O menu de segurar OK: tudo o que se faz com um aplicativo, sem sair do lugar. */
@Composable
fun AppMenu(hub: Hub, pkg: String, row: RowSpec?, close: () -> Unit, onMove: (() -> Unit)?) {
    val conf = Fg.conf
    val modals = LocalModals.current
    val art = rememberArt(hub, pkg)
    val size by produceState<com.fglauncher.app.data.AppsRepo.Size?>(null, pkg) { value = hub.apps.sizeOf(pkg) }
    val fav = pkg in conf.favorites
    val system = hub.apps.all.collectAsState().value.firstOrNull { it.pkg == pkg }?.system == true
    Glass(Modifier.width(440.dp).heightIn(max = 490.dp)) {
        Column(Modifier.padding(22.dp)) {
            Row(Modifier.padding(start = 8.dp, bottom = 12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                art?.icon?.let { androidx.compose.foundation.Image(it.asImageBitmap(), null, Modifier.size(46.dp)) }
                Column { Txt(hub.apps.labelOf(pkg), Type.title, lines = 1); size?.let { Txt(t("Ocupa {0}", FilesRepo.size(it.total)), Type.small, Fg.c.muted) } }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (onMove != null) item { Line(t("Mover"), glyph = Ic.move) { close(); onMove() } }
                item { Line(if (fav) t("Tirar dos favoritos") else t("Pôr nos favoritos"), glyph = Ic.star) { hub.store.edit { c -> c.copy(favorites = if (fav) c.favorites - pkg else c.favorites + pkg) }; close() } }
                if (row?.kind == RowKind.GROUP) item { Line(t("Tirar deste grupo"), glyph = Ic.minus) { hub.store.edit { c -> c.copy(rows = c.rows.map { if (it.id == row.id) it.copy(apps = it.apps - pkg) else it }) }; close() } }
                item {
                    Line(t("Pôr num grupo"), glyph = Ic.folder) {
                        close()
                        val groups = hub.store.now.rows.filter { it.kind == RowKind.GROUP }
                        modals.pick<String>(t("Pôr num grupo"), groups.map { it.id to t(it.title) } + ("+" to t("Criar um grupo")), null) { id ->
                            if (id == "+") modals.type(t("Nome do grupo"), hint = t("Exemplo: Crianças")) { name -> if (name.isNotEmpty()) hub.store.edit { it.copy(rows = it.rows + RowSpec(UUID.randomUUID().toString().take(8), RowKind.GROUP, name, apps = listOf(pkg))) } }
                            else hub.store.edit { c -> c.copy(rows = c.rows.map { if (it.id == id && pkg !in it.apps) it.copy(apps = it.apps + pkg) else it }) }
                        }
                    }
                }
                item { Line(t("Mudar o nome"), glyph = Ic.pencil) { close(); modals.type(t("Mudar o nome"), hub.apps.labelOf(pkg)) { v -> hub.store.edit { it.copy(names = if (v.isEmpty()) it.names - pkg else it.names + (pkg to v)) } } } }
                item {
                    Line(t("Trocar a capa"), glyph = Ic.image) {
                        close()
                        val photos = hub.apps.covers.choices(hub.photos.mine); val now = conf.covers[pkg]
                        // Do celular direto para a capa: a imagem não passa pelo papel de parede.
                        fun receive() { hub.apps.covers.awaiting = pkg; modals.open { done ->
                            androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (hub.apps.covers.awaiting == pkg) hub.apps.covers.awaiting = null } }
                            val worn = hub.store.config.collectAsState().value.covers[pkg]
                            LaunchedEffect(worn) { if (worn != null && worn != now) { done(); hub.toast(t("Esta é a nova capa de {0}", hub.apps.labelOf(pkg))) } }
                            PhoneSheet(hub, done, "#enviar")
                        } }
                        modals.pick(t("Trocar a capa"), listOf("" to t("Capa original"), "+" to t("Enviar do celular")) + photos.map { it.path to it.nameWithoutExtension }, hub.apps.covers.source(pkg, photos)?.path ?: now.orEmpty()) { p -> if (p == "+") receive() else hub.scope.launch { if (!hub.apps.covers.wear(pkg, p.takeIf { it.isNotEmpty() }?.let { java.io.File(it) })) hub.toast(t("Este arquivo não pôde ser lido")) } }
                    }
                }
                item {
                    val locked = pkg in conf.locked
                    Line(if (locked) t("Destrancar") else t("Trancar com código"), glyph = if (locked) Ic.lockOpen else Ic.lock) {
                        close()
                        fun flip() = hub.store.edit { c -> c.copy(locked = if (locked) c.locked - pkg else c.locked + pkg) }
                        if (hub.store.now.pinHash.isEmpty()) modals.pin(t("Crie um código de quatro números"), null) { p -> hub.store.edit { it.copy(pinHash = com.fglauncher.app.core.Store.hash(p)) }; flip() } else modals.pin(t("Digite o código"), hub.store.now.pinHash) { flip() }
                    }
                }
                item { val h = pkg in conf.hidden; Line(if (h) t("Mostrar de novo") else t("Esconder"), glyph = if (h) Ic.eye else Ic.eyeOff) { hub.store.edit { c -> c.copy(hidden = if (h) c.hidden - pkg else c.hidden + pkg) }; close() } }
                item { Line(t("Encerrar agora"), t("Fecha o aplicativo e libera a memória dele"), Ic.stop) { close(); hub.scope.launch { hub.apps.stop(pkg); hub.toast(t("{0} foi encerrado", hub.apps.labelOf(pkg))) } } }
                item { Line(t("Permissões e armazenamento"), glyph = Ic.info) { close(); hub.tv.openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg) } }
                item { Line(t("Ver na loja"), glyph = Ic.shoppingBag) { close(); hub.tv.open(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))) } }
                if (!system) item { Line(t("Desinstalar"), glyph = Ic.trash) { close(); hub.apps.uninstall(pkg) } }
            }
        }
    }
}

/** Pergunta antes: o arranjo da pessoa se perde. */
fun com.fglauncher.app.ui.kit.Modals.factoryShortcuts(hub: Hub, then: () -> Unit = {}) = confirm(t("Voltar aos atalhos de fábrica?"), t("Os atalhos que você pôs, tirou ou mudou de lugar voltam ao começo."), t("Voltar aos de fábrica")) {
    hub.store.edit { it.copy(shortcuts = Config.defaultShortcuts, shortcutsBelow = Config.defaultBelow) }; then()
}

@Composable
fun ShortcutMenu(hub: Hub, id: String, close: () -> Unit, below: Boolean = false, onFollow: (String) -> Unit = {}, onMove: () -> Unit) {
    val modals = LocalModals.current
    val conf = Fg.conf
    val list = if (below) conf.shortcutsBelow else conf.shortcuts
    val total = conf.shortcuts.size + conf.shortcutsBelow.size
    Sheet(Actions.info(hub, id).title, glyph = Actions.info(hub, id).glyph) {
        if (list.size > 1) Line(t("Mover"), glyph = Ic.move) { close(); onMove() }
        Line(if (below) t("Passar para a fileira de cima") else t("Passar para a fileira de baixo"), glyph = if (below) Ic.up else Ic.down) { hub.store.edit { it.withShortcut(id, !below) }; onFollow(id); close() }
        Line(t("Adicionar outro atalho"), glyph = Ic.plus) { close(); modals.open { c2 -> ActionPicker(hub, c2) { new -> hub.store.edit { if (new in it.shortcuts || new in it.shortcutsBelow) it else it.withShortcut(new, below) } } } }
        if (total > 1) Line(t("Tirar este atalho"), glyph = Ic.trash) { val i = list.indexOf(id); (list.getOrNull(i + 1) ?: list.getOrNull(i - 1) ?: (if (below) conf.shortcuts else conf.shortcutsBelow).firstOrNull())?.let(onFollow); hub.store.edit { it.withoutShortcut(id) }; close() }
        if (conf.shortcuts != Config.defaultShortcuts || conf.shortcutsBelow != Config.defaultBelow) Line(t("Atalhos de fábrica"), t("Volta às duas fileiras que vêm prontas"), Ic.undo) { close(); modals.factoryShortcuts(hub) { onFollow(Config.defaultShortcuts.first()) } }
    }
}

/** O que dá para fazer com uma entrada da TV. "Detalhes" mostra os dados crus: às vezes, só o nome do pacote explica de onde ela vem. */
@Composable
fun InputMenu(hub: Hub, x: InputEntry, close: () -> Unit, onMove: () -> Unit) {
    val modals = LocalModals.current
    val conf = Fg.conf
    val key = "input:" + x.id
    val about = listOf(if (key in conf.names || x.antenna) x.label else "", if (x.from.isEmpty()) "" else t("Do aplicativo {0}", x.from), if (x.joined.isEmpty()) "" else x.joined.joinToString(", ") { it.label })
    com.fglauncher.app.ui.settings.Tall(conf.nameOf(x), about.filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { null }, width = 480, foot = { Button(t("Fechar")) { close() } }) {
        item { Line(t("Abrir"), glyph = Ic.play) { close(); Actions.run(hub, key) } }
        items(x.joined, key = { it.id }) { j -> Line(t("Abrir só {0}", j.label), glyph = Ic.tv) { close(); Actions.run(hub, "input:" + j.id) } }
        item { Line(t("Mover"), glyph = Ic.move) { close(); onMove() } }
        item { Line(t("Mudar o nome"), glyph = Ic.pencil) { close(); modals.type(t("Mudar o nome"), conf.nameOf(x)) { v -> hub.store.edit { it.copy(names = if (v.isBlank()) it.names - key else it.names + (key to v.trim())) } } } }
        item { Line(t("Esconder"), t("Volta em Ajustes, Entradas e HDMI"), Ic.eyeOff) { hub.store.edit { it.copy(inputsHidden = it.inputsHidden - x.id + x.id) }; close() } }
        if (x.facts.isNotEmpty()) item { Line(t("Detalhes"), glyph = Ic.info) { modals.info(t("Detalhes"), x.facts.joinToString("\n")) } }
    }
}

/**
 * Escolha de uma ação: serve aos atalhos, aos botões do controle, aos painéis e às macros.
 * @param title a pergunta, quando a comum não basta.
 * @param start a aba aberta primeiro: "fixed" são as ações, "apps" os aplicativos.
 * @param blocks o que só existe em quem chama, como os blocos do painel rápido, numa aba própria.
 * @param blocksTitle o nome dessa aba.
 * @param without o que não serve para quem chama.
 * @param none o texto da linha que tira a função, e [onNone] o que ela faz.
 */
@Composable
fun ActionPicker(hub: Hub, close: () -> Unit, withWait: Boolean = false, title: String = t("O que deve acontecer?"), start: String = "fixed", none: String? = null, onNone: () -> Unit = {}, blocks: List<String> = emptyList(), blocksTitle: String = t("Do painel"), without: (String) -> Boolean = { false }, onPick: (String) -> Unit) {
    val modals = LocalModals.current
    val conf = Fg.conf
    val all by hub.apps.all.collectAsState()
    val everyInput by hub.apps.inputs.collectAsState()
    val inputs = conf.shown(everyInput)
    var tab by remember { mutableStateOf(if (blocks.isEmpty()) start else "blocks") }
    // Os favoritos primeiro: é quase sempre um deles que se quer num botão.
    val apps = remember(all) { all.sortedBy { a -> conf.favorites.indexOf(a.pkg).let { if (it < 0) Int.MAX_VALUE else it } } }
    fun done(id: String) { close(); onPick(id) }
    val spots = remember { com.fglauncher.app.ui.kit.Spots() }
    @Composable fun Tab(id: String, label: String) = Chip(label, tab == id, requester = spots[id], onFocus = { tab = id }) { tab = id }
    Glass(Modifier.width(620.dp).height(470.dp)) {
        Column(Modifier.padding(24.dp), Arrangement.spacedBy(12.dp)) {
            Txt(title, Type.title, lines = 1)
            LazyRow(Modifier.enterOn { spots[tab] }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (blocks.isNotEmpty()) item(key = "blocks") { Tab("blocks", blocksTitle) }
                for ((id, label) in listOf("fixed" to t("Ações"), "apps" to t("Aplicativos")).let { if (start == "apps") it.reversed() else it }) item(key = id) { Tab(id, label) }
                item(key = "tools") { Tab("tools", t("Ferramentas e jogos")) }
                item(key = "five") { Tab("five", t("Painéis")) }
                if (inputs.isNotEmpty() || conf.cameras.isNotEmpty() || conf.macros.isNotEmpty() || conf.learned.isNotEmpty()) item(key = "mine") { Tab("mine", t("Meus itens")) }
                item(key = "more") { Tab("more", t("Mais opções")) }
            }
            // Uma lista para cada aba. Numa lista só, a que entrava continuava de onde a outra estava: com um item em comum, ele puxava a rolagem e o foco.
            key(tab) { LazyColumn(Modifier.fillMaxWidth().keepFocus(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (none != null) item(key = "none") { Line(none, glyph = Ic.undo) { close(); onNone() } }
                when (tab) {
                    "five" -> {
                        items(conf.fives, key = { it.id }) { f -> Line(f.name.ifEmpty { t("Painel de cinco funções") }, com.fglauncher.app.ui.settings.summary(hub, f), Ic.move) { done("five:" + f.id) } }
                        item(key = "novo") { Line(t("Criar um painel de cinco funções"), t("Uma em cada seta e uma no OK, por cima de qualquer aplicativo"), Ic.plus) { close(); com.fglauncher.app.ui.settings.newFive(hub, modals) { id -> onPick("five:$id") } } }
                        item(key = "rapido") { Line(t("Painel rápido"), t("Volume, luz, avisos e os seus blocos"), Ic.sliders) { done("panel") } }
                        item(key = "barra") { Line(t("Barra de aplicativos"), t("Os últimos abertos e os favoritos, por cima do que estiver na tela"), Ic.dotsV) { done("strip") } }
                    }
                    "blocks" -> items(blocks, key = { it }) { b -> val a = Actions.info(hub, b); Line(a.title, t(a.hint), a.glyph) { done(b) } }
                    "tools" -> items(com.fglauncher.app.ui.tools.THINGS, key = { it.id }) { x -> Line(t(x.title), t(x.note), x.glyph) { done(Config.TOOL + x.id) } }
                    "fixed" -> items(Actions.fixed.filter { hub.device.offers(it.id) && !without(it.id) }, key = { it.id }) { a -> Line(t(a.title), t(a.hint), a.glyph) { done(a.id) } }
                    "apps" -> items(apps, key = { it.pkg }) { a -> Line(hub.apps.labelOf(a.pkg), lead = { ActionIcon(hub, "app:" + a.pkg, 26.dp) }) { done("app:" + a.pkg) } }
                    "mine" -> {
                        items(inputs, key = { "i" + it.id }) { x -> Line(conf.nameOf(x), if (x.from.isNotEmpty()) t("Do aplicativo {0}", x.from) else conf.detailOf(x), if (x.hdmi) Ic.input else Ic.tv) { done("input:" + x.id) } }
                        items(conf.cameras, key = { "c" + it.id }) { x -> Line(x.name, t("Tela cheia"), Ic.camera) { done("cam:" + x.id) } }
                        items(conf.cameras, key = { "f" + it.id }) { x -> Line(x.name, t("Janela flutuante sobre o que estiver aberto"), Ic.camera) { done("camfloat:" + x.id) } }
                        items(conf.macros.filter { !without("macro:" + it.id) }, key = { "m" + it.id }) { x -> Line(x.name, glyph = Ic.lightning) { done("macro:" + x.id) } }
                        items(conf.learned, key = { "l" + it.id }) { x -> Line(x.title, x.options.joinToString(", ") { it.label }, Ic.faders) { done("learn:" + x.id) } }
                    }
                    "more" -> {
                        if (withWait) item { Line(t("Esperar"), t("Uma pausa entre dois passos"), Ic.hourglass) { modals.pick(t("Esperar"), listOf(300, 700, 1500, 3000, 5000, 10000).map { it to "${it / 1000.0} s" }, 700) { done("wait:$it") } } }
                        item { Line(t("Abrir um site ou link"), glyph = Ic.globe) { modals.type(t("Endereço"), "https://") { if (it.length > 9) done("url:$it") } } }
                        item { Line(t("Digitar um texto"), t("Um e-mail ou frase que você usa sempre"), Ic.keyboard) { modals.type(t("Texto")) { if (it.isNotEmpty()) done("text:$it") } } }
                        item { Line(t("Chamar um endereço da casa"), t("Para automações: lâmpadas, tomadas, Home Assistant"), Ic.link) { modals.type(t("Endereço"), "http://", t("Para enviar dados, escreva POST antes do endereço")) { if (it.length > 8) done("http:$it") } } }
                        item { Line(t("Tocar num ponto da tela"), t("Posição em pixels, por exemplo 960,540"), Ic.cursorClick) { modals.type(t("Ponto da tela"), "960,540") { done("tap:$it") } } }
                        item { Line(t("Fazer o papel de outro botão"), t("Setas, OK, Voltar, volume, canal, menu e outros"), Ic.swap) { modals.pick<Int>(t("Fazer o papel de outro botão"), com.fglauncher.app.system.Keys.roles.map { it to com.fglauncher.app.system.Keys.nameOf(it) }, null, com.fglauncher.app.system.Keys.roles.filterNot(com.fglauncher.app.system.Keys::easy).associateWith { t("Precisa da conexão avançada") }) { done("key:$it") } } }
                        item { Line(t("Tecla do Android"), t("Número da tecla. Precisa da conexão avançada"), Ic.keyboard) { modals.type(t("Número da tecla"), kind = Typing.NUMBER) { v -> v.toIntOrNull()?.let { done("key:$it") } } } }
                        item { Line(t("Comando"), t("Para quem conhece. Precisa da conexão avançada"), Ic.terminal) { modals.type(t("Comando")) { if (it.isNotEmpty()) done("sh:$it") } } }
                    }
                }
            } }
        }
    }
}

// ---- Busca ----

private sealed class Hit { data class App(val pkg: String) : Hit(); data class Action(val a: ActionInfo) : Hit(); data class Setting(val section: String, val title: String) : Hit(); data class Out(val title: String, val go: () -> Unit) : Hit() }

/** Teclado próprio à esquerda, resultados à direita. Duas letras costumam bastar. */
@Composable
fun SearchScreen(hub: Hub, onOpen: (Place) -> Unit) {
    val modals = LocalModals.current
    var q by rememberSaveable { mutableStateOf("") }
    val apps by hub.apps.all.collectAsState()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(120); runCatching { first.requestFocus() } }
    LaunchedEffect(Unit) { hub.events.collect { if (it is com.fglauncher.app.UiEvent.Text) q = it.text } }
    val index = remember { settingsIndex() }
    fun fold(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
    val hits = remember(q, apps) {
        val f = fold(q.trim())
        if (f.isEmpty()) emptyList() else buildList {
            apps.filter { a -> fold(hub.apps.labelOf(a.pkg)).let { it.startsWith(f) || " $f" in it || (f.length > 2 && f in it) } }.sortedBy { !fold(hub.apps.labelOf(it.pkg)).startsWith(f) }.take(8).forEach { add(Hit.App(it.pkg)) }
            Actions.fixed.filter { f in fold(t(it.title)) && hub.device.offers(it.id) }.take(4).forEach { add(Hit.Action(it.copy(title = t(it.title)))) }
            index.filter { f in fold(t(it.second)) }.take(6).forEach { add(Hit.Setting(it.first, t(it.second))) }
            if (f.length > 1) {
                fun search(pkg: String) = Intent(Intent.ACTION_SEARCH).setPackage(pkg).putExtra("query", q)
                if (apps.any { it.pkg == "com.google.android.youtube.tv" }) add(Hit.Out(t("Procurar \"{0}\" no YouTube", q)) { hub.tv.open(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(q))).setPackage("com.google.android.youtube.tv")) })
                add(Hit.Out(t("Procurar \"{0}\" em todos os serviços", q)) { hub.tv.open(Intent("android.search.action.GLOBAL_SEARCH").putExtra("query", q)) || hub.tv.open(search("com.google.android.katniss")) })
                add(Hit.Out(t("Procurar \"{0}\" na Play Store", q)) { hub.tv.open(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(q)))) })
            }
        }
    }
    Row(Modifier.fillMaxSize().padding(horizontal = 52.dp, vertical = 34.dp), Arrangement.spacedBy(40.dp)) {
        Column(Modifier.width(316.dp), Arrangement.spacedBy(14.dp)) {
            Txt(q.ifEmpty { t("Buscar") }, Type.hero, if (q.isEmpty()) Fg.c.muted else Fg.c.text, lines = 1)
            LazyVerticalGrid(GridCells.Fixed(6), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(("abcdefghijklmnopqrstuvwxyz0123456789").toList()) { i, ch -> KeyCap("$ch", if (i == 0) first else null) { q += ch } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(t("Espaço"), Ic.space) { q += " " }
                Button(t("Apagar"), Ic.backspace, onLong = { q = "" }) { q = q.dropLast(1) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(t("Falar"), Ic.mic) { hub.tv.open(Intent(Intent.ACTION_ASSIST)) || hub.tv.open(Intent(Intent.ACTION_VOICE_COMMAND)) }
                Button(t("Celular"), Ic.phone) { onOpen(Place.PHONE) }
            }
        }
        if (hits.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Empty(Ic.search, if (q.isEmpty()) t("Aplicativos, ajustes e vídeos") else t("Nada encontrado"), if (q.isEmpty()) t("Digite as primeiras letras do que você quer. A busca olha também os ajustes do launcher.") else t("Tente outra palavra ou menos letras.")) }
        else LazyColumn(Modifier.fillMaxSize().keepFocus(), contentPadding = PaddingValues(bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            items(hits) { h ->
                when (h) {
                    is Hit.App -> Line(hub.apps.labelOf(h.pkg), t("Aplicativo"), Ic.apps, onLong = { modals.open { close -> AppMenu(hub, h.pkg, null, close, null) } }) { openApp(hub, modals, h.pkg) }
                    is Hit.Action -> Line(h.a.title, t("Ação"), h.a.glyph) { Actions.run(hub, h.a.id) }
                    is Hit.Setting -> Line(h.title, t("Ajuste"), Ic.gear) { com.fglauncher.app.ui.settings.openAt.value = h.section; onOpen(Place.SETTINGS) }
                    is Hit.Out -> Line(h.title, glyph = Ic.globe) { h.go() }
                }
            }
        }
    }
}

@Composable
private fun KeyCap(label: String, requester: FocusRequester?, onClick: () -> Unit) {
    val touch = com.fglauncher.app.ui.kit.rememberTouch()
    Box(Modifier.size(46.dp, 40.dp).body(touch, 12.dp, Fg.c.glassLow).tv(touch, 12.dp, fill = true, requester = requester, onClick = onClick), Alignment.Center) { Txt(label, Type.heading, heat = touch.heat, hot = Fg.c.onAccent) }
}

