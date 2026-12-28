package com.fglauncher.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Net
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.AddressQr
import com.fglauncher.app.ui.kit.Peek
import com.fglauncher.app.ui.kit.PeekBud
import com.fglauncher.app.ui.kit.Qr
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.ease
import kotlin.math.log10

/** O celular vira controle, teclado e porta de entrada de arquivos. Um código, nenhuma instalação. */
@Composable
fun PhoneSheet(hub: Hub, close: () -> Unit, section: String = "") {
    val address by hub.phone.address.collectAsState()
    val visit by hub.phone.lastVisit.collectAsState()
    val opened = remember { android.os.SystemClock.elapsedRealtime() }
    LaunchedEffect(Unit) { hub.phone.key; hub.phone.start() }
    DisposableEffect(Unit) { onDispose { } }
    Glass(Modifier.width(760.dp)) {
        Row(Modifier.padding(34.dp), Arrangement.spacedBy(36.dp), Alignment.CenterVertically) {
            Box(Modifier.size(248.dp), Alignment.Center) { if (address != null) AddressQr(address + section, 248.dp) else Busy() }
            Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp)) {
                Txt(t("Use o celular na TV"), Type.hero)
                Txt(t("Aponte a câmera do celular para o código. Abre uma página, sem instalar nada."), Type.text, Fg.c.muted)
                Spacer(Modifier.height(2.dp))
                PhoneReach(hub, address, visit > opened) {
                    listOf(Ic.keyboard to t("Digitar textos e senhas"), Ic.hand to t("Controlar a TV, também como trackpad"), Ic.image to t("Enviar fotos, vídeos e aplicativos"), Ic.camera to t("Cadastrar câmeras e listas"), Ic.headphones to t("Ouvir a TV no fone")).forEach { (g, s) -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Icon(g, 19.dp, Fg.c.accent); Txt(s, Type.label) } }
                }
                Spacer(Modifier.height(4.dp))
                if (address == null) Txt(t("A TV está sem rede. Conecte-a ao mesmo Wi-Fi do celular."), Type.small, Fg.c.danger)
                else if (visit > opened) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Ic.checkCircle, 20.dp, Fg.c.accent, true); Txt(t("Celular conectado"), Type.label, Fg.c.accent) }
                else Txt(if (Fg.conf.hideAddresses == 0 || Peek.on) address.orEmpty() else t("O endereço está escondido. O olho mostra."), Type.small, Fg.c.muted, lines = 2)
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) { Button(t("Fechar")) { close() }; PeekBud() }
            }
        }
    }
}

