package com.fglauncher.app.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import com.fglauncher.app.BuildConfig
import com.fglauncher.app.Hub
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.Release
import com.fglauncher.app.core.Releases
import com.fglauncher.app.core.UpdateMode
import com.fglauncher.app.core.t
import com.fglauncher.app.files.FilesRepo
import com.fglauncher.app.system.Original
import com.fglauncher.app.system.Updater
import com.fglauncher.app.system.Upgrade
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Meter
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.confirm
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.lane
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** O que mudou, uma linha para cada coisa. */
@Composable
private fun News(lines: List<String>) = Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(7.dp)) {
    lines.take(8).forEach { l -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Icon(Ic.sparkle, 15.dp, Fg.c.accent, true, Modifier.padding(top = 3.dp)); Txt(l, Type.text, Fg.c.text, lines = 3) } }
}

/** A versão nova, do começo ao fim: o que mudou, um OK, o quanto já chegou e o que fazer se der errado. */
@Composable
fun UpdateSheet(hub: Hub, close: () -> Unit) {
    val s by hub.updater.state.collectAsState()
    val go = remember { FocusRequester() }
    var last by remember { mutableStateOf<Release?>(null) }
    s.about?.let { last = it }
    val r = s.about ?: last
    LaunchedEffect(Unit) { if (s is Updater.State.Rest) hub.updater.ask() }
    LaunchedEffect(s::class) { repeat(20) { if (runCatching { go.requestFocus() }.isSuccess) return@LaunchedEffect; delay(40) } }
    // Só quem pode aparecer por cima dos outros aplicativos, ou é a tela inicial escolhida, volta sozinho depois da troca.
    val access by hub.tv.access.collectAsState(); val returns = access.overlay || access.home
    val title = when { s is Updater.State.Checking -> t("Verificando…"); s is Updater.State.Fresh -> t("Você já tem a versão mais nova"); r != null -> t("FG Launcher {0}", r.name); else -> t("Atualizações") }
    Sheet(title, when (val x = s) {
        is Updater.State.Fresh -> t("Esta é a {0}.", BuildConfig.VERSION_NAME)
        is Updater.State.Trouble -> t(x.why)
        is Updater.State.Placing -> if (returns) t("Instalando. A TV mostra agora a tela original dela, por pouco tempo. É só esperar, sem apertar nada: o launcher volta sozinho, com tudo como você deixou.") else t("Instalando. A TV vai mostrar a tela original dela. Espere um minuto e abra o FG Launcher de novo pelo ícone: tudo estará como você deixou.")
        is Updater.State.Found -> if (x.release.name == BuildConfig.VERSION_NAME) t("Você está numa versão de teste da {0}. Esta é a final.", BuildConfig.VERSION_NAME) else null
        else -> null
    }, width = 620.dp, glyph = Ic.download) {
        if (r != null && s !is Updater.State.Checking && s !is Updater.State.Fresh) Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { News(Releases.news(r, I18n.current.tag)) }
        val x = s
        if (x is Updater.State.Fetching) Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) { Meter(x.part, Modifier.fillMaxWidth()); Txt(t("Baixando: {0}%", (x.part * 100).toInt()), Type.small, Fg.c.muted) }
        Row(Modifier.padding(top = 10.dp).keepFocus(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            when (x) {
                is Updater.State.Checking -> { Busy(26.dp); Button(t("Fechar"), requester = go) { close() } }
                is Updater.State.Fetching -> { Button(t("Continuar em segundo plano"), primary = true, requester = go) { close() }; Button(t("Parar")) { hub.updater.cancel() } }
                is Updater.State.Placing -> { Busy(26.dp); Button(t("Fechar"), requester = go) { close() } }
                is Updater.State.Found -> {
                    Button(t("Atualizar agora"), Ic.download, primary = true, requester = go) { hub.updater.install(x.release) }
                    Button(t("Agora não")) { hub.updater.later(x.release); close() }
                }
                is Updater.State.Trouble -> { Button(t("Tentar de novo"), primary = true, requester = go) { x.release?.let(hub.updater::install) ?: hub.updater.ask() }; Button(t("Fechar")) { close() } }
                else -> Button(t("Fechar"), requester = go) { close() }
            }
        }
        if (x is Updater.State.Found) Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(10.dp)) { Icon(Ic.hourglass, 15.dp, Fg.c.accent, true, Modifier.padding(top = 2.dp)); Txt(if (returns) t("Durante a instalação, a tela original da TV aparece por alguns segundos, ou por mais tempo numa TV lenta. É normal: espere, e o launcher volta sozinho.") else t("Durante a instalação, a tela original da TV aparece. É normal: espere um minuto e abra o FG Launcher de novo pelo ícone."), Type.small, Fg.c.muted, lines = 3) }
        if (x is Updater.State.Found && !hub.updater.allowed) Txt(t("Na primeira vez, a TV pergunta se o FG Launcher pode instalar aplicativos. Permita e volte."), Type.small, Fg.c.muted, Modifier.padding(top = 6.dp), lines = 3)
        if (x is Updater.State.Found && Build.VERSION.SDK_INT >= 31) Line(t("Instalar sozinho daqui em diante"), t("Só com a TV parada, nunca no meio de um filme"), Ic.moonStars, on = Fg.conf.updates == UpdateMode.AUTO, modifier = Modifier.padding(top = 4.dp)) { hub.store.edit { it.copy(updates = if (it.updates == UpdateMode.AUTO) UpdateMode.NOTICE else UpdateMode.AUTO) } }
    }
}

