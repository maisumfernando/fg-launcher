package com.fglauncher.app.ui

import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.Terms
import com.fglauncher.app.core.t
import com.fglauncher.app.system.HelperService
import com.fglauncher.app.system.Original
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.HaloHost
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.OnBack
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.enterAt
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * O termo de uso, uma vez só: antes do primeiro uso, para quem instala, e na primeira vez que a tela inicial aparece, para quem vem de uma versão sem
 * ele. Mora só aqui, na tela do launcher: não passa por cima de um filme, de um jogo nem de uma entrada HDMI. Quem não aceita não fica preso.
 */
@Composable
fun TermsScreen(hub: Hub, onAccept: () -> Unit) {
    var away by rememberSaveable { mutableStateOf(hub.pact.refused) }
    if (away) Refused(hub) { away = false }
    else Reading(hub, onYes = { hub.pact.accept(); onAccept() }, onNo = { hub.pact.refuse(); HelperService.instance?.hush(); away = true })
}

@Composable
private fun Reading(hub: Hub, onYes: () -> Unit, onNo: () -> Unit) {
    val modals = LocalModals.current
    val first = remember { FocusRequester() }; val go = remember { FocusRequester() }; val body = remember { FocusRequester() }
    val came = remember { hub.store.now.onboarded }
    var at by remember { mutableIntStateOf(0) }
    // O foco começa no texto, e não no botão: quem aperta OK por costume ainda não aceitou nada.
    LaunchedEffect(Unit) { repeat(40) { delay(50); if (runCatching { first.requestFocus() }.isSuccess && it > 3) return@LaunchedEffect } }
    // O Voltar leva aos botões. Fechar esta tela não teria para onde ir.
    OnBack(modals.stack.isEmpty()) { runCatching { go.requestFocus() } }
    Column(Modifier.fillMaxSize().padding(horizontal = 58.dp, vertical = 34.dp)) {
        Txt(t(Terms.title), Type.title, modifier = Modifier.padding(horizontal = 6.dp), lines = 2)
        Txt(if (came) t("Leia com a seta para baixo. Ele aparece uma vez só, e tudo o que você configurou continua como estava.") else t("Leia com a seta para baixo. Ele aparece uma vez só."), Type.text, Fg.c.muted, Modifier.padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 10.dp))
        Clauses(Modifier.weight(1f).fillMaxWidth(), body, first, { at = it }) { runCatching { go.requestFocus() } }
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 12.dp).enterAt(go, body), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
            Button(t("Li e aceito"), Ic.check, primary = true, requester = go) { onYes() }
            Button(t("Não aceito"), Ic.x) { onNo() }
            Button(I18n.current.name, Ic.translate) { modals.pick(t("Idioma do launcher"), I18n.available(hub.app).map { it.tag to it.name }, I18n.current.tag) { v -> hub.store.edit { it.copy(language = v) }; I18n.load(hub.app, v) } }
            // Quantos itens ainda há: sem isto, quem só vê os primeiros pode achar que acabou.
            Spacer(Modifier.weight(1f)); Txt("${at + 1}/${Terms.clauses.size}", Type.label, Fg.c.muted); if (at + 1 < Terms.clauses.size) Icon(Ic.down, 15.dp, Fg.c.muted)
        }
    }
}

/**
 * Os itens do termo. O foco anda de um em um, e o leitor de tela lê o que está em foco. Um item maior que a tela, com a letra grande, anda por partes
 * antes de dar a vez ao seguinte: sem isso, o fim dele não se leria.
 */
