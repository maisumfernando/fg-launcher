package com.fglauncher.app.ui.settings

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fglauncher.app.BuildConfig
import com.fglauncher.app.Hub
import com.fglauncher.app.core.LearnedOption
import com.fglauncher.app.core.LearnedSetting
import com.fglauncher.app.core.Pix
import com.fglauncher.app.core.t
import com.fglauncher.app.system.DebugShell
import com.fglauncher.app.system.Learner
import com.fglauncher.app.system.Net
import com.fglauncher.app.system.Permissions
import com.fglauncher.app.system.Space
import com.fglauncher.app.system.Tv
import com.fglauncher.app.system.WifiSpot
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Chip
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Meter
import com.fglauncher.app.ui.kit.Qr
import com.fglauncher.app.ui.kit.Sheet
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.lane
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.kit.Typing
import com.fglauncher.app.ui.kit.type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

// ---- Apoio ao canal ----

/** O cartão de "Sobre e apoiar". Diz para que serve, mostra o código e não insiste. */
@Composable
fun SupportCard(hub: Hub) = Glass(Modifier.fillMaxWidth().padding(bottom = 14.dp), corner = 24.dp, strong = false) { SupportContent(false) }

@Composable
fun SupportSheet(hub: Hub, close: () -> Unit) = Glass(Modifier.width(760.dp)) { Column { SupportContent(true); Row(Modifier.padding(start = 30.dp, bottom = 26.dp)) { Button(t("Fechar")) { close() } } } }

@Composable
private fun SupportContent(big: Boolean) {
    var cents by remember { mutableStateOf<Int?>(null) }
    Row(Modifier.padding(if (big) 30.dp else 20.dp), Arrangement.spacedBy(if (big) 32.dp else 22.dp), Alignment.CenterVertically) {
        Qr(Pix.payload(cents), if (big) 232.dp else 168.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(9.dp)) {
            Txt(t("Este launcher é de graça"), if (big) Type.hero else Type.title)
            Txt(t("Se ele deixou a sua TV melhor, você pode apoiar o canal Fernando Godinho com um Pix. Qualquer valor ajuda a manter o projeto e os tutoriais, e nada muda se você preferir não doar."), Type.text, Fg.c.muted)
            Row(Modifier.padding(vertical = 3.dp).lane(), Arrangement.spacedBy(8.dp)) { listOf(null to t("Você escolhe"), 500 to "R$ 5", 1000 to "R$ 10", 2500 to "R$ 25").forEach { (v, l) -> Chip(l, cents == v) { cents = v } } }
            Txt(t("Chave Pix"), Type.small, Fg.c.muted)
            Txt(Pix.KEY, Type.heading, Fg.c.accent)
        }
    }
}

// ---- Permissões ----

@Composable
fun PermissionsSheet(hub: Hub, close: () -> Unit) {
    val modals = LocalModals.current
    val access by hub.tv.access.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { hub.tv.refresh(); tick++ }
    val list = remember(access, tick) { Permissions.list(hub) }
    Tall(t("Permissões do launcher"), t("Cada uma pode ser retirada quando quiser, nos ajustes da TV."), width = 640, foot = { Button(t("Fechar"), primary = true) { close() } }) {
        items(list, key = { it.id }) { p -> Line(t(p.title), t(p.why), p.glyph, on = p.granted) { if (p.blocked && !p.granted) modals.open { done -> RestrictedSheet(hub, done) } else p.ask() } }
    }
}

/** O Android desliga sozinho a chave do assistente em aplicativos instalados por arquivo. Explica por quê e mostra os dois caminhos. */
@Composable
fun RestrictedSheet(hub: Hub, close: () -> Unit) {
    val modals = LocalModals.current
    val access by hub.tv.access.collectAsState()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { hub.tv.refresh() }
    LaunchedEffect(access.helper) { if (access.helper) close() }
    Sheet(t("Nesta TV, a chave se desliga sozinha"), t("Desde o Android 13, um aplicativo instalado por arquivo precisa de uma autorização a mais para ouvir o controle e ler notificações. Sem ela, você liga a chave e o Android a desliga em seguida. É uma proteção da TV contra aplicativos falsos."), width = 640.dp, glyph = Ic.shield) {
        Line(t("Liberar tudo de uma vez"), t("O caminho mais certo. Eu mostro cada passo"), Ic.lightning) { modals.open { done -> com.fglauncher.app.ui.UnlockSheet(hub, done) } }
        Line(t("Abrir as informações do aplicativo"), t("Algumas TVs têm ali a opção \"Permitir configurações restritas\". Se ela não aparecer, use a opção acima"), Ic.info) { hub.tv.openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, hub.tv.me) }
        Line(t("Já autorizei, ligar a chave"), glyph = Ic.house) { hub.tv.askedHelper = true; hub.tv.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        Line(t("Fechar"), glyph = Ic.x) { close() }
    }
}

