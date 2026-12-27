package com.fglauncher.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.AskActivity
import com.fglauncher.app.system.Gadget
import com.fglauncher.app.system.HelperService
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.pick
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Os aparelhos Bluetooth: OK conecta ou troca, e o resto fica a um OK dali. Abre dentro do launcher ou por cima de um jogo.
 * @param away tira da frente as janelas do launcher, quando é a vez de uma tela da TV.
 */
@Composable
fun BluetoothSheet(hub: Hub, close: () -> Unit, away: () -> Unit = {}) {
    val blue = hub.blue; val modals = LocalModals.current
    var tick by remember { mutableIntStateOf(0) }
    val all by blue.all.collectAsState(); val out by blue.sounding.collectAsState(); val searching by blue.searching.collectAsState(); val joining by blue.joining.collectAsState()
    var asked by remember { mutableStateOf(false) }
    val on = remember(tick, all) { blue.on }; val allowed = remember(tick, all) { blue.allowed }; val may = remember(tick, all) { blue.mayLook }
    DisposableEffect(tick) { blue.watch(); onDispose { blue.unwatch() } }
    // Quem ainda não pareou nada veio para isso: a busca começa sozinha. Com um fone em uso, ela só roda a pedido, porque atrapalha o som.
    LaunchedEffect(allowed, may, on) { delay(900); if (on && may && blue.all.value.none { it.paired }) { asked = true; blue.search() } }
    val mine = all.filter { it.paired }; val near = all.filter { !it.paired }
    // Por cima de um jogo, a nossa janela cobriria a pergunta da TV: ela sai, e volta com a resposta.
    fun license() { val over = HelperService.instance?.floating == true; if (over) away(); AskActivity.ask(hub, blue.licenses) { if (over) Actions.run(hub, "bt") else { tick++; blue.refresh() } } }
    fun look() { if (!may) license() else { asked = true; blue.search() } }

    Tall(t("Bluetooth"), when { !blue.exists -> t("Esta TV não tem Bluetooth."); !on -> t("O Bluetooth está desligado."); out != null -> t("O som está saindo por {0}.", out!!); else -> t("O som está saindo pela TV.") }, width = 520, foot = {
        if (blue.exists) Button(t("Tela de Bluetooth da TV"), Ic.wrench) { away(); blue.room(fresh = false) }
        Button(t("Fechar")) { close() }
    }) {
        if (!blue.exists) return@Tall
        if (!on) { item(key = "on") { Line(t("Ligar o Bluetooth"), glyph = Ic.bluetooth) { hub.scope.launch { if (blue.turnOn()) tick++ else { away(); blue.room(fresh = false) } } } }; return@Tall }
        if (!allowed) item(key = "license") { Line(t("Mostrar os meus aparelhos"), t("A TV pede uma permissão, \"Dispositivos por perto\". É uma vez só"), Ic.shield) { license() } }
        items(mine, key = { it.id }) { g -> Known(hub, g, joining == g.id, mine.any { it.connected && it.id != g.id && it.kind == Gadget.Kind.SOUND } && g.kind == Gadget.Kind.SOUND, away) }
        item(key = "new") { Line(t("Conectar um aparelho novo"), if (searching) t("Procurando… Deixe o aparelho em modo de pareamento") else t("Ponha o fone, a caixa ou o controle em modo de pareamento e aperte OK"), Ic.plus, end = if (!searching) null else { _ -> Busy(20.dp) }) { look() } }
        items(near, key = { "n" + it.id }) { g -> Line(g.name, if (joining == g.id) t("Conectando…") else t("OK pareia e conecta"), g.kind.glyph, end = if (joining != g.id) null else { _ -> Busy(20.dp) }) { blue.join(g, away) } }
        if (asked && !searching && near.isEmpty()) item(key = "none") { Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Txt(t("Nenhum aparelho novo apareceu. Aproxime-o da TV e procure de novo, ou use a tela da TV."), Type.small, Fg.c.muted) } }
    }
}

/** Um aparelho já pareado: OK conecta. No que já está conectado, OK mostra o que se pode fazer com ele. */
@Composable
private fun Known(hub: Hub, g: Gadget, busy: Boolean, swap: Boolean, away: () -> Unit) {
    val modals = LocalModals.current
    val menu = {
        modals.pick<String>(g.name, listOfNotNull(if (g.connected) "off" to t("Desconectar") else "on" to t("Conectar"), "forget" to t("Esquecer este dispositivo")), null) { v ->
            when (v) { "off" -> hub.blue.leave(g, away); "on" -> hub.blue.join(g, away); else -> if (!hub.blue.forget(g)) { away(); hub.blue.room(fresh = false) } }
        }
    }
    val detail = if (busy) t("Conectando…") else if (g.connected) listOfNotNull(t("Conectado"), if (g.battery in 0..100) t("Bateria {0}%", g.battery) else null).joinToString(". ") else if (swap) t("OK troca para este") else t("OK conecta")
    Line(g.name, detail, g.kind.glyph, on = if (busy) null else g.connected, end = if (!busy) null else { _ -> Busy(20.dp) }, onLong = menu) { if (g.connected) menu() else hub.blue.join(g, away) }
}
