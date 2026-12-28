package com.fglauncher.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.Range
import com.fglauncher.app.core.Stats
import com.fglauncher.app.core.t
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.FgTheme
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.Txt
import kotlinx.coroutines.launch

/** As linhas do painel, na ordem. Uma medida que a TV não deu não vira linha: nem traço, nem zero, nem palpite. */
fun rowsOf(s: Stats): List<Pair<String, String>> = listOfNotNull(
    Stats.size(s.height, s.width)?.let { t("Vídeo") to "${s.width} × ${s.height}  $it" },
    s.fps?.let { t("Quadros por segundo") to Stats.rate(it) },
    if (s.lost != null && s.shown != null && s.shown > 48) t("Quadros perdidos") to t("{0} de {1}", s.lost, s.shown) else null,
    s.range?.let { t("Cor e brilho") to it.label },
    s.video?.let { t("Formato do vídeo") to if (s.secure) t("{0}, protegido", it) else it },
    s.sound?.let { a -> t("Som") to listOfNotNull(a.format + if (a.pass) "" else a.layout?.let { " $it" }.orEmpty(), a.khz?.takeIf { !a.pass }?.let { Stats.hertz(it).let { h -> if ('.' in h) h.trimEnd('0') else h } + " kHz" }).joinToString(", ") },
    s.output?.let { t("Saída de som") to it },
    if (s.panelWidth != null && s.panelHeight != null) t("Tela") to "${s.panelWidth} × ${s.panelHeight}" + (s.hertz?.let { ", ${Stats.hertz(it)} Hz" } ?: "") else null,
    s.panelRanges.takeIf { it.isNotEmpty() }?.let { t("A tela aceita") to it.joinToString(", ") },
    s.mbps?.let { t("Internet da TV") to t("{0} Mbps, estimativa", if (it < 10) "%.1f".format(it) else "%.0f".format(it)) },
)

/** O painel completo, no canto de cima, por cima do vídeo. Não recebe foco: o controle continua no aplicativo. No pé, ele diz como sair. */
@Composable
fun StatsCard(hub: Hub) {
    val conf by hub.store.config.collectAsState()
    FgTheme(conf) {
        val s by hub.nerd.now.collectAsState()
        Glass(Modifier.width(372.dp), corner = 20.dp) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), Arrangement.spacedBy(7.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Ic.chart, 18.dp, Fg.c.accent, true); Txt(s.app ?: t("Estatísticas do vídeo"), Type.heading, lines = 1) }
                rowsOf(s).forEach { (k, v) -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Txt(k, Type.small, Fg.c.muted, Modifier.width(126.dp), lines = 1); Txt(v, Type.small, Fg.c.text, Modifier.weight(1f), lines = 2) } }
                if (!hub.nerd.allowed) Txt(t("Resolução, formato e som do vídeo: libere uma vez em Ajustes, Imagem e som"), Type.small, Fg.c.muted, Modifier.padding(top = 3.dp))
                Txt(if (hub.nerd.backs) t("Voltar fecha este painel") else t("Para fechar, abra as Estatísticas do vídeo de novo"), Type.small, Fg.c.accent, Modifier.padding(top = 3.dp), lines = 2)
            }
        }
    }
}

/** O aviso curto, para quem o ligou: some sozinho. */
@Composable
fun StatsBadge(hub: Hub) {
    val conf by hub.store.config.collectAsState()
    FgTheme(conf) {
        val s by hub.nerd.now.collectAsState()
        Glass(corner = 40.dp) { Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(Ic.chart, 17.dp, Fg.c.accent, true); Txt(s.short().joinToString("  ·  "), Type.label, lines = 1) } }
    }
}

private val CORNERS = listOf("" to com.fglauncher.app.core.k("Automático"), "topright" to com.fglauncher.app.core.k("Em cima, à direita"), "topleft" to com.fglauncher.app.core.k("Em cima, à esquerda"), "bottomright" to com.fglauncher.app.core.k("Embaixo, à direita"), "bottomleft" to com.fglauncher.app.core.k("Embaixo, à esquerda"))

/** Os ajustes das estatísticas: o painel completo, o aviso curto, para que serve cada um, a licença opcional e o relatório. */
@Composable
fun StatsSheet(hub: Hub, close: () -> Unit) {
    val modals = LocalModals.current
    val conf = Fg.conf
    val access by hub.tv.access.collectAsState()
    val free = androidx.compose.runtime.remember(access, modals.stack.size) { hub.nerd.allowed }
    val open = hub.nerd.open
    Sheet(t("Estatísticas do vídeo"), t("Mostram se o que você vê é mesmo 4K e HDR, e se algum quadro se perde. Há duas formas, e cada uma se usa quando quiser."), width = 600.dp, glyph = Ic.chart) {
        // Em alemão ou com a letra maior, as cinco linhas passam da altura da TV: sem rolar, a última ficava cortada ao meio.
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
            Line(if (open) t("Fechar o painel completo") else t("Abrir o painel completo"), t("Todos os números, num quadro sobre o vídeo. Só abre quando você pede e fica até você fechar. Ponha \"Estatísticas do vídeo\" num botão do controle, e ele abre e fecha"), Ic.eye) { close(); hub.nerd.toggle() }
            Line(t("Aviso curto quando um vídeo começar"), if (free) t("Uma faixa com o essencial, que some sozinha em alguns segundos. Voltar dispensa") else t("Precisa da liberação abaixo"), Ic.bell, on = conf.statsBanner && free) { if (free) hub.store.edit { it.copy(statsBanner = !it.statsBanner) } else modals.open { c -> UnlockSheet(hub, c, stats = true) } }
            Line(t("Canto da tela"), t("Onde o painel e o aviso aparecem"), Ic.frame, value = CORNERS.first { it.first == conf.statsSpot || it.first.isEmpty() && CORNERS.none { x -> x.first == conf.statsSpot } }.let { t(it.second) }) { modals.pick(t("Canto da tela"), CORNERS.map { it.first to t(it.second) }, conf.statsSpot) { v -> hub.store.edit { it.copy(statsSpot = v) }; hub.nerd.moved() } }
            if (free) Line(t("Liberação completa"), t("Resolução, quadros, formato e som do vídeo já aparecem"), Ic.check) { hub.toast(t("Já está liberado, e a depuração pode ficar desligada")) }
            else Line(t("Ver também resolução, formato e som"), t("Opcional. Liga a depuração por um minuto, só para dar esta licença, e a desliga no fim"), Ic.lockOpen) { modals.open { c -> UnlockSheet(hub, c, stats = true) } }
            if (free) Line(t("Guardar um relatório"), t("Para quando um número parecer errado. Fica só na TV; baixe-o em \"Usar o celular\""), Ic.download) { close(); hub.toast(t("Lendo…")); hub.scope.launch { hub.toast(if (hub.nerd.report() != null) t("Relatório guardado junto das capturas") else t("Não deu para guardar o relatório")) } }
        }
    }
}
