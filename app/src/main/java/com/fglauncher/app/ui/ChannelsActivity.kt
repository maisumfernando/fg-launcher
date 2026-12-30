package com.fglauncher.app.ui

import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.AndroidExternalSurface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import coil3.compose.AsyncImage
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.Playlist
import com.fglauncher.app.core.t
import com.fglauncher.app.files.FilesRepo
import com.fglauncher.app.iptv.Channel
import com.fglauncher.app.iptv.ChannelKind
import com.fglauncher.app.iptv.M3u
import com.fglauncher.app.iptv.Show
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Bud
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Chip
import com.fglauncher.app.ui.kit.Empty
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Meter
import com.fglauncher.app.ui.kit.OnBack
import com.fglauncher.app.ui.kit.Pivot
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.confirm
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.lane
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.kit.pin
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import com.fglauncher.app.ui.kit.type
import com.fglauncher.app.ui.settings.Tall
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** Canais: grupos à esquerda, canais no meio, o que passa agora à direita. O launcher não traz nem indica listas. */
class ChannelsActivity : ScreenActivity() {
    override val keepOn = true

    /** O canal que o celular pediu: a tela abre já nele, e troca se ela já estava aberta. */
    private var asked by mutableStateOf<String?>(null)
    override fun onCreate(state: android.os.Bundle?) { asked = intent.getStringExtra("channel"); super.onCreate(state) }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); intent.getStringExtra("channel")?.let { asked = it } }

    @Composable
    override fun Content() {
        val conf = Fg.conf
        val modals = LocalModals.current
        modalsRef = modals
        val all by hub.iptv.channels.collectAsState()
        val guide by hub.iptv.guide.collectAsState()
        var kind by remember { mutableStateOf(ChannelKind.LIVE) }
        var group by remember { mutableStateOf("*") }
        var query by remember { mutableStateOf("") }
        var focused by remember { mutableStateOf<Channel?>(null) }
        var watching by remember { mutableStateOf<Pair<Channel, List<Channel>>?>(null) }
        LaunchedEffect(Unit) { hub.iptv.load() }

        if (conf.playlists.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { Empty(Ic.tv, t("Seus canais num lugar só"), t("Cole o link M3U da lista que você assina ou usa. O launcher organiza, mas não fornece listas nem canais."), t("Adicionar lista")) { addList() } }
            return
        }
        val channels = remember(all, conf.playlists, conf.hiddenChannels, conf.adultLocked) {
            hub.iptv.shown(conf, all)
        }
        var turn by remember { mutableIntStateOf(0) }
        LaunchedEffect(asked, channels) { val c = asked?.let { id -> channels.firstOrNull { it.id == id } } ?: return@LaunchedEffect; asked = null; turn++; watching = c to channels.filter { it.kind == c.kind } }
        val ofKind = remember(channels, kind) { channels.filter { it.kind == kind } }
        val groups = remember(ofKind, conf.playlists) {
            val order = conf.playlists.flatMap { it.groupOrder }
            ofKind.groupBy { it.group }.map { it.key to it.value.size }.sortedWith(compareBy({ g -> order.indexOf(g.first).let { if (it < 0) 9_999 else it } }, { M3u.themeOf(it.first).ordinal }, { it.first.lowercase() }))
        }
        val shown = remember(ofKind, group, query, conf.channelFavorites, conf.channelRecents) {
            when {
                query.isNotBlank() -> channels.filter { it.name.contains(query, true) }
                group == "*" -> if (conf.channelFavorites.any { f -> ofKind.any { it.id == f } }) conf.channelFavorites.mapNotNull { f -> ofKind.firstOrNull { it.id == f } } else ofKind
                group == "?" -> conf.channelRecents.mapNotNull { r -> channels.firstOrNull { it.id == r } }
                group == "" -> ofKind
                else -> ofKind.filter { it.group == group }
            }
        }
        val first = remember { FocusRequester() }
        LaunchedEffect(all.isNotEmpty(), watching == null) { if (watching == null) repeat(20) { delay(60); if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect } }

        Row(Modifier.fillMaxSize().padding(start = 30.dp)) {
            Column(Modifier.width(250.dp).fillMaxHeight()) {
                Txt(t("Canais"), Type.hero, modifier = Modifier.padding(start = 16.dp, top = 28.dp, bottom = 8.dp))
                Row(Modifier.padding(start = 10.dp, bottom = 8.dp).lane(), Arrangement.spacedBy(6.dp)) { ChannelKind.entries.filter { k -> k == ChannelKind.LIVE || channels.any { it.kind == k } }.forEach { k -> Chip(t(k.label), kind == k) { kind = k; group = if (k == ChannelKind.LIVE) "*" else "" } } }
                Pivot(0.4f) {
                    LazyColumn(Modifier.fillMaxSize().keepFocus(), contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        item { Line(t("Buscar"), query.ifBlank { null }, Ic.search) { modals.type(t("Nome do canal"), query) { query = it } } }
                        item { Line(t("Favoritos"), glyph = Ic.star, onFocus = { group = "*"; query = "" }) { group = "*" } }
                        item { Line(t("Vistos há pouco"), glyph = Ic.clock, onFocus = { group = "?"; query = "" }) { group = "?" } }
                        item { Line(t("Todos"), glyph = Ic.grid, value = "${ofKind.size}", onFocus = { group = ""; query = "" }) { group = "" } }
                        items(groups, key = { it.first }) { (g, n) -> Line(nameOf(g).ifBlank { t("Sem categoria") }, glyph = glyphOf(g), value = "$n", onFocus = { group = g; query = "" }, onLong = { groupMenu(g) }) { group = g } }
                        item { Line(t("Listas"), t("Adicionar, atualizar e organizar"), Ic.playlist) { modals.open { close -> Lists(close) } } }
                    }
                }
            }
            if (all.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Busy() }
            else if (shown.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Empty(Ic.star, t("Nada aqui"), if (group == "*") t("Segure OK sobre um canal para guardá-lo nos favoritos.") else t("Nenhum canal com esse nome.")) }
            else Pivot(0.36f) {
                key(group, query) { LazyColumn(Modifier.weight(1f).fillMaxHeight().keepFocus(), contentPadding = PaddingValues(start = 18.dp, end = 12.dp, top = 30.dp, bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    itemsIndexed(shown, key = { i, c -> c.id + i }) { i, c ->
                        val now = guide[c.guideId.lowercase()]?.firstOrNull { System.currentTimeMillis() in it.start..it.end }
                        Line(c.name, now?.title ?: if (group == "" || query.isNotBlank()) nameOf(c.group) else null, requester = if (i == 0) first else null, onFocus = { focused = c }, onLong = { modals.open { close -> ChannelMenu(c, close) } }, end = { heat -> if (c.id in conf.channelFavorites) Icon(Ic.star, 15.dp, Fg.c.accent, true, heat = heat, hot = Fg.c.onAccent); if (c.kind == ChannelKind.LIVE) Txt("${c.number}", Type.small, Fg.c.muted, heat = heat, hot = Fg.c.onAccent) }) { watching = c to shown }
                    }
                } }
            }
            Column(Modifier.width(290.dp).fillMaxHeight().padding(start = 10.dp, end = 40.dp, top = 40.dp), Arrangement.spacedBy(10.dp)) {
                focused?.let { c ->
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9).clip(RoundedCornerShape(18.dp)).background(Fg.c.surface), Alignment.Center) { if (c.logo.isNotBlank()) AsyncImage(c.logo, null, Modifier.fillMaxSize().padding(22.dp), contentScale = ContentScale.Fit) else Icon(Ic.tv, 40.dp, Fg.c.muted) }
                    Txt(c.name, Type.title, lines = 2)
                    guide[c.guideId.lowercase()]?.filter { it.end > System.currentTimeMillis() }?.take(5)?.forEachIndexed { i, s -> ShowLine(s, i == 0) }
                }
            }
        }
        watching?.let { (c, l) -> key(turn) { Watch(c, l, guide) { watching = null } } }
    }

    private fun nameOf(g: String): String = hub.store.now.playlists.firstNotNullOfOrNull { it.groupNames[g] } ?: g
    private fun glyphOf(g: String): Glyph = when (M3u.themeOf(g)) { M3u.Theme.NEWS -> Ic.newspaper; M3u.Theme.SPORT -> Ic.game; M3u.Theme.MOVIES -> Ic.film; M3u.Theme.SERIES -> Ic.playlist; M3u.Theme.KIDS -> Ic.baby; M3u.Theme.MUSIC -> Ic.music; M3u.Theme.DOCS -> Ic.planet; M3u.Theme.OPEN -> Ic.broadcast; else -> Ic.tv }

    @Composable
    private fun ShowLine(s: Show, now: Boolean) = Column(Modifier.padding(top = 2.dp), Arrangement.spacedBy(3.dp)) {
        val f = DateFormat.getTimeInstance(DateFormat.SHORT, I18n.locale)
        Txt("${f.format(Date(s.start))}  ${s.title}", if (now) Type.label else Type.small, if (now) Fg.c.text else Fg.c.muted, lines = 2)
        if (now) { Meter((System.currentTimeMillis() - s.start).toFloat() / (s.end - s.start).coerceAtLeast(1), Modifier.fillMaxWidth()); if (s.text.isNotBlank()) Txt(s.text, Type.small, Fg.c.muted, lines = 4) }
    }

    private var modalsRef: com.fglauncher.app.ui.kit.Modals? = null

    private fun groupMenu(g: String) {
        val m = modalsRef ?: return
        m.pick<String>(nameOf(g), listOf("up" to t("Subir na lista"), "top" to t("Pôr em primeiro"), "name" to t("Mudar o nome"), "hide" to t("Esconder esta categoria")), null) { v ->
            val order = hub.store.now.playlists.flatMap { p -> p.groupOrder.ifEmpty { hub.iptv.channels.value[p.id].orEmpty().map { it.group }.distinct().sortedWith(compareBy({ M3u.themeOf(it).ordinal }, { it.lowercase() })) } }.distinct().toMutableList()
            fun each(f: (Playlist) -> Playlist) = hub.store.edit { c -> c.copy(playlists = c.playlists.map(f)) }
            when (v) {
                "up" -> { val i = order.indexOf(g); if (i > 0) { order.removeAt(i); order.add(i - 1, g) }; each { it.copy(groupOrder = order) } }
                "top" -> { order.remove(g); order.add(0, g); each { it.copy(groupOrder = order) } }
                "name" -> m.type(t("Mudar o nome"), nameOf(g)) { n -> each { it.copy(groupNames = if (n.isBlank()) it.groupNames - g else it.groupNames + (g to n)) } }
                "hide" -> { each { it.copy(hiddenGroups = it.hiddenGroups + g) }; hub.toast(t("Escondida. Para trazer de volta, abra Listas.")) }
            }
        }
    }

    private fun addList() {
        val m = modalsRef ?: return
        m.open { close ->
            Sheet(t("Adicionar lista"), t("O link M3U costuma ser comprido. É bem mais fácil colar pelo celular."), width = 520.dp, glyph = Ic.playlist) {
                Line(t("Colar pelo celular"), t("Lê um código e abre a página certa"), Ic.phone) { close(); m.open { c2 -> PhoneSheet(hub, c2, "#mais") } }
                Line(t("Digitar aqui"), glyph = Ic.keyboard) { close(); m.type(t("Link da lista"), "https://") { url -> m.type(t("Nome da lista")) { name -> hub.toast(t("Baixando a lista…")); hub.scope.launch { hub.toast(hub.iptv.add(name, url)?.let { t(it) } ?: t("Lista adicionada")) } } } }
                Line(t("Abrir um arquivo do pendrive"), t("Procure o .m3u em Arquivos e aperte OK"), Ic.usb) { close(); FilesActivity.open(this@ChannelsActivity) }
                Button(t("Cancelar")) { close() }
            }
        }
    }

    @Composable
    private fun Lists(close: () -> Unit) {
        val conf = Fg.conf
        val modals = LocalModals.current
        val all by hub.iptv.channels.collectAsState()
        Tall(t("Listas"), foot = { Button(t("Adicionar lista"), Ic.plus, primary = true) { addList() }; Button(t("Fechar")) { close() } }) {
            items(conf.playlists, key = { it.id }) { p ->
                Line(p.name, t("{0} itens. Atualizada em {1}", all[p.id]?.size ?: 0, DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, I18n.locale).format(Date(p.updated))), Ic.playlist) {
                    modals.pick<String>(p.name, buildList { add("ref" to t("Atualizar agora")); add("epg" to t("Guia de programação (XMLTV)")); add("name" to t("Mudar o nome")); if (p.hiddenGroups.isNotEmpty()) add("show" to t("Mostrar as {0} categorias escondidas", p.hiddenGroups.size)); add("del" to t("Remover a lista")) }, null) { v ->
                        fun save(n: Playlist) = hub.store.edit { c -> c.copy(playlists = c.playlists.map { if (it.id == p.id) n else it }) }
                        when (v) {
                            "ref" -> { hub.toast(t("Atualizando…")); hub.scope.launch { hub.toast(if (hub.iptv.refresh(p)) t("Lista atualizada") else t("Não consegui baixar a lista. Confira o endereço e a internet.")) } }
                            "epg" -> modals.type(t("Endereço do guia"), p.guide.ifBlank { "https://" }, t("Muitas listas já trazem o guia sozinhas")) { u -> save(p.copy(guide = if (u == "https://") "" else u)); hub.scope.launch { hub.iptv.load() } }
                            "name" -> modals.type(t("Mudar o nome"), p.name) { n -> if (n.isNotBlank()) save(p.copy(name = n)) }
                            "show" -> save(p.copy(hiddenGroups = emptySet()))
                            else -> modals.confirm(t("Remover {0}?", p.name), t("Os favoritos desta lista também saem."), t("Remover"), danger = true) { hub.iptv.remove(p) }
                        }
                    }
                }
            }
            item { Line(t("Esconder conteúdo adulto"), t("Categorias com nome adulto não aparecem"), Ic.lock, on = conf.adultLocked) { if (conf.adultLocked && conf.pinHash.isNotEmpty()) modals.pin(t("Digite o código"), conf.pinHash) { hub.store.edit { it.copy(adultLocked = false) } } else hub.store.edit { it.copy(adultLocked = !it.adultLocked) } } }
            if (conf.hiddenChannels.isNotEmpty()) item { Line(t("Mostrar os {0} canais escondidos", conf.hiddenChannels.size), glyph = Ic.eye) { hub.store.edit { it.copy(hiddenChannels = emptySet()) } } }
        }
    }

    @Composable
    private fun ChannelMenu(c: Channel, close: () -> Unit) = Sheet(c.name, nameOf(c.group)) {
        val fav = c.id in Fg.conf.channelFavorites
        Line(if (fav) t("Tirar dos favoritos") else t("Pôr nos favoritos"), glyph = Ic.star) { hub.iptv.toggleFavorite(c.id); close() }
        if (fav) Line(t("Subir nos favoritos"), glyph = Ic.up) { hub.store.edit { s -> s.copy(channelFavorites = s.channelFavorites.toMutableList().apply { val i = indexOf(c.id); if (i > 0) { removeAt(i); add(i - 1, c.id) } }) } }
        Line(t("Esconder este canal"), glyph = Ic.eyeOff) { hub.store.edit { it.copy(hiddenChannels = it.hiddenChannels + c.id) }; close() }
    }

    /** Assistindo: cima e baixo trocam, esquerda abre a lista, OK mostra o que passa, números vão direto, segurar OK volta ao anterior. */
    @OptIn(UnstableApi::class)
    @Composable
    private fun Watch(start: Channel, list: List<Channel>, guide: Map<String, List<Show>>, onClose: () -> Unit) {
        val context = LocalContext.current
        val modals = LocalModals.current
        var now by remember { mutableStateOf(start) }
        var before by remember { mutableStateOf<Channel?>(null) }
        var info by remember { mutableIntStateOf(1) }
        var showInfo by remember { mutableStateOf(true) }
        var side by remember { mutableStateOf(false) }
        var digits by remember { mutableStateOf("") }
        var ratio by remember { mutableFloatStateOf(16f / 9) }
        var fill by remember { mutableStateOf(false) }
        var state by remember { mutableStateOf("load") }
        var position by remember { mutableStateOf(0L) }
        val focus = remember { FocusRequester() }
        val touch = rememberTouch()
        val vod = now.kind != ChannelKind.LIVE
        val player = remember { ExoPlayer.Builder(context).build().apply { playWhenReady = true } }
        fun go(c: Channel) { if (c.id == now.id) return; before = now; now = c; side = false; info++ }
        fun step(by: Int) { val i = list.indexOfFirst { it.id == now.id }; if (list.isNotEmpty()) go(list[(i + by + list.size) % list.size]) }
        DisposableEffect(player) {
            val l = object : Player.Listener {
                override fun onVideoSizeChanged(s: VideoSize) { if (s.height > 0) ratio = s.width * s.pixelWidthHeightRatio / s.height }
                override fun onPlaybackStateChanged(s: Int) { state = when (s) { Player.STATE_READY -> "ok"; Player.STATE_ENDED -> "end"; else -> "load" } }
                override fun onPlayerError(e: PlaybackException) { state = "error" }
            }
            player.addListener(l)
            onDispose { player.release() }
        }
        // Fora da tela, devolve o decodificador: muitas TVs só têm um de 4K. Na volta, o canal ao vivo segue de agora, e o filme de onde estava.
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause(); player.stop() }
        LifecycleEventEffect(Lifecycle.Event.ON_START) { if (player.mediaItemCount > 0 && player.playbackState == Player.STATE_IDLE && player.playerError == null) { if (!vod) player.seekToDefaultPosition(); player.prepare() }; player.play() }
        LaunchedEffect(now.id) {
            state = "load"
            hub.iptv.noteWatched(now.id)
            val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true).setUserAgent(now.agent.ifBlank { "VLC/3.0.20 LibVLC/3.0.20" }).setConnectTimeoutMs(12_000).setReadTimeoutMs(15_000).apply { if (now.referer.isNotBlank()) setDefaultRequestProperties(mapOf("Referer" to now.referer)) }
            val f = DefaultMediaSourceFactory(http)
            player.setMediaSource(f.createMediaSource(MediaItem.fromUri(now.url)))
            player.prepare()
        }
        // Lista sem extensão no endereço costuma ser HLS disfarçado: na primeira falha, tenta assim.
        LaunchedEffect(state) {
            if (state == "error") {
                if (player.currentMediaItem?.localConfiguration?.mimeType == null && ".m3u8" !in now.url) { player.setMediaItem(MediaItem.Builder().setUri(now.url).setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8).build()); player.prepare() }
                else if (!vod) { delay(4_000); player.prepare() }
            }
        }
        LaunchedEffect(info) { showInfo = true; delay(5_000); showInfo = false }
        LaunchedEffect(vod) { while (vod) { position = player.currentPosition; delay(500) } }
        LaunchedEffect(digits) { if (digits.isNotEmpty()) { delay(1_600); list.firstOrNull { "${it.number}" == digits }?.let(::go) ?: hub.toast(t("Não há canal {0}", digits)); digits = "" } }
        LaunchedEffect(side) { if (!side) repeat(12) { delay(40); if (runCatching { focus.requestFocus() }.isSuccess) return@LaunchedEffect } }
        OnBack { if (side) side = false else onClose() }

        Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { e ->
            val k = e.nativeKeyEvent
            if (side || k.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
            when (k.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> { step(1); true }
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> { step(-1); true }
                KeyEvent.KEYCODE_DPAD_LEFT -> { if (vod) { player.seekBack(); info++ } else side = true; true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { if (vod) { player.seekForward(); info++ } else modals.open { close -> WatchMenu(player, now, fill, { fill = it }, close) }; true }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { player.playWhenReady = !player.playWhenReady; info++; true }
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> { digits = (digits + (k.keyCode - KeyEvent.KEYCODE_0)).take(5); true }
                else -> false
            }
        }, Alignment.Center) {
            Box(Modifier.fillMaxSize().tv(touch, 0.dp, gap = 300.dp, requester = focus, onLong = { if (vod) modals.open { close -> WatchMenu(player, now, fill, { fill = it }, close) } else before?.let(::go) }) { if (vod) player.playWhenReady = !player.playWhenReady; info++ })
            AndroidExternalSurface(if (fill) Modifier.fillMaxSize() else Modifier.aspectRatio(ratio.coerceIn(0.5f, 3f), matchHeightConstraintsFirst = ratio < 16f / 9)) { onSurface { s, _, _ -> player.setVideoSurface(s); s.onDestroyed { player.setVideoSurface(null) } } }
            if (state == "load") Busy(44.dp)
            if (state == "error") Txt(t("Este canal não respondeu. Tentando de novo…"), Type.heading, Color.White)
            if (digits.isNotEmpty()) Txt(digits, Type.clock.copy(fontSize = Type.clock.fontSize * 0.6f), Color.White, Modifier.align(Alignment.TopEnd).padding(48.dp))
            AnimatedVisibility(showInfo && !side, Modifier.align(Alignment.BottomCenter), fadeIn() + slideInVertically { it / 2 }, fadeOut() + slideOutVertically { it / 2 }) {
                Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f)))).padding(horizontal = 52.dp, vertical = 34.dp), Arrangement.spacedBy(22.dp), Alignment.Bottom) {
                    if (now.logo.isNotBlank()) AsyncImage(now.logo, null, Modifier.size(82.dp), contentScale = ContentScale.Fit)
                    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                        Txt(if (vod) now.name else "${now.number}  ${now.name}", Type.title, Color.White, lines = 1)
                        val shows = guide[now.guideId.lowercase()]?.filter { it.end > System.currentTimeMillis() }?.take(2).orEmpty()
                        shows.firstOrNull()?.let { Txt(it.title, Type.heading, Fg.c.accent, lines = 1); Meter((System.currentTimeMillis() - it.start).toFloat() / (it.end - it.start).coerceAtLeast(1), Modifier.width(360.dp)) }
                        shows.getOrNull(1)?.let { Txt(t("A seguir: {0}", it.title), Type.small, Color.White.copy(alpha = 0.75f), lines = 1) }
                        if (vod && player.duration > 0) { Meter(position.toFloat() / player.duration, Modifier.fillMaxWidth()); Txt("${FilesRepo.clock(position)} / ${FilesRepo.clock(player.duration)}", Type.small, Color.White.copy(alpha = 0.8f)) }
                    }
                    Txt(if (vod) t("OK pausa. Segure OK para legendas e áudio.") else t("Esquerda: lista. Direita: opções. Segure OK: canal anterior."), Type.small, Color.White.copy(alpha = 0.7f), Modifier.width(210.dp), align = TextAlign.End)
                }
            }
            AnimatedVisibility(side, Modifier.align(Alignment.CenterStart), fadeIn() + slideInHorizontally { -it }, fadeOut() + slideOutHorizontally { -it }) {
                val at = list.indexOfFirst { it.id == now.id }.coerceAtLeast(0)
                val here = remember { FocusRequester() }
                LaunchedEffect(Unit) { delay(90); runCatching { here.requestFocus() } }
                androidx.compose.runtime.CompositionLocalProvider(com.fglauncher.app.ui.kit.LocalSolid provides true) { Glass(Modifier.padding(22.dp).width(360.dp).fillMaxHeight()) {
                    Pivot(0.4f) { LazyColumn(Modifier.fillMaxSize().padding(10.dp), rememberLazyListState((at - 4).coerceAtLeast(0))) { itemsIndexed(list, key = { i, c -> c.id + i }) { i, c -> Line(c.name, guide[c.guideId.lowercase()]?.firstOrNull { System.currentTimeMillis() in it.start..it.end }?.title, requester = if (i == at) here else null, value = null, end = { heat -> Txt("${c.number}", Type.small, Fg.c.muted, heat = heat, hot = Fg.c.onAccent) }) { go(c) } } } }
                } }
            }
        }
    }

    @OptIn(UnstableApi::class)
    @Composable
    private fun WatchMenu(player: ExoPlayer, c: Channel, fill: Boolean, onFill: (Boolean) -> Unit, close: () -> Unit) = Sheet(c.name) {
        val fav = c.id in Fg.conf.channelFavorites
        Line(if (fav) t("Tirar dos favoritos") else t("Pôr nos favoritos"), glyph = Ic.star) { hub.iptv.toggleFavorite(c.id); close() }
        Line(t("Preencher a tela"), t("Tira as barras pretas esticando a imagem"), Ic.frame, on = fill) { onFill(!fill) }
        TrackLines(player, close)
    }

    companion object { fun open(context: Context, channel: String? = null) = context.startActivity(Intent(context, ChannelsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply { if (channel != null) putExtra("channel", channel) }) }
}