// ---- Rede ----

@Composable
fun WifiSheet(hub: Hub, close: () -> Unit) {
    val modals = LocalModals.current
    val net by hub.net.now.collectAsState()
    var spots by remember { mutableStateOf<List<WifiSpot>?>(null) }
    LaunchedEffect(Unit) { while (true) { hub.net.scan()?.let { spots = it }; delay(12_000) } }
    fun join(s: WifiSpot, pass: String) = hub.scope.launch { hub.toast(t("Conectando a {0}…", s.name)); hub.toast(if (hub.net.join(s, pass)) t("Conectada a {0}", s.name) else t("Não conectou. Confira a senha.")) }
    Tall(t("Redes Wi-Fi"), foot = { Button(t("Fechar"), primary = true) { close() } }) {
        if (spots == null) item { Box(Modifier.fillMaxWidth().padding(50.dp), Alignment.Center) { Busy() } }
        items(spots.orEmpty(), key = { it.name }) { s ->
            Line(s.name, if (s.name == net.name) t("Conectada") else if (s.saved != null) t("Salva") else null, Ic.wifi, end = { heat -> if (s.secure) Icon(Ic.lock, 15.dp, Fg.c.muted, heat = heat, hot = Fg.c.onAccent); Txt("▂▄▆█".take(s.level.coerceAtLeast(1)), Type.small, heat = heat, hot = Fg.c.onAccent) }, onLong = { s.saved?.let { id -> modals.pick<Int>(s.name, listOf(1 to t("Esquecer esta rede")), null) { hub.scope.launch { hub.net.forget(id) } } } }) {
                if (!s.secure || s.saved != null) join(s, "") else modals.type(t("Senha de {0}", s.name), kind = Typing.SECRET, action = t("Conectar")) { join(s, it) }
            }
        }
    }
}

@Composable
fun DnsSheet(hub: Hub, close: () -> Unit, refresh: () -> Unit) {
    val modals = LocalModals.current
    val now = hub.net.privateDns()
    val secure = hub.tv.access.collectAsState().value.let { it.secure || it.hasShell }
    val can = android.os.Build.VERSION.SDK_INT >= 28
    fun use(host: String?, label: String) = hub.scope.launch {
        if (hub.net.setPrivateDns(host)) { hub.toast(t("DNS: {0}", label)); refresh(); close() }
        else modals.open { c2 ->
            // Sem a licença especial, o caminho manual em três passos, com o endereço à vista para copiar.
            Sheet(t("Falta um passo na TV"), t("O Android só deixa o próprio menu da TV trocar o DNS privado. Entre em Rede, DNS particular, escolha \"Nome do host\" e digite:"), glyph = Ic.shield) { Txt(host ?: t("Automático"), Type.title, Fg.c.accent, Modifier.padding(bottom = 12.dp)); Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) { Button(t("Abrir os ajustes de rede"), primary = true) { c2(); hub.tv.openSettings(Settings.ACTION_WIRELESS_SETTINGS) }; Button(t("Fechar")) { c2() } } }
        }
    }
    Tall(t("DNS privado"), if (!can) t("Precisa de Android 9 ou mais novo.") else if (secure) t("Vale para a TV inteira. Se um site parar de abrir, volte para Automático.") else t("Escolha um filtro. O launcher mostra onde colar o endereço."), foot = { Button(t("Fechar"), primary = true) { close() } }) {
        item { Line(t("Automático"), t("O DNS do seu provedor, sem filtro"), Ic.globe, on = now == "auto" || now == "off") { use(null, t("Automático")) } }
        items(Net.presets) { p -> Line(p.label, t(p.note), Ic.shield, on = now == p.host) { use(p.host, p.label) } }
        item { Line(t("Outro endereço"), glyph = Ic.pencil) { modals.type(t("Endereço do DNS"), hint = "dns.exemplo.com") { if ('.' in it) use(it, it) } } }
    }
}

// ---- Bluetooth ----

