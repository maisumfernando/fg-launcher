package com.fglauncher.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.fglauncher.app.Hub
import com.fglauncher.app.core.RowKind
import com.fglauncher.app.core.WatchCard
import com.fglauncher.app.core.Watching
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Permissions
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalActive
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Meter
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.confirm
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.settings.Tall
import java.io.File

/** O pé da imagem escurece um pouco, para a barra e o ícone se lerem sobre qualquer cena. */
private val FootShade = Brush.verticalGradient(0.52f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.62f))

/** Um vídeo, filme ou episódio que ficou pela metade: a cena, de que aplicativo é, e até onde se viu. */
@Composable
fun WatchTile(hub: Hub, p: WatchCard, modifier: Modifier = Modifier, requester: FocusRequester? = null, onFocus: (Color) -> Unit = {}, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val touch = rememberTouch()
    val art = rememberArt(hub, p.pkg)
    val app = hub.apps.labelOf(p.pkg)
    val width = 164.dp * (Fg.conf.cardSize / 100f)
    val color = art?.let { Color(it.color) } ?: Fg.c.raised
    // Sem imagem do vídeo, ou com uma que não abriu, a capa do aplicativo ocupa o lugar dela.
    var shown by remember(p.art) { mutableStateOf(p.art != null) }
    val left = when { p.progress != null || p.title == app -> null; p.position >= Watching.ENOUGH -> t("Parou em {0}", Watching.clock(p.position)); else -> null }
    val detail = p.detail.ifBlank { left ?: if (p.title == app) t("Continuar no aplicativo") else app }
    Column(modifier.width(width), Arrangement.spacedBy(9.dp)) {
        CardFrame(touch, Modifier.semantics { contentDescription = "${p.title}, $app" }.size(width, width * 0.5625f), Fg.conf.corner.dp, requester, onLong = onLong, onFocus = { onFocus(color) }, onClick = onClick) {
            if (shown) AsyncImage(p.art!!.let { if (it.startsWith("/")) File(it) else it }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onError = { shown = false })
            else if (art?.banner != null) Image(remember(art) { art.banner.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Box(Modifier.fillMaxSize().background(remember(color) { cover(color) }), Alignment.Center) { art?.icon?.let { Image(remember(it) { it.asImageBitmap() }, null, Modifier.size(width * 0.24f).clip(RoundedCornerShape(10.dp))) } }
            if (shown || p.progress != null) Box(Modifier.fillMaxSize().background(FootShade))
            if (shown) art?.icon?.let { Image(remember(it) { it.asImageBitmap() }, null, Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = if (p.progress != null) 18.dp else 8.dp).size(20.dp).clip(RoundedCornerShape(5.dp))) }
            p.progress?.takeIf { it > 0.01f }?.let { Meter(it, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp).height(4.dp), if (Fg.c.dark) Fg.c.accent else Color.White, Color.White.copy(alpha = 0.34f)) }
        }
        Column { Txt(p.title, Type.small, lines = 1, slide = touch.rested); Txt(detail, Type.small.copy(fontSize = Type.small.fontSize * 0.9f), Fg.c.muted, lines = 1) }
    }
}

/** O que dá para fazer com um cartão de "Continuar assistindo". */
@Composable
fun WatchMenu(hub: Hub, p: WatchCard, close: () -> Unit) {
    val modals = LocalModals.current
    val app = hub.apps.labelOf(p.pkg)
    Sheet(p.title, if (p.title == app) null else app, glyph = Ic.play) {
        Line(t("Continuar"), glyph = Ic.play) { close(); if (!hub.watch.open(p)) hub.toast(t("Este aplicativo não pôde ser aberto")) }
        Line(t("Abrir {0}", app), glyph = Ic.openOut) { close(); openApp(hub, modals, p.pkg) }
        Line(t("Tirar da fileira"), t("Volta se você assistir de novo"), Ic.minus) { hub.watch.remove(p); close() }
        Line(t("Não mostrar nada de {0}", app), glyph = Ic.eyeOff) { hub.store.edit { it.copy(watchOff = it.watchOff + p.pkg) }; close() }
        Line(t("O que aparece aqui"), glyph = Ic.sliders) { close(); modals.open { c -> WatchSheet(hub, c) } }
    }
}

/** De quais aplicativos a fileira fala, e o que o launcher lembra. */
@Composable
fun WatchSheet(hub: Hub, close: () -> Unit) {
    val modals = LocalModals.current
    val conf = Fg.conf
    val access by hub.tv.access.collectAsState()
    val list by produceState(emptyList<String>(), access) { value = hub.watch.sources() }
    // O que falta liberar: sem a lista da TV, somem os filmes e séries; sem as notificações, o YouTube e os outros que só dizem o que está tocando.
    val asks = remember(access, LocalActive.current) { Permissions.list(hub).filter { it.id == "listings" || it.id == "notices" }.filter { !it.granted } }
    Tall(t("Continuar assistindo"), t("Só o que foi assistido nos últimos 30 dias. Cada aplicativo decide o que conta à TV: uns dizem o episódio e o minuto; outros, só que estavam tocando."), foot = {
        Button(t("Esquecer tudo"), Ic.trash) { modals.confirm(t("Esquecer o que foi assistido?"), t("A fileira começa do zero. Nada muda dentro dos aplicativos."), t("Esquecer")) { hub.watch.forget(); hub.toast(t("Histórico apagado")) } }
        if (conf.rows.any { it.kind == RowKind.CONTINUE && it.visible }) Button(t("Tirar a fileira"), Ic.eyeOff) { hub.store.edit { c -> c.copy(rows = c.rows.map { if (it.kind == RowKind.CONTINUE) it.copy(visible = false) else it }) }; hub.toast(t("Ela volta em Ajustes, Tela inicial, Fileiras")); close() }
        Button(t("Pronto"), primary = true) { close() }
    }) {
        items(asks, key = { "falta-" + it.id }) { p -> Line(if (p.id == "listings") t("Ler a lista de filmes e séries da TV") else t("Saber o que está tocando"), t("Falta liberar. OK abre a pergunta do Android."), p.glyph, on = false) { p.ask() } }
        item { Line(t("Lembrar o que eu assisto"), t("Para os aplicativos que não contam à TV, como o YouTube. Fica só neste aparelho."), Ic.clock, on = conf.watchKeep) { hub.store.edit { it.copy(watchKeep = !it.watchKeep) } } }
        items(list, key = { it }) { pkg ->
            val art = rememberArt(hub, pkg)
            Line(hub.apps.labelOf(pkg), on = pkg !in conf.watchOff, lead = { art?.icon?.let { Image(remember(it) { it.asImageBitmap() }, null, Modifier.size(26.dp).clip(RoundedCornerShape(6.dp))) } ?: Icon(Ic.apps, 22.dp, Fg.c.muted) }) {
                hub.store.edit { it.copy(watchOff = if (pkg in it.watchOff) it.watchOff - pkg else it.watchOff + pkg) }
            }
        }
    }
}
