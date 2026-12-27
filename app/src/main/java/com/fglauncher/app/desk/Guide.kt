package com.fglauncher.app.desk

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.UiEvent
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.PadSheet
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Txt

/** A última tecla que chegou, para a tela de teste. */
object LastKey { var name by mutableStateOf(""); var board by mutableStateOf("") }

/** O que está ligado à TV, com um campo para experimentar o teclado. */
@Composable
fun DevicesView(hub: Hub) {
    val desk = LocalDesk.current; val devices = LocalDevices.current; val c = Fg.c; val conf = Fg.conf.desk; val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().thumb(scroll).verticalScroll(scroll).padding(20.dp), Arrangement.spacedBy(10.dp)) {
        if (devices.things.isEmpty()) Row(Modifier.fillMaxWidth().background(c.raised.copy(alpha = 0.45f), RoundedCornerShape(16.dp)).padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(Ic.usb, 30.dp, c.accent); Column { Txt(t("Nenhum mouse ou teclado ligado agora"), Type.label); Txt(t("Encaixe o adaptador USB na TV, ou emparelhe pelo Bluetooth nos ajustes dela. A mesa reconhece na hora, sem instalar nada."), Type.text, c.muted) } }
        devices.things.forEach { d -> Row(Modifier.fillMaxWidth().background(c.raised.copy(alpha = 0.45f), RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(if (d.board) Ic.keyboard else Ic.pointer, 26.dp, c.accent, true); Column(Modifier.weight(1f)) { Txt(d.name, Type.label, lines = 1); Txt(if (d.mouse && d.board) t("Mouse e teclado") else if (d.board) t("Teclado") else t("Mouse"), Type.small, c.muted) }; Icon(Ic.checkCircle, 20.dp, c.accent, true) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Word(t("Usar o celular como trackpad"), Ic.phone) { hub.events.tryEmit(UiEvent.Show { close -> PadSheet(hub, close) }) }; Word(t("Bluetooth da TV"), Ic.bluetooth) { desk.away = true; if (!hub.tv.open(android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))) hub.tv.openSettings() } }
        Rule()
        Txt(t("Experimente o teclado"), Type.heading)
        var text by remember { mutableStateOf("") }
        Input(text, { text = it }, Modifier.fillMaxWidth().height(44.dp), t("Escreva aqui: ação, coração, você, 100%"), Ic.keyboard, style = Type.label)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Txt(if (LastKey.name.isEmpty()) t("A tecla apertada aparece aqui") else t("Última tecla: {0}", LastKey.name), Type.text, c.muted, lines = 1); Choice(listOf("auto" to t("Automático"), "br" to "ABNT2", "tv" to t("Da TV")), conf.keys) { v -> desk.edit { it.copy(keys = v) } } }
        Txt(t("No automático, o teclado brasileiro com Ç é reconhecido mesmo que a TV o trate como americano."), Type.small, c.muted)
        Rule()
        Txt(t("Experimente o mouse"), Type.heading)
        var n by remember { mutableIntStateOf(0) }; var said by remember { mutableStateOf("") }
        val left = t("Botão esquerdo"); val right = t("Botão direito"); val twice = t("Clique duplo"); val mid = t("Botão do meio")
        val over = rememberOver()
        Box(Modifier.fillMaxWidth().height(64.dp).background(c.raised.copy(alpha = 0.45f), RoundedCornerShape(16.dp)).wash(over, 16.dp).mouse(over, onRight = { _, _ -> said = right; n++ }, onDouble = { said = twice; n++ }, onMiddle = { said = mid; n++ }) { said = left; n++ }, Alignment.Center) { Txt(if (n == 0) t("Clique aqui com cada botão") else said, Type.label, if (n == 0) c.muted else c.accent) }
    }
}

private class Page(val title: String, val glyph: Glyph, val rows: List<Pair<String, String>>)