@SuppressLint("MissingPermission")
@Composable
fun BluetoothSheet(hub: Hub, close: () -> Unit) {
    val adapter = remember { hub.app.getSystemService(BluetoothManager::class.java)?.adapter }
    val permission = Permissions.list(hub).first { it.id == "bluetooth" }
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val found = remember { mutableStateListOf<BluetoothDevice>() }
    val modals = LocalModals.current
    DisposableEffect(tick, permission.granted) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                @Suppress("DEPRECATION")
                val d = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                when (i.action) { BluetoothDevice.ACTION_FOUND -> if (d != null && runCatching { d.name }.getOrNull() != null && found.none { it.address == d.address }) found += d; else -> tick++ }
            }
        }
        if (permission.granted && adapter != null) {
            hub.app.registerReceiver(receiver, IntentFilter().apply { addAction(BluetoothDevice.ACTION_FOUND); addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED); addAction(BluetoothDevice.ACTION_ACL_CONNECTED); addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED) })
            runCatching { adapter.startDiscovery() }
        }
        onDispose { runCatching { adapter?.cancelDiscovery() }; runCatching { hub.app.unregisterReceiver(receiver) } }
    }
    val bonded = remember(tick, permission.granted) { if (permission.granted) runCatching { adapter?.bondedDevices?.toList() }.getOrNull().orEmpty() else emptyList() }
    Tall(t("Bluetooth"), when { adapter == null -> t("Esta TV não tem Bluetooth."); !permission.granted -> t("Libere \"Dispositivos por perto\" para procurar aqui dentro."); !adapter.isEnabled -> t("O Bluetooth está desligado."); else -> t("Ponha o fone ou controle em modo de pareamento e espere ele aparecer.") }, foot = {
        if (!permission.granted) Button(t("Liberar"), primary = true) { permission.ask() }
        Button(t("Ajustes originais")) { hub.tv.open(Intent("com.google.android.intent.action.CONNECT_INPUT")) || hub.tv.openSettings(Settings.ACTION_BLUETOOTH_SETTINGS) }
        Button(t("Fechar")) { close() }
    }) {
        items(bonded, key = { "b" + it.address }) { d ->
            val connected = remember(tick) { runCatching { d.javaClass.getMethod("isConnected").invoke(d) as Boolean }.getOrDefault(false) }
            val battery = remember(tick) { runCatching { d.javaClass.getMethod("getBatteryLevel").invoke(d) as Int }.getOrDefault(-1) }
            Line(d.name ?: d.address, listOfNotNull(if (connected) t("Conectado") else t("Pareado"), if (battery in 0..100) t("Bateria {0}%", battery) else null).joinToString(". "), glyphOf(d), on = connected) {
                modals.pick<String>(d.name ?: d.address, listOf("forget" to t("Esquecer este dispositivo")), null) { runCatching { d.javaClass.getMethod("removeBond").invoke(d) }.onFailure { hub.tv.openSettings(Settings.ACTION_BLUETOOTH_SETTINGS) }; tick++ }
            }
        }
        items(found.filter { f -> bonded.none { it.address == f.address } }, key = { "f" + it.address }) { d -> Line(d.name ?: d.address, t("Toque para parear"), glyphOf(d)) { hub.toast(t("Pareando com {0}…", d.name ?: "")); runCatching { adapter?.cancelDiscovery(); d.createBond() } } }
        if (permission.granted && adapter?.isEnabled == true) item { Row(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Busy(24.dp); Txt(t("Procurando…"), Type.label, Fg.c.muted) } }
    }
}

@SuppressLint("MissingPermission")
private fun glyphOf(d: BluetoothDevice): Glyph = when (runCatching { d.bluetoothClass?.majorDeviceClass }.getOrNull()) { BluetoothClass.Device.Major.AUDIO_VIDEO -> Ic.headphones; BluetoothClass.Device.Major.PERIPHERAL -> Ic.game; BluetoothClass.Device.Major.PHONE -> Ic.phone; else -> Ic.bluetooth }

// ---- Aprender um ajuste ----