@Composable
private fun Clauses(modifier: Modifier, body: FocusRequester, first: FocusRequester, onAt: (Int) -> Unit = {}, onEnd: () -> Unit) {
    val state = rememberLazyListState(); val scope = rememberCoroutineScope()
    var at by remember { mutableIntStateOf(0) }
    val spots = remember { List(Terms.clauses.size) { if (it == 0) first else FocusRequester() } }
    fun rest(down: Boolean): Float {
        val info = state.layoutInfo; val it = info.visibleItemsInfo.firstOrNull { i -> i.index == at } ?: return 0f
        val left = if (down) it.offset + it.size - (info.viewportEndOffset - info.afterContentPadding) else -it.offset
        return if (left < 6) 0f else minOf(left.toFloat(), (info.viewportEndOffset - info.viewportStartOffset) * 0.6f) * if (down) 1 else -1
    }
    HaloHost(modifier.clipToBounds()) {
        LazyColumn(
            Modifier.fillMaxSize().onPreviewKeyEvent { e ->
                val k = e.nativeKeyEvent.keyCode; val down = k == android.view.KeyEvent.KEYCODE_DPAD_DOWN
                if (e.nativeKeyEvent.action != android.view.KeyEvent.ACTION_DOWN || !down && k != android.view.KeyEvent.KEYCODE_DPAD_UP) return@onPreviewKeyEvent false
                val by = rest(down); if (by == 0f) return@onPreviewKeyEvent false
                scope.launch { state.animateScrollBy(by, tween(180)) }; true
            }.focusRequester(body).keepFocus(),
            state, PaddingValues(horizontal = 6.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            itemsIndexed(Terms.clauses) { i, c -> Clause(i + 1, t(c), spots[i], onFocus = { at = i; onAt(i) }) { if (i + 1 < spots.size && runCatching { spots[i + 1].requestFocus() }.isSuccess) Unit else onEnd() } }
            if (I18n.current.tag != "pt-BR") item { Txt(t(Terms.translated), Type.small, Fg.c.muted, Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        }
    }
}

@Composable
private fun Clause(n: Int, text: String, requester: FocusRequester, onFocus: () -> Unit, onClick: () -> Unit) {
    val touch = rememberTouch(); val (name, words) = remember(text) { Terms.parts(text) }
    Column(Modifier.fillMaxWidth().tv(touch, corner = 16.dp, gap = 0.dp, requester = requester, onFocus = onFocus, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(3.dp)) {
        Txt("$n. $name", Type.heading, Fg.c.accent)
        // Na página, o texto segue o nome na mesma linha; aqui, começa uma.
        Txt(words.replaceFirstChar { it.titlecase(I18n.locale) }, Type.text.copy(fontSize = 15.sp, lineHeight = 21.sp))
    }
}

/** Quem não aceitou: a tela original da TV, a um OK, e como tirar o launcher daqui, agora ou depois. */
@Composable
private fun Refused(hub: Hub, onRead: () -> Unit) {
    val go = remember { FocusRequester() }
    LaunchedEffect(Unit) { repeat(40) { delay(50); if (runCatching { go.requestFocus() }.isSuccess && it > 3) return@LaunchedEffect } }
    // Aqui o Voltar sai mesmo do launcher.
    fun leave() { if (!Original.home(hub)) hub.tv.openSettings() }
    OnBack(true) { leave() }
    Column(Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 40.dp), Arrangement.spacedBy(12.dp)) {
        Txt(t("Sem o aceite, o FG Launcher não funciona"), Type.hero)
        Txt(t("Nada do que você configurou foi apagado, e o botão Início volta a abrir a tela original da TV."), Type.text, Fg.c.muted, Modifier.padding(bottom = 6.dp))
        Column(Modifier.widthIn(max = 800.dp), Arrangement.spacedBy(12.dp)) {
            listOf(
                t("Para desinstalar agora, escolha \"Desinstalar\" aqui embaixo e confirme na janela da TV. Os ajustes que o launcher mudou voltam antes a ser como eram."),
                t("Para desinstalar depois, abra os ajustes da TV, entre em Aplicativos, escolha FG Launcher e Desinstalar."),
                t("Se mudar de ideia, abra o FG Launcher pelo ícone dele e aceite o termo."),
            ).forEachIndexed { i, s -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Txt("${i + 1}", Type.heading, Fg.c.accent, Modifier.widthIn(min = 13.dp)); Txt(s, Type.text.copy(fontSize = 16.sp, lineHeight = 23.sp)) } }
        }
        Row(Modifier.padding(top = 14.dp).keepFocus(), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
            Button(t("Abrir a tela original da TV"), Ic.house, primary = true, requester = go) { leave() }
            Button(t("Desinstalar"), Ic.trash) { hub.scope.launch { hub.tv.undoAll(); hub.store.flush(); hub.apps.uninstall(hub.app.packageName) } }
            Button(t("Ler o termo de novo"), Ic.newspaper) { onRead() }
        }
    }
}

/** O termo, para reler quando quiser: Ajustes, Sobre e apoiar. */
@Composable
fun TermsSheet(close: () -> Unit) = Sheet(t(Terms.title), width = 760.dp, glyph = Ic.newspaper) {
    val first = remember { FocusRequester() }; val go = remember { FocusRequester() }; val body = remember { FocusRequester() }
    Clauses(Modifier.weight(1f).fillMaxWidth(), body, first) { runCatching { go.requestFocus() } }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp).enterAt(go, body)) { Button(t("Fechar"), primary = true, requester = go) { close() } }
}
