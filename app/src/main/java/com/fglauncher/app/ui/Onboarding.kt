package com.fglauncher.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fglauncher.app.Hub
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.LightMode
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Permission
import com.fglauncher.app.system.Permissions
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Chip
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.OnBack
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.ease
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.settings.RestrictedSheet
import com.fglauncher.app.ui.settings.ThemeGrid
import com.fglauncher.app.ui.settings.askCity
import kotlinx.coroutines.delay

/** Primeiro uso: três telas, tudo já respondido. Quem só apertar OK chega ao fim com a TV pronta. */
@Composable
fun Onboarding(hub: Hub) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val conf = Fg.conf
    val modals = LocalModals.current
    val go = remember(step) { FocusRequester() }
    LaunchedEffect(step) { repeat(20) { delay(60); if (runCatching { go.requestFocus() }.isSuccess) return@LaunchedEffect } }
    OnBack(step > 0) { step-- }
    fun finish() = hub.store.edit { it.copy(onboarded = true, favorites = it.favorites.ifEmpty { hub.apps.suggested() }) }

    Column(Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 40.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { repeat(3) { i -> val w = ease(if (i == step) 30f else 9f); Box(Modifier.width(w.dp).height(6.dp).background(if (i <= step) Fg.c.accent else Fg.c.line, CircleShape)) } }
        AnimatedContent(step, Modifier.weight(1f).fillMaxWidth(), transitionSpec = { val d = if (targetState > initialState) 1 else -1; (fadeIn(tween(320, 60)) + slideInHorizontally(tween(380)) { it / 7 * d }) togetherWith (fadeOut(tween(160)) + slideOutHorizontally(tween(260)) { -it / 9 * d }) }, label = "passo") { s ->
            when (s) {
                0 -> Column(Modifier.padding(top = 22.dp), Arrangement.spacedBy(10.dp)) {
                    Txt(t("Escolha a cara da sua TV"), Type.hero)
                    Txt(t("Mude quando quiser. Todos têm versão clara e escura."), Type.text, Fg.c.muted)
                    Row(Modifier.padding(top = 4.dp, bottom = 8.dp).keepFocus(), Arrangement.spacedBy(9.dp)) { LightMode.entries.forEach { m -> Chip(t(m.label), conf.light == m, when (m) { LightMode.LIGHT -> Ic.sun; LightMode.DARK -> Ic.moon; else -> Ic.clock }) { hub.store.edit { it.copy(light = m) } } } }
                    ThemeGrid(hub, columns = 10, cell = 69.dp)
                }
                1 -> Column(Modifier.padding(top = 22.dp), Arrangement.spacedBy(10.dp)) {
                    Txt(t("Estes ficam na tela inicial"), Type.hero)
                    Txt(t("Já escolhi os que você mais deve usar. OK põe e tira."), Type.text, Fg.c.muted, Modifier.padding(bottom = 6.dp))
                    val apps by hub.apps.all.collectAsState()
                    val order = remember(apps) { val s0 = hub.apps.suggested(apps); apps.sortedBy { a -> s0.indexOf(a.pkg).let { if (it < 0) 999 else it } } }
                    LazyVerticalGrid(GridCells.Adaptive(142.dp), Modifier.fillMaxSize().keepFocus(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp)) {
                        items(order, key = { it.pkg }) { a ->
                            Box {
                                AppCard(hub, a.pkg, width = 138.dp) { hub.store.edit { c -> c.copy(favorites = if (a.pkg in c.favorites) c.favorites - a.pkg else c.favorites + a.pkg) } }
                                if (a.pkg in conf.favorites) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(23.dp).background(Fg.c.accent, CircleShape), Alignment.Center) { Icon(Ic.check, 14.dp, Fg.c.onAccent, true) }
                            }
                        }
                    }
                }
                else -> Grants(hub)
            }
        }
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
            Button(if (step < 2) t("Continuar") else t("Começar a usar"), if (step < 2) Ic.arrowRight else Ic.check, primary = true, requester = go) { if (step < 2) step++ else finish() }
            if (step == 0) { Button(I18n.current.name, Ic.translate) { modals.pick(t("Idioma do launcher"), I18n.available(hub.app).map { it.tag to it.name }, I18n.current.tag) { v -> hub.store.edit { it.copy(language = v) }; I18n.load(hub.app, v) } }; Button(conf.city.ifBlank { t("Cidade do clima") }, Ic.cloudSun) { askCity(hub, modals) } }
            if (step > 0) Button(t("Voltar"), Ic.arrowLeft) { step-- }
        }
    }
}

/** As permissões, uma atrás da outra: cada volta da TV já abre a próxima que falta. */
@Composable
private fun Grants(hub: Hub) {
    val access by hub.tv.access.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    var chain by remember { mutableStateOf(false) }
    val asked = remember { mutableSetOf<String>() }
    val list = remember(access, tick) { Permissions.list(hub) }
    val modals = LocalModals.current
    // As que o Android bloqueia em aplicativos instalados por arquivo ficam para o fim, com a explicação.
    fun next(l: List<Permission>) {
        val p = l.firstOrNull { !it.granted && !it.blocked && it.id !in asked && it.id != "listings" }
        if (p != null) { asked += p.id; p.ask(); return }
        chain = false
        if (l.any { it.blocked }) modals.open { close -> RestrictedSheet(hub, close) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { hub.tv.refresh(); tick++ }
    LaunchedEffect(tick) { if (chain && tick > 0) { delay(450); hub.tv.refresh(); next(Permissions.list(hub)) } }
    Row(Modifier.padding(top = 22.dp), Arrangement.spacedBy(40.dp)) {
        Column(Modifier.width(300.dp), Arrangement.spacedBy(12.dp)) {
            Txt(t("Deixe funcionar sozinho"), Type.hero)
            Txt(t("A TV pede a sua confirmação para cada coisa. Toque em Permitir tudo: eu abro uma tela por vez, você liga \"FG Launcher\" e aperta Voltar."), Type.text, Fg.c.muted)
            Txt(t("Nada é obrigatório, e tudo pode ser desligado depois."), Type.small, Fg.c.muted)
            Spacer(Modifier.height(4.dp))
            Button(if (list.count { it.granted } == 0) t("Permitir tudo") else t("Continuar permitindo"), Ic.shield, primary = true, enabled = list.any { !it.granted }) { asked.clear(); chain = true; next(list) }
            if (android.os.Build.MANUFACTURER.equals("TCL", true)) Txt(t("Na TCL: se o launcher não abrir sozinho ao ligar a TV, abra o Safety Guard, Permission Shield, Auto Launch e libere o FG Launcher."), Type.small, Fg.c.muted)
        }
        LazyColumn(Modifier.weight(1f).keepFocus(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(list, key = { it.id }) { p -> Line(t(p.title), t(p.why), p.glyph, on = p.granted) { chain = false; if (p.blocked) modals.open { close -> RestrictedSheet(hub, close) } else p.ask() } }
        }
    }
}
