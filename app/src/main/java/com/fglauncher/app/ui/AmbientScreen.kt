package com.fglauncher.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.fglauncher.app.Hub
import com.fglauncher.app.UiEvent
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Sky
import com.fglauncher.app.core.skyWall
import com.fglauncher.app.core.t
import com.fglauncher.app.data.AerialRepo
import com.fglauncher.app.data.Blank
import com.fglauncher.app.data.Community
import com.fglauncher.app.data.NoPictures
import com.fglauncher.app.data.Photo
import com.fglauncher.app.data.PhotoRepo
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Chip
import com.fglauncher.app.ui.kit.Empty
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Pivot
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.SliderLine
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.Typing
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.lane
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Papéis de parede: fotografias de acervos abertos, fundos do tema e os vídeos da proteção de tela. Escolher já aplica. */
@Composable
fun AmbientScreen(hub: Hub) {
    val conf = Fg.conf
    val tabs = listOf(AmbientKind.PHOTO, AmbientKind.LIVING, AmbientKind.AERIAL)
    var tab by remember { mutableStateOf(AmbientKind.PHOTO) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { repeat(20) { if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect; delay(40) } }
    Column(Modifier.fillMaxSize()) {
        ScreenTitle(t("Papel de parede"))
        Row(Modifier.padding(horizontal = 52.dp, vertical = 6.dp).lane(), Arrangement.spacedBy(9.dp)) {
            tabs.forEach { k -> Chip(t(k.label), tab == k, when (k) { AmbientKind.LIVING -> Ic.waves; AmbientKind.PHOTO -> Ic.image; else -> Ic.film }, if (k == tab) first else null, onFocus = { tab = k }) { tab = k } }
        }
        when (tab) { AmbientKind.LIVING -> LivingTab(hub); AmbientKind.PHOTO -> PhotoTab(hub); else -> AerialTab(hub) }
    }
}

@Composable
private fun LivingTab(hub: Hub) {
    val conf = Fg.conf
    val modals = LocalModals.current
    Column(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(16.dp)) {
        Pivot(0.10f) { Row(Modifier.fillMaxWidth().keepFocus().horizontalScroll(rememberScrollState()).padding(horizontal = 52.dp, vertical = 8.dp), Arrangement.spacedBy(18.dp)) {
            (listOf(skyLiving) + livings).forEach { l ->
                val touch = rememberTouch()
                val on = conf.ambient == AmbientKind.LIVING && conf.living == l.id
                Column(Modifier.width(196.dp), Arrangement.spacedBy(10.dp)) {
                    CardFrame(touch, Modifier.size(196.dp, 110.dp), conf.corner.dp, onClick = { hub.store.edit { it.copy(ambient = AmbientKind.LIVING, living = l.id) }; if (l === skyLiving && conf.lat == 0.0 && conf.lon == 0.0) com.fglauncher.app.ui.settings.askCity(hub, modals) }) {
                        val look = if (l === skyLiving) rememberSky(hub).let { s -> remember(s) { Look.of(s, Sky.Part.STILL, 0, false) } } else rememberLook(l.id)
                        val still by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, look) { value = ArtRoom.still(look, 588, 330)?.asImageBitmap() }
                        still?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        if (on) Icon(Ic.checkCircle, 22.dp, Fg.c.accent, true, Modifier.align(Alignment.TopEnd).padding(8.dp))
                    }
                    Txt(t(l.name), Type.label)
                    Txt(t(l.note), Type.small, Fg.c.muted)
                }
            }
        } }
        Column(Modifier.padding(horizontal = 52.dp).width(560.dp), Arrangement.spacedBy(2.dp)) {
            if (conf.skyWall) {
                Line(t("Sua cidade"), if (conf.city.isEmpty()) t("Sem uma cidade, o céu segue só a hora do dia") else t("Sol, nuvens, chuva, neve ou tempestade, do jeito que está lá agora. Sem internet, o céu segue só a hora do dia"), Ic.cloudSun, value = conf.city.ifEmpty { t("Escolher") }) { com.fglauncher.app.ui.settings.askCity(hub, modals) }
                Line(t("Céu em movimento"), t("Nuvens, chuva e raios se movem. Desligado, o céu fica parado e pesa menos na TV"), Ic.waves, on = conf.skyMoves && conf.motion != com.fglauncher.app.core.Motion.REDUCED) { hub.store.edit { it.copy(skyMoves = !it.skyMoves) } }
            } else Txt(t("As cores acompanham o tema escolhido."), Type.small, Fg.c.muted, Modifier.padding(start = 16.dp, bottom = 6.dp))
            Line(t("Usar uma cor lisa"), t("O mais leve para TVs antigas"), Ic.drop, on = conf.ambient == AmbientKind.PLAIN) { hub.store.edit { it.copy(ambient = if (it.ambient == AmbientKind.PLAIN) AmbientKind.LIVING else AmbientKind.PLAIN) } }
        }
    }
}