/** O que mudou nesta versão. */
@Composable
fun NewsSheet(hub: Hub, close: () -> Unit) = Sheet(t("O que mudou na {0}", BuildConfig.VERSION_NAME), width = 620.dp, glyph = Ic.sparkle) {
    val go = remember { FocusRequester() }
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { News(hub.updater.news()) }
    Row(Modifier.padding(top = 10.dp)) { Button(t("Entendi"), primary = true, requester = go) { close() } }
}

/** O launcher caiu ao abrir e voltou mais leve, ou como veio de fábrica. O que a pessoa tinha está guardado, e é ela quem decide. */
@Composable
fun RecoverSheet(hub: Hub, copy: Upgrade.Copy, mode: com.fglauncher.app.system.Falls.Mode, close: () -> Unit) {
    val go = remember { FocusRequester() }
    val day = remember { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, I18n.locale).format(java.util.Date(copy.at)) }
    Sheet(t("As suas configurações estão guardadas"), if (mode == com.fglauncher.app.system.Falls.Mode.TURNS) t("A TV reiniciou três vezes seguidas logo depois de ligar. Para ajudar, o launcher voltou mais leve: sem o fundo, o vidro, as câmeras ao vivo e o que abria ao ligar a TV.") else if (mode == com.fglauncher.app.system.Falls.Mode.LIGHT) t("O launcher fechou sozinho três vezes ao abrir. Para a TV não ficar sem tela inicial, ele voltou mais leve: sem o fundo, o vidro e as câmeras ao vivo.") else t("O launcher fechou sozinho várias vezes ao abrir e voltou ao padrão de fábrica, para a TV não ficar sem tela inicial."), width = 620.dp, glyph = Ic.undo) {
        Line(t("Voltar ao que era"), t("Tudo como em {0}: temas, fileiras, botões e câmeras", day), Ic.undo, requester = go) { hub.scope.launch { com.fglauncher.app.system.Falls.settled(hub.app.filesDir); hub.toast(if (Upgrade.restore(hub, copy)) t("Configurações restauradas") else t("Esta cópia não pôde ser lida")) }; close() }
        Line(t("Continuar assim"), t("A cópia fica em Ajustes, Atualizações, Cópias das configurações"), Ic.check) { com.fglauncher.app.system.Falls.settled(hub.app.filesDir); close() }
    }
}

/** As cópias das configurações, feitas a cada troca de versão. */
@Composable
fun CopiesSheet(hub: Hub, close: () -> Unit) {
    val modals = LocalModals.current
    var tick by remember { mutableStateOf(0) }
    val list = remember(tick) { Upgrade.copies(hub.app) }
    val day = remember { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, I18n.locale) }
    Sheet(t("Cópias das configurações"), if (list.isEmpty()) t("Ainda não há nenhuma. O launcher faz uma sozinho antes de cada versão nova.") else t("Escolha uma para voltar a ela. As configurações de agora viram uma cópia também."), width = 620.dp, glyph = Ic.undo) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            list.forEach { c -> Line(day.format(java.util.Date(c.at)), t("Versão {0}", c.version) + ", " + FilesRepo.size(c.file.length()), Ic.clock) {
                modals.confirm(t("Voltar a estas configurações?"), t("Temas, fileiras, botões, câmeras e o resto voltam a ser como eram nesse dia."), t("Voltar a elas")) { hub.scope.launch { hub.toast(if (Upgrade.restore(hub, c)) t("Configurações restauradas") else t("Esta cópia não pôde ser lida")) }; close() }
            } }
        }
        Row(Modifier.padding(top = 10.dp).lane(), Arrangement.spacedBy(10.dp)) {
            Button(t("Fazer uma cópia agora"), Ic.plus) { hub.store.flush(); if (Upgrade.save(hub.app)) { tick++; hub.toast(t("Cópia feita")) } }
            Button(t("Fechar"), primary = true) { close() }
        }
    }
}

/** As telas da TV que podem ser a procurada. Escolher uma abre e guarda: da próxima vez, vai direto. */
@Composable
fun OriginalSheet(hub: Hub, m: Original.Menu, close: () -> Unit) {
    val list = remember { Original.doors(hub, m) }
    val screens = Fg.conf.screens
    Sheet(t(m.title), if (list.isEmpty()) t("Esta TV não deixa nenhuma tela própria à mostra. O launcher abre a do Android.") else t("Abra uma por uma até achar a certa. A última que você abrir por aqui fica guardada."), width = 620.dp, glyph = Ic.wrench) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            if (list.isNotEmpty()) Line(t("Automático"), t("O launcher escolhe"), Ic.magic, on = list.none { Original.taught(screens, m, it) }) { Original.forget(hub, m) }
            // Apertar de novo a que está marcada a desmarca, e o launcher volta a escolher. Uma que não abre nada não fica marcada.
            list.take(24).forEach { d -> val on = Original.taught(screens, m, d); Line(d.label, d.at.className.substringAfterLast('.'), Ic.openOut, on = on) {
                if (on) Original.forget(hub, m) else hub.scope.launch { if (!Original.teach(hub, m, d)) hub.toast(t("Esta tela não abre nesta TV")) }
            } }
        }
        Row(Modifier.padding(top = 10.dp)) { Button(t("Pronto"), primary = true) { close() } }
    }
}