@Composable
fun LearnSheet(hub: Hub, close: () -> Unit) {
    val modals = LocalModals.current
    var step by remember { mutableIntStateOf(0) }
    var changes by remember { mutableStateOf<List<Learner.Change>>(emptyList()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (step == 1) { step = 2; hub.scope.launch { delay(700); changes = Learner.finish(hub); step = 3 } } }
    Sheet(t("Aprender um ajuste da TV"), when (step) {
        0 -> t("1. Toque em Começar: abro os ajustes originais.\n2. Mude só o que você quer ter aqui. Exemplo: modo de imagem, de Padrão para Filme.\n3. Aperte Início para voltar. O launcher descobre o que mudou.")
        3 -> if (changes.isEmpty()) t("Esta TV guarda esse ajuste num lugar que os aplicativos não enxergam. Para ele, use o atalho para o menu original.") else t("Qual destes você mudou? Os mais prováveis vêm primeiro.")
        else -> t("Comparando…")
    }, width = 580.dp, glyph = Ic.graduation) {
        when (step) {
            0 -> Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) { Button(t("Começar"), primary = true) { hub.scope.launch { Learner.begin(hub); step = 1; hub.tv.openSettings() } }; Button(t("Cancelar")) { close() } }
            3 -> if (changes.isEmpty()) Button(t("Entendi")) { close() } else changes.take(6).forEach { c -> Line(c.key.replace('_', ' '), t("De {0} para {1}", c.before.ifEmpty { "-" }.take(20), c.after.take(20)), Ic.faders) {
                close()
                modals.type(t("Que nome dar a ele?"), hint = t("Exemplo: Modo de imagem")) { name ->
                    modals.type(t("Como se chama a opção que você escolheu agora?"), hint = t("Exemplo: Filme")) { after ->
                        modals.type(t("E a que estava antes?"), hint = t("Exemplo: Padrão")) { before ->
                            hub.store.edit { it.copy(learned = it.learned + LearnedSetting(UUID.randomUUID().toString().take(8), name.ifBlank { c.key }, c.space.id, c.key, listOf(LearnedOption(before.ifBlank { c.before }, c.before), LearnedOption(after.ifBlank { c.after }, c.after)))) }
                            hub.toast(t("Aprendido. Já está em Imagem e som e pode ir para um botão."))
                        }
                    }
                }
            } }
            else -> Busy()
        }
    }
}

@Composable
fun LearnedSheet(hub: Hub, l: LearnedSetting, close: () -> Unit) {
    val modals = LocalModals.current
    val now = hub.tv.read(Space.entries.first { it.id == l.space }, l.key)
    Sheet(l.title, glyph = Ic.faders) {
        l.options.forEach { o -> Line(o.label, on = o.value == now) { hub.scope.launch { Learner.apply(hub, l, o) }; close() } }
        Line(t("Guardar o valor atual como nova opção"), t("Mude no menu original e volte aqui"), Ic.plus) { if (now != null && l.options.none { it.value == now }) { close(); modals.type(t("Nome desta opção")) { n -> hub.store.edit { c -> c.copy(learned = c.learned.map { if (it.id == l.id) it.copy(options = it.options + LearnedOption(n.ifBlank { now }, now)) else it }) } } } else hub.toast(t("O valor atual já está na lista")) }
        Line(t("Esquecer este ajuste"), glyph = Ic.trash) { hub.store.edit { c -> c.copy(learned = c.learned.filterNot { it.id == l.id }) }; close() }
    }
}

// ---- Tempo de tela ----

@Composable
fun ScreenTime(hub: Hub, close: () -> Unit) {
    var days by remember { mutableIntStateOf(1) }
    val list by produceState(emptyList<Pair<String, Int>>(), days) { value = hub.apps.screenTime(days) }
    val top = list.maxOfOrNull { it.second } ?: 1
    fun h(m: Int) = if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
    Tall(t("Tempo de tela"), t("Total: {0}", h(list.sumOf { it.second })), foot = { Chip(t("Hoje"), days == 1) { days = 1 }; Chip(t("7 dias"), days == 7) { days = 7 }; Chip(t("30 dias"), days == 30) { days = 30 }; Button(t("Fechar")) { close() } }) {
        itemsIndexed(list, key = { _, p -> p.first }) { _, (pkg, m) -> Line(hub.apps.labelOf(pkg), glyph = Ic.apps, end = { heat -> Meter(m.toFloat() / top, Modifier.width(150.dp), Fg.c.second); Txt(h(m), Type.label, modifier = Modifier.width(96.dp), heat = heat, hot = Fg.c.onAccent) }) { } }
    }
}

// ---- Rede ----

@Composable
fun NetDetails(hub: Hub, close: () -> Unit) {
    val n by hub.net.now.collectAsState()
    val c = Fg.conf.hideAddresses
    Sheet(n.label.ifEmpty { t("Sem internet") }, listOf("IP: ${n.ip}", t("Roteador: {0}", n.gateway), "DNS: ${n.dns.joinToString(", ")}").joinToString("\n") { com.fglauncher.app.ui.kit.veil(it, c) } + "\n" + t("Velocidade do enlace: {0} Mbps", n.mbps), glyph = Ic.wifi) {
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) { Button(t("Entendi"), primary = true) { close() }; com.fglauncher.app.ui.kit.PeekBud() }
    }
}

// ---- Notificações do celular ----