/** Áudio e legendas do vídeo, quando há mais de uma opção. */
@OptIn(UnstableApi::class)
@Composable
fun TrackLines(player: Player, close: () -> Unit) {
    val modals = LocalModals.current
    fun choices(type: Int) = player.currentTracks.groups.filter { it.type == type }.flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { i -> Triple(g, i, g.getTrackFormat(i).let { f -> f.label ?: f.language?.let { java.util.Locale.forLanguageTag(it).getDisplayLanguage(I18n.locale) } ?: t("Opção {0}", i + 1) }) } }
    fun pick(title: String, type: Int, off: Boolean) {
        val list = choices(type)
        val names = (if (off) listOf(-1 to t("Desligadas")) else emptyList()) + list.mapIndexed { i, c -> i to c.third }
        modals.pick(title, names, list.indexOfFirst { it.first.isTrackSelected(it.second) }) { i ->
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(type, i < 0).clearOverridesOfType(type).apply { if (i >= 0) setOverrideForType(TrackSelectionOverride(list[i].first.mediaTrackGroup, list[i].second)) }.build()
        }
    }
    if (choices(C.TRACK_TYPE_AUDIO).size > 1) Line(t("Áudio"), glyph = Ic.volume) { close(); pick(t("Áudio"), C.TRACK_TYPE_AUDIO, false) }
    if (choices(C.TRACK_TYPE_TEXT).isNotEmpty()) Line(t("Legendas"), glyph = Ic.captions) { close(); pick(t("Legendas"), C.TRACK_TYPE_TEXT, true) }
}