@Composable
fun SpeedSheet(hub: Hub, close: () -> Unit) {
    var run by remember { mutableIntStateOf(0) }
    var s by remember { mutableStateOf<Net.Speed?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(run) { s = null; failed = false; runCatching { hub.net.speedTest().collect { s = it } }.onFailure { if (it !is kotlinx.coroutines.CancellationException) failed = true } }
    val mbps = s?.mbps ?: 0.0
    val part = ease((log10(1 + mbps) / 3).toFloat().coerceIn(0f, 1f), 90f, 1f)
    val c = Fg.c
    Glass(Modifier.width(560.dp)) {
        Row(Modifier.padding(32.dp), Arrangement.spacedBy(30.dp), Alignment.CenterVertically) {
            Box(Modifier.size(200.dp), Alignment.Center) {
                Canvas(Modifier.size(200.dp)) {
                    val w = 14.dp.toPx()
                    val at = Offset(w / 2, w / 2); val sz = Size(size.width - w, size.height - w)
                    drawArc(c.line, 140f, 260f, false, at, sz, style = Stroke(w, cap = StrokeCap.Round))
                    if (part > 0.002f) drawArc(c.accent, 140f, 260f * part, false, at, sz, style = Stroke(w, cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) { Txt(if (mbps >= 100) "%.0f".format(mbps) else "%.1f".format(mbps), Type.hero.copy(fontSize = Type.hero.fontSize * 1.25f)); Txt("Mbps", Type.small, c.muted) }
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(9.dp)) {
                Txt(t("Internet da TV"), Type.title)
                s?.ping?.let { Txt(t("Resposta: {0} ms", it), Type.label, c.muted) }
                Txt(when {
                    failed -> t("O teste não conseguiu chegar à internet.")
                    s?.done != true -> t("Medindo por oito segundos…")
                    mbps >= 50 -> t("Sobra para 4K em várias telas ao mesmo tempo.")
                    mbps >= 25 -> t("Suficiente para assistir em 4K.")
                    mbps >= 8 -> t("Bom para Full HD. Em 4K pode parar para carregar.")
                    mbps >= 3 -> t("Dá para vídeo em HD. Aproxime a TV do roteador ou use cabo.")
                    else -> t("Muito baixa para vídeo. Aproxime a TV do roteador ou use cabo.")
                }, Type.text)
                Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(9.dp)) { Button(t("Fechar")) { close() }; if (failed || s?.done == true) Button(t("Medir de novo"), Ic.refresh) { run++ } }
            }
        }
    }
}

/**
 * O que a página faz e, se nenhum celular chegar em meio minuto, o que conferir. O código QR funciona pela rede da casa, sem servidor no caminho: quando ela
 * não deixa um aparelho falar com o outro, o celular só diz que a página não está disponível, e a pessoa fica sem saber por quê.
 */
@Composable
private fun PhoneReach(hub: Hub, address: String?, arrived: Boolean, content: @Composable () -> Unit) {
    var late by remember { mutableStateOf(false) }; var up by remember { mutableStateOf(true) }
    LaunchedEffect(address, arrived) { if (address == null || arrived) { late = false; return@LaunchedEffect }; kotlinx.coroutines.delay(1_200); up = hub.phone.check(); kotlinx.coroutines.delay(26_000); late = true }
    if (address != null && !up) { Txt(t("A página da TV não respondeu nem a ela mesma. Reinicie a TV e abra esta janela de novo."), Type.text, Fg.c.danger, lines = 3); return }
    if (!late) return content()
    val net by hub.net.now.collectAsState()
    Txt(t("Não abriu no celular?"), Type.heading)
    listOf(
        Ic.wifi to if (net.link == com.fglauncher.app.system.Link.WIFI && net.name != "Wi-Fi") t("A TV está na rede {0}. O celular precisa estar nela, e não na de visitas.", net.name) else t("O celular precisa estar na mesma rede da TV, e não na de visitas."),
        Ic.phone to t("No celular, desligue a VPN e os dados móveis e abra de novo."),
        Ic.shield to t("Alguns roteadores não deixam um aparelho falar com o outro. O ajuste costuma se chamar \"Isolamento\"."),
        Ic.sparkle to t("Outro jeito: ligue o ponto de acesso do celular e conecte a TV a ele. O código passa a funcionar sem o roteador."),
    ).forEach { (g, s) -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Icon(g, 18.dp, Fg.c.accent, modifier = Modifier.padding(top = 2.dp)); Txt(s, Type.small, lines = 3) } }
}

/** O celular vira trackpad: o código abre a página dele já nessa parte. */
@Composable
fun PadSheet(hub: Hub, close: () -> Unit) {
    val address by hub.phone.address.collectAsState()
    val on by hub.phone.pad.on.collectAsState()
    LaunchedEffect(Unit) { hub.phone.key; hub.phone.start() }
    LaunchedEffect(on) { if (on) { kotlinx.coroutines.delay(900); close() } }
    Glass(Modifier.width(760.dp)) {
        Row(Modifier.padding(34.dp), Arrangement.spacedBy(36.dp), Alignment.CenterVertically) {
            Box(Modifier.size(248.dp), Alignment.Center) { if (address != null) AddressQr("$address#trackpad", 248.dp) else Busy() }
            Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp)) {
                Txt(t("Celular como trackpad"), Type.hero)
                Txt(t("Aponte a câmera do celular ou do tablet para o código. Abre uma página, sem instalar nada."), Type.text, Fg.c.muted)
                Spacer(Modifier.height(2.dp))
                PhoneReach(hub, address, on) {
                    listOf(Ic.pointer to t("Um dedo move e clica"), Ic.sort to t("Dois dedos rolam e aproximam"), Ic.copy to t("Três dedos trocam de janela"), Ic.keyboard to t("O teclado do celular escreve na TV")).forEach { (g, s) -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Icon(g, 19.dp, Fg.c.accent); Txt(s, Type.label) } }
                }
                Spacer(Modifier.height(4.dp))
                if (address == null) Txt(t("A TV está sem rede. Conecte-a ao mesmo Wi-Fi do celular."), Type.small, Fg.c.danger)
                else if (on) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Ic.checkCircle, 20.dp, Fg.c.accent, true); Txt(t("Celular conectado"), Type.label, Fg.c.accent) }
                else Txt(if (com.fglauncher.app.system.HelperService.instance == null) t("Nas telas do launcher e no modo desktop, tudo funciona. Dentro de outros aplicativos, o ponteiro precisa do assistente do controle, nos ajustes.") else t("Funciona em qualquer tela da TV."), Type.small, Fg.c.muted, lines = 4)
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) { Button(t("Fechar")) { close() }; PeekBud() }
            }
        }
    }
}