@Composable
fun PhoneNotices(hub: Hub, close: () -> Unit) {
    val on = Fg.conf.phoneNotices
    val address by hub.phone.address.collectAsState()
    LaunchedEffect(Unit) { hub.phone.key; hub.phone.start() }
    Glass(Modifier.width(760.dp)) {
        Row(Modifier.padding(30.dp), Arrangement.spacedBy(30.dp), Alignment.CenterVertically) {
            Box(Modifier.size(220.dp), Alignment.Center) { if (address != null) com.fglauncher.app.ui.kit.AddressQr("https://maisumfernando.github.io/fg-launcher/ponte.html#" + address!!.removePrefix("http://"), 220.dp) else Busy() }
            Column(Modifier.weight(1f), Arrangement.spacedBy(9.dp)) {
                Txt(t("Avisos do celular na TV"), Type.title)
                Txt(t("O Android não deixa uma página ler notificações, por isso é preciso um aplicativo pequeno no celular: o FG Ponte, também gratuito.\n\n1. Leia o código com a câmera do celular.\n2. Instale o FG Ponte e volte à página.\n3. Toque em Conectar e permita o acesso às notificações."), Type.text, Fg.c.muted)
                Txt(t("Funciona em celulares Android. O iPhone não permite."), Type.small, Fg.c.muted)
                Line(t("Receber avisos do celular"), glyph = Ic.bell, on = on) { hub.store.edit { it.copy(phoneNotices = !it.phoneNotices) } }
                Button(t("Fechar")) { close() }
            }
        }
    }
}

// ---- Conexão avançada ----

/** Com a conexão aberta, mostra que está ligada e deixa desligar. Sem ela, é o passo a passo. */
@Composable
fun AdvancedSheet(hub: Hub, close: () -> Unit) = com.fglauncher.app.ui.UnlockSheet(hub, close, connect = true)

/** A fluidez medida nesta TV, com as telas do launcher passando sozinhas. Os números ficam à vista para uma foto. */
@Composable
fun PaceSheet(hub: Hub, close: () -> Unit) {
    val c = Fg.c
    val r = remember { com.fglauncher.app.system.Rhythm.last }
    fun go() { val a = com.fglauncher.app.MainActivity.current ?: return; close(); com.fglauncher.app.system.Rhythm.walk(a, hub) { hub.events.tryEmit(com.fglauncher.app.UiEvent.Show { shut -> PaceSheet(hub, shut) }) } }
    Glass(Modifier.width(720.dp)) {
        Column(Modifier.padding(30.dp), Arrangement.spacedBy(9.dp)) {
            Txt(t("Fluidez nesta TV"), Type.title)
            if (r == null) Txt(t("O launcher passeia sozinho pelas telas por uns quarenta segundos, como se alguém usasse o controle, e conta os quadros que se perdem. Não aperte nada enquanto isso: qualquer tecla encerra."), Type.text, c.muted)
            else {
                Txt(when {
                    r.stopped -> t("A medida foi interrompida. Estas são as partes que deu tempo de ver.")
                    r.missing < 1.5f -> t("Muito fluida: quase nenhum quadro se perdeu.")
                    r.missing < 5f -> t("Fluida, com um ou outro quadro perdido.")
                    r.missing < 12f -> t("Com pequenos engasgos.")
                    else -> t("Engasgando: a TV não está dando conta.")
                }, Type.label)
                // Três colunas, e não várias linhas: assim os números ficam um embaixo do outro em qualquer idioma.
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).background(c.raised.copy(alpha = 0.45f), RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(18.dp)) {
                    val line = Modifier.height(25.dp)
                    Column(Modifier.weight(1f)) { r.parts.forEach { p -> Box(line, Alignment.CenterStart) { Txt(t(p.name), Type.text, c.muted, lines = 1) } } }
                    Column { r.parts.forEach { p -> Box(line, Alignment.CenterStart) { Txt(t("{0} de {1} quadros por segundo", p.rate, r.hz), Type.label, lines = 1) } } }
                    Column(horizontalAlignment = Alignment.End) { r.parts.forEach { p -> Box(line, Alignment.CenterEnd) { Txt(t("maior espera: {0} ms", p.worst), Type.small, c.muted, lines = 1) } } }
                }
                Txt(t("Quadros perdidos: {0}%. Interface desenhada em {1} pontos de largura, numa tela de {2}.", com.fglauncher.app.core.tenth(r.missing), r.width, r.screen), Type.small, c.muted)
                if (r.eased) Txt(t("Por causa disso, a nitidez da interface passou para 1920 x 1080. Meça de novo para comparar."), Type.small)
                Txt(r.facts, Type.small, c.muted)
            }
            Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp)) { Button(if (r == null) t("Medir agora") else t("Medir de novo"), Ic.gauge, primary = true) { go() }; Button(t("Fechar")) { close() } }
        }
    }
}