@Composable
private fun PhotoTab(hub: Hub) {
    val conf = Fg.conf
    val modals = LocalModals.current
    var source by remember { mutableStateOf(conf.photoSource.takeIf { id -> PhotoRepo.sources.any { it.id == id } } ?: "bing") }
    var topic by remember { mutableStateOf(conf.photoTopic) }
    val shelf = remember { Shelf(hub.photos::page) }
    val photos = shelf.photos
    val s = PhotoRepo.sources.first { it.id == source }
    var again by remember { mutableStateOf(0) }
    val detour by hub.photos.detour.collectAsState()
    val here = remember { FocusRequester() }
    LaunchedEffect(source, topic, again) { shelf.open(source, topic) { delay(250) } }
    // Se nenhuma das primeiras miniaturas carrega, o problema não é de uma imagem: é do acervo inteiro nesta rede.
    fun blind() { runCatching { here.requestFocus() }; if (source == "best" && detour == null) { hub.photos.leave(Blank()); again++ } else shelf.blank() }
    LaunchedEffect(shelf.blanks) { if (shelf.blanks >= 6) blind() }
    // E se elas nem falham nem chegam, a espera também acaba: quadros vazios para sempre são o mesmo que nada.
    LaunchedEffect(shelf.state, source, topic, again) { if (shelf.state == Shelf.State.READY && source !in setOf("mine", "liked")) { delay(if (source == "best" && detour == null) 7_000 else 14_000); if (shelf.stuck) blind() } }
    // A lista some enquanto busca de novo: o foco volta para o acervo escolhido, e não para o nada.
    fun retry() { runCatching { here.requestFocus() }; hub.photos.comeBack(); again++ }
    val grid = rememberLazyGridState()
    LaunchedEffect(source, topic, again) { grid.scrollToItem(0) }
    val nearEnd by remember { derivedStateOf { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) > photos.size - 9 && photos.isNotEmpty() } }
    LaunchedEffect(nearEnd, source, topic, again) { while (nearEnd && source !in setOf("mine", "liked")) { val n = photos.size; shelf.more(source, topic); if (photos.size == n) break; delay(300) } }

    LazyRow(Modifier.lane(), contentPadding = PaddingValues(horizontal = 52.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(PhotoRepo.sources, key = { it.id }) { x -> Chip(t(x.name), x.id == source, requester = if (x.id == source) here else null) { source = x.id; topic = if (x.id == "community") conf.photoTopic.takeIf { '@' in it } ?: (conf.communities + PhotoRepo.suggested).first() else "" } }
    }
    LazyRow(Modifier.lane(), contentPadding = PaddingValues(horizontal = 52.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (source == "community") {
            item { Chip(t("Procurar comunidade"), false, Ic.search) { modals.open { close -> FindCommunity(hub, close) { topic = it } } } }
            items((conf.communities + PhotoRepo.suggested).distinct(), key = { it }) { id -> Chip(PhotoRepo.label(id), id == topic, onLong = if (id in conf.communities) ({ hub.store.edit { it.copy(communities = it.communities - id) } }) else null) { topic = id } }
        }
        items(s.topics, key = { it.second }) { (label, word) -> Chip(t(label), word == topic) { topic = word } }
        if (s.topics.size > 1) item { Chip(t("Outro tema"), topic.isNotEmpty() && s.topics.none { it.second == topic }, Ic.search) { modals.type(t("Que imagens você quer?"), hint = t("Em inglês há mais resultados")) { topic = it } } }
        if (photos.isNotEmpty()) item { Chip(t("Surpresa"), false, Ic.magic) { hub.scope.launch { val p = photos.random(); hub.toast(t("Aplicando…")); if (hub.photos.file(p) != null) hub.photos.pin(p) else hub.toast(t("Esta imagem não pôde ser baixada")) } } }
        item { Chip(t("Trocar sozinho"), conf.photoEvery > 0 && conf.photoPinned.isEmpty() && conf.photoSource == source && conf.ambient == AmbientKind.PHOTO, Ic.shuffle) {
            // Quem liga agora começa em três minutos; quem já trocava vê o tempo que escolheu.
            val turning = conf.ambient == AmbientKind.PHOTO && conf.photoPinned.isEmpty()
            modals.pick(t("Trocar a cada"), listOf(30 to t("30 segundos"), 60 to t("1 minuto"), 180 to t("3 minutos"), 300 to t("5 minutos"), 900 to t("15 minutos"), 1_800 to t("30 minutos"), 3_600 to t("1 hora"), 10_800 to t("3 horas"), 86_400 to t("1 dia")), if (turning) conf.photoTurn else 180) { m -> hub.store.edit { it.turning(m).copy(photoSource = source, photoTopic = topic, photoPinned = "", ambient = AmbientKind.PHOTO) }; hub.toast(t("Pronto. As imagens deste acervo vão se revezar.")) }
        } }
    }
    // De onde vêm as fotos, sempre à vista: "Mais votados", sozinho, não diz por quem nem onde.
    if (!(source == "best" && shelf.state == Shelf.State.READY && detour != null)) Txt(if (source == "best" && topic.isNotEmpty()) t("Os papéis de parede deste tema com mais favoritos no Wallhaven, um site aberto onde as pessoas publicam e votam.") else t(s.note), Type.label, Fg.c.muted, Modifier.padding(start = 60.dp, end = 52.dp, top = 6.dp, bottom = 2.dp), lines = 1)
    // O autor e a licença da que está no fundo: as fotos livres pedem o crédito.
    val showing by hub.photos.now.collectAsState()
    if (conf.ambient == AmbientKind.PHOTO) showing?.takeIf { it.author.isNotBlank() }?.let { p -> Txt(t("Na tela agora: {0}", listOf(p.title, p.author, p.license).filter { it.isNotBlank() }.joinToString(", ")), Type.small, Fg.c.muted, Modifier.padding(start = 60.dp, end = 52.dp, bottom = 3.dp), lines = 1) }
    if (source == "best" && shelf.state == Shelf.State.READY) detour?.let { e ->
        Row(Modifier.padding(horizontal = 52.dp, vertical = 5.dp).lane(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Txt((if (topic.isEmpty()) t("Estas são as finalistas da Foto do Ano da Wikipédia, escolhidas por voto.") else t("Estas são as fotos em destaque da Wikipédia, escolhidas por voto.")) + " " + PhotoRepo.why(e, s.who), Type.label, Fg.c.muted, Modifier.weight(1f, false), lines = 2)
            Chip(t("Tentar de novo"), false, Ic.refresh) { retry() }
        }
    }
    when (shelf.state) {
        Shelf.State.LOADING -> Box(Modifier.fillMaxSize(), Alignment.Center) { Busy() }
        Shelf.State.FAILED -> Box(Modifier.fillMaxSize(), Alignment.Center) { when {
            source == "mine" -> Empty(Ic.phone, t("Nenhuma foto ainda"), t("Abra \"Usar o celular\", leia o código e envie quantas fotos quiser."), t("Usar o celular")) { hub.events.tryEmit(UiEvent.Open(com.fglauncher.app.Place.PHONE)) }
            source == "liked" -> Empty(Ic.image, t("Nada por aqui"), t("Segure OK sobre uma imagem para marcá-la como favorita."))
            hub.net.now.value.link == com.fglauncher.app.system.Link.NONE -> Empty(Ic.wifiOff, t("Sem internet"), t("Confira a internet da TV ou escolha outro acervo."), t("Tentar de novo")) { retry() }
            else -> Empty(Ic.wifiOff, t("As imagens não vieram"), PhotoRepo.why(shelf.why, s.who) + " " + (if (shelf.why is NoPictures) t("Tente outro tema.") else t("Confira a internet da TV ou escolha outro acervo.")), t("Tentar de novo")) { retry() }
        } }
        else -> Pivot(0.25f) {
            LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize().keepFocus(), grid, PaddingValues(start = 52.dp, end = 52.dp, top = 14.dp, bottom = 60.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(photos, key = { it.id }) { p ->
                    val touch = rememberTouch()
                    if (touch.rested) SideEffect { shelf.held = p.id }
                    CardFrame(touch, Modifier.fillMaxWidth().aspectRatio(16f / 9), conf.corner.dp, onLong = { modals.open { close -> PhotoMenu(hub, p, close) } }, onClick = { hub.scope.launch { hub.toast(t("Aplicando…")); if (hub.photos.file(p) != null) hub.photos.pin(p) else hub.toast(t("Esta imagem não pôde ser baixada")) } }) {
                        var lost by remember(p.thumb) { mutableStateOf(false) }
                        AsyncImage(p.thumb, p.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onSuccess = { lost = false; shelf.loaded() }, onError = { lost = true; shelf.failed(p.id) })
                        if (lost) Icon(Ic.image, 34.dp, Fg.c.muted, modifier = Modifier.align(Alignment.Center))
                        if (touch.rested && (p.author.isNotBlank() || p.title.isNotBlank())) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)))).padding(9.dp)) { Txt(listOf(p.title, p.author).filter { it.isNotBlank() }.joinToString(". "), Type.small, Color.White, lines = 1) }
                        if (conf.photoPinned.startsWith(p.id + "\u001f")) Icon(Ic.checkCircle, 20.dp, Fg.c.accent, true, Modifier.align(Alignment.TopEnd).padding(7.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoMenu(hub: Hub, p: Photo, close: () -> Unit) = Sheet(p.title.ifBlank { t("Imagem") }, listOf(p.author, p.license).filter { it.isNotBlank() }.joinToString(", ")) {
    val liked = Fg.conf.photoFavorites.any { it.startsWith(p.id + "\u001f") }
    Line(t("Usar como papel de parede"), glyph = Ic.check) { hub.photos.pin(p); close() }
    Line(if (liked) t("Tirar das favoritas") else t("Guardar nas favoritas"), glyph = Ic.heart) { hub.photos.like(p); close() }
    if (p.full.startsWith("/")) Line(t("Apagar da TV"), glyph = Ic.trash) { java.io.File(p.full).delete(); hub.store.edit { if (it.photoPinned.startsWith(p.id)) it.copy(photoPinned = "") else it }; close() }
}

/** A busca de comunidades: digita-se um assunto, ou o nome que a pessoa já conhece do Reddit. */
@Composable
private fun FindCommunity(hub: Hub, close: () -> Unit, onPick: (String) -> Unit) {
    val modals = LocalModals.current
    var word by remember { mutableStateOf("") }
    var list by remember { mutableStateOf<List<Community>?>(emptyList()) }
    var failed by remember { mutableStateOf(false) }
    fun ask() = modals.type(t("Que assunto você procura?"), word, t("Exemplo: wildlife, wallpapers, astronomy. Em inglês há mais resultados.")) { word = it }
    LaunchedEffect(Unit) { ask() }
    LaunchedEffect(word) { if (word.isNotBlank()) { list = null; failed = false; list = try { hub.photos.communities(word) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { failed = true; emptyList() } } }
    com.fglauncher.app.ui.settings.Tall(t("Procurar comunidade"), when {
        failed -> t("A busca não respondeu. Tente de novo.")
        word.isBlank() -> t("O Reddit fechou o acesso às imagens dele neste ano. Estas comunidades são do Lemmy, uma rede aberta com muitas das mesmas.")
        list?.isEmpty() == true -> t("Nenhuma comunidade com esse nome.")
        else -> t("Resultados para \"{0}\"", word)
    }, foot = { Button(t("Outro assunto"), Ic.search, primary = list.isNullOrEmpty()) { ask() }; Button(t("Fechar")) { close() } }) {
        if (list == null) item { Box(Modifier.fillMaxWidth().padding(50.dp), Alignment.Center) { Busy() } }
        items(list.orEmpty(), key = { it.id }) { c -> Line(c.title.ifBlank { c.id }, t("{0} pessoas", "%,d".format(com.fglauncher.app.core.I18n.locale, c.people)) + ", " + c.id, Ic.image, on = c.id in Fg.conf.communities) { hub.store.edit { it.copy(communities = listOf(c.id) + (it.communities - c.id)) }; close(); onPick(c.id) } }
    }
}

/** Os vídeos aéreos passam na proteção de tela. Cada coleção é um bloco: OK liga ou desliga. */
@Composable
private fun AerialTab(hub: Hub) {
    val conf = Fg.conf
    val halted by hub.aerial.guard.halted.collectAsState()
    val modals = LocalModals.current
    LazyColumn(Modifier.padding(horizontal = 52.dp).width(700.dp).keepFocus(), contentPadding = PaddingValues(top = 14.dp, bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        item {
            Row(Modifier.padding(bottom = 10.dp).lane(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Button(t("Ver agora"), Ic.play, primary = true) { hub.aerial.guard.retry(); hub.store.edit { it.copy(calmStyle = AmbientKind.AERIAL) }; hub.events.tryEmit(UiEvent.Calm) }
                Txt(if (conf.calmStyle != AmbientKind.AERIAL) t("A proteção de tela está mostrando outra coisa.") else (if (conf.calmAfter == 0) t("Passam quando você escolher \"Ver agora\".") else t("Passam sozinhos depois de {0} min sem uso.", conf.calmAfter)) + " " + t("Enquanto passam, as setas para os lados trocam de vídeo."), Type.small, Fg.c.muted)
            }
        }
        if (halted) item { Txt(t("Da última vez, a TV parou enquanto um vídeo abria. Os vídeos ficam desligados até você escolher \"Ver agora\", que tenta de novo com um arquivo mais leve."), Type.label, Fg.c.muted, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), lines = 4) }
        items(AerialRepo.sources, key = { it.id }) { s ->
            val on = s.id in conf.aerialSources
            Line(t(s.name), t(s.note), Ic.film, on = on) { hub.store.edit { it.copy(aerialSources = if (on) it.aerialSources - s.id else it.aerialSources + s.id, calmStyle = if (on) it.calmStyle else AmbientKind.AERIAL) } }
        }
        if ("apple" in conf.aerialSources) item { Txt(t("Os vídeos da Apple são dela e tocam direto do servidor dela. O FG Launcher não tem ligação com a Apple, e ela pode tirá-los do ar."), Type.small, Fg.c.muted, Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
        item { Line(t("Somar outra coleção"), conf.aerialCustom.ifBlank { t("Link de um vídeo, de uma lista ou de uma fonte no formato do Aerial") }, Ic.link) { modals.type(t("Link da coleção"), conf.aerialCustom.ifBlank { "https://" }, kind = Typing.URL) { v -> hub.store.edit { it.copy(aerialCustom = if (v == "https://") "" else v) } } } }
        item { Line(t("Qualidade"), t("Se o vídeo engasgar, use 1080p"), Ic.monitorPlay, if (conf.aerialQuality == "auto") t("Automática") else conf.aerialQuality) { hub.aerial.guard.trust(); hub.store.edit { it.copy(aerialQuality = when (it.aerialQuality) { "auto" -> "4K"; "4K" -> "1080p"; else -> "auto" }) } } }
        item { Line(t("Mostrar a hora"), glyph = Ic.clock, on = conf.aerialClock) { hub.store.edit { it.copy(aerialClock = !it.aerialClock) } } }
        item { Line(t("Mostrar o lugar e o autor"), glyph = Ic.info, on = conf.aerialPlace) { hub.store.edit { it.copy(aerialPlace = !it.aerialPlace) } } }
    }
}