private val PAGES = listOf(
    Page(k("Controle remoto"), Ic.game, listOf(
        k("Setas") to k("Movem o ponteiro. Contra a borda da tela, rolam a página."),
        "OK" to k("Clica. Duas vezes, clique duplo."),
        k("Segurar OK") to k("Abre a roda: rolar, botão direito, arrastar e digitar."),
        k("Voltar") to k("Fecha o que está por cima ou volta uma página. Duas vezes seguidas, sai do modo desktop."),
        k("Canal + e −") to k("Rolam a página."),
        "Menu" to k("Botão direito."),
        k("Início") to k("Vai para a tela da TV. As janelas esperam."),
    )),
    Page(k("Janelas"), Ic.frame, listOf(
        k("Barra do alto") to k("Arraste para mover. Clique duplo para encher a tela."),
        k("Bordas da tela") to k("Leve a janela até uma borda ou canto e ela se encaixa na metade ou num quarto."),
        k("Bordas da janela") to k("Puxe para mudar o tamanho."),
        k("Botão direito no quadrado") to k("Encaixes e proporções prontas: 16:9, 4:3, folha e outras."),
        k("Botão direito no nome") to k("Aproximar o conteúdo, manter por cima e organizar."),
    )),
    Page(k("Teclado"), Ic.keyboard, listOf(
        "Ctrl + Esc" to k("Abre o menu com tudo."),
        "Ctrl + Alt + setas" to k("Encaixa a janela na metade, no canto ou na tela toda."),
        "Ctrl + Alt + D" to k("Mostra a área de trabalho."),
        "F9" to k("Mostra todas as janelas."),
        "F11" to k("Tela cheia, sem barras."),
        "Alt + F4" to k("Fecha a janela."),
        "Alt + Tab" to k("Troca de janela."),
        "Ctrl + C, V, X, Z" to k("Copiar, colar, recortar e desfazer."),
        "Ctrl + Alt + S" to k("Captura a tela. Puxe para recortar um pedaço."),
        "Ctrl + T, W, L, F" to k("No navegador: aba nova, fechar a aba, endereço e procurar na página."),
        "Ctrl + + e −" to k("Aumenta e diminui o conteúdo."),
    )),
    Page(k("Mouse"), Ic.pointer, listOf(
        k("Botão direito") to k("Abre as opções do que está sob o ponteiro: copiar, colar, capturar, encaixar."),
        k("Clique duplo") to k("Escreve numa casa da planilha ou enche a tela com a janela."),
        k("Botão lateral") to k("Volta."),
        k("Velocidade") to k("Escolha em Personalizar, Ponteiro e teclado. Vale também nas outras telas do launcher."),
    )),
    Page(k("Planilha"), Ic.grid, listOf(
        "Tab, Enter" to k("Terminam a casa e passam para a do lado ou a de baixo."),
        "=" to k("Começa uma conta. Clique nas casas para pôr o endereço delas."),
        "F2" to k("Muda o que já está escrito na casa."),
        "Alt + =" to k("Soma os números acima."),
        k("Puxar o cantinho") to k("Continua a sequência: números, datas, meses e contas."),
        "Ctrl + S" to k("Guarda uma cópia em Excel, PDF ou CSV."),
    )),
    Page(k("Celular"), Ic.phone, listOf(
        k("Um dedo") to k("Move o ponteiro. Um toque clica."),
        k("Dois toques e arrastar") to k("Arrasta uma janela ou escolhe um texto."),
        k("Dois dedos") to k("Rolam. Um toque com os dois é o botão direito."),
        k("Pinça") to k("Aproxima páginas, fotos e PDF."),
        k("Três dedos") to k("Para cima, todas as janelas. Para baixo, a área de trabalho. Para os lados, troca de janela."),
    )),
)

/** Como usar, em folhas curtas. */
@Composable
fun HelpView() {
    var at by remember { mutableIntStateOf(0) }; val c = Fg.c; val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp)) {
        Choice(PAGES.mapIndexed { i, p -> i to t(p.title) }, at) { at = it }
        Column(Modifier.fillMaxWidth().weight(1f).thumb(scroll).verticalScroll(scroll), Arrangement.spacedBy(3.dp)) {
            PAGES[at].rows.forEach { (a, b) -> Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Box(Modifier.width(210.dp)) { Box(Modifier.background(c.raised.copy(alpha = 0.6f), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 6.dp)) { Txt(t(a), Type.label, lines = 1) } }; Txt(t(b), Type.text, c.muted, Modifier.weight(1f)) } }
        }
    }
}

/** Um mouse ou teclado acabou de ser ligado: a mesa se oferece, uma vez por ligada. */
@Composable
fun OfferSheet(hub: Hub, thing: Devices.Thing, close: () -> Unit) = Sheet(if (thing.board) t("Teclado ligado à TV") else t("Mouse ligado à TV"), t("Quer abrir o modo desktop? A TV vira um computador simples, com janelas, navegador, textos e arquivos."), glyph = if (thing.board) Ic.keyboard else Ic.pointer) {
    Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(9.dp)) { Button(t("Abrir"), Ic.layout, primary = true) { close(); Desk.enter(hub) }; Button(t("Agora não")) { close() }; Button(t("Não oferecer mais")) { close(); hub.desk.edit { it.copy(offer = false) } } }
}
