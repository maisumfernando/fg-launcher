package com.fglauncher.app.system

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.fglauncher.app.Hub
import com.fglauncher.app.core.t
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Um aparelho Bluetooth, como as telas o mostram. */
data class Gadget(val id: String, val name: String, val kind: Kind, val paired: Boolean, val connected: Boolean = false, val battery: Int = -1) {
    enum class Kind(val glyph: Glyph) { SOUND(Ic.headphones), GAME(Ic.game), KEYS(Ic.keyboard), PHONE(Ic.phone), OTHER(Ic.bluetooth) }
}

/**
 * Os aparelhos Bluetooth da TV: quais existem, por onde sai o som, e como conectar um ou trocar por outro sem sair do que está na tela.
 *
 * Do Android 11 em diante, só o próprio sistema pode mandar um fone já pareado se conectar. Nessas TVs, a tela de Bluetooth da TV abre por
 * cima do que está passando, e o assistente do controle dá nela os toques que a pessoa daria: acha o aparelho pelo nome, aperta Conectar e
 * sai. Se não achar, a tela fica aberta para a pessoa escolher.
 */
@SuppressLint("MissingPermission")
class Blue(private val hub: Hub) {
    private val app = hub.app
    private val adapter: BluetoothAdapter? by lazy { runCatching { app.getSystemService(BluetoothManager::class.java)?.adapter }.getOrNull() }
    private val audio by lazy { app.getSystemService(AudioManager::class.java) }
    private val list = MutableStateFlow<List<Gadget>>(emptyList())
    /** Os pareados, com os conectados na frente, e depois os que a busca achou por perto. */
    val all: StateFlow<List<Gadget>> = list
    private val out = MutableStateFlow<String?>(null)
    /** O fone ou a caixa Bluetooth por onde o som da TV sai agora. Nulo: o som sai pela TV ou por um cabo. */
    val sounding: StateFlow<String?> = out
    private val looking = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = looking
    private val joiningNow = MutableStateFlow<String?>(null)
    /** O aparelho que está sendo conectado agora. */
    val joining: StateFlow<String?> = joiningNow
    private val near = LinkedHashMap<String, BluetoothDevice>()
    /** Só nas fotos e nos testes: aparelhos de mentira, porque a TV emulada não tem nenhum. */
    internal var staged: List<Gadget>? = null
        set(v) { field = v; list.value = v.orEmpty(); out.value = v?.firstOrNull { it.connected && it.kind == Gadget.Kind.SOUND }?.name }

    val exists get() = adapter != null || staged != null
    val on get() = staged != null || runCatching { adapter?.isEnabled }.getOrNull() == true
    private fun has(p: String) = app.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    /** Ver e conectar os pareados. Até o Android 11, é livre. */
    val allowed get() = staged != null || Build.VERSION.SDK_INT < 31 || has(Manifest.permission.BLUETOOTH_CONNECT)
    /** Procurar aparelhos por perto. Até o Android 11, o sistema chama isso de localização. */
    val mayLook get() = staged != null || if (Build.VERSION.SDK_INT >= 31) allowed && has(Manifest.permission.BLUETOOTH_SCAN) else has(Manifest.permission.ACCESS_FINE_LOCATION)
    val licenses: Array<String> get() = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    /** O som mudou de saída: o bloco do painel mostra o nome certo sem perguntar toda hora. */
    fun listen() = runCatching {
        audio.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = where()
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = where()
        }, Handler(Looper.getMainLooper()))
    }.let { }

    private fun where() { if (staged == null) out.value = runCatching { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == 26 || it.type == 27 }?.let { it.productName?.toString()?.trim()?.ifEmpty { null } ?: "Bluetooth" } }.getOrNull() }

    // ---- A lista ----

    private var watchers = 0
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            @Suppress("DEPRECATION") val d = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
            when (i.action) {
                BluetoothDevice.ACTION_FOUND, BluetoothDevice.ACTION_NAME_CHANGED -> if (d != null && !nameOf(d).isNullOrBlank()) near[d.address] = d
                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> looking.value = true
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> looking.value = false
            }
            refresh()
        }
    }

    /** Uma tela com a lista está à mostra: ela acompanha cada mudança. */
    fun watch() {
        if (watchers++ > 0) return
        runCatching { app.registerReceiver(receiver, IntentFilter().apply { listOf(BluetoothDevice.ACTION_FOUND, BluetoothDevice.ACTION_NAME_CHANGED, BluetoothDevice.ACTION_BOND_STATE_CHANGED, BluetoothDevice.ACTION_ACL_CONNECTED, BluetoothDevice.ACTION_ACL_DISCONNECTED, BluetoothAdapter.ACTION_STATE_CHANGED, BluetoothAdapter.ACTION_DISCOVERY_STARTED, BluetoothAdapter.ACTION_DISCOVERY_FINISHED, "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED").forEach(::addAction) }) }
        where(); refresh()
    }

    fun unwatch() { if (--watchers > 0) return; watchers = 0; still(); near.clear(); runCatching { app.unregisterReceiver(receiver) } }

    private fun nameOf(d: BluetoothDevice) = runCatching { (if (Build.VERSION.SDK_INT >= 30) d.alias else null) ?: d.name }.getOrNull()
    private fun linked(d: BluetoothDevice) = runCatching { d.javaClass.getMethod("isConnected").invoke(d) as Boolean }.getOrDefault(false)
    private fun charge(d: BluetoothDevice) = runCatching { d.javaClass.getMethod("getBatteryLevel").invoke(d) as Int }.getOrDefault(-1)
    private fun kindOf(d: BluetoothDevice): Gadget.Kind = runCatching {
        val c = d.bluetoothClass
        when (c?.majorDeviceClass) {
            BluetoothClass.Device.Major.AUDIO_VIDEO -> Gadget.Kind.SOUND
            // Teclado e mouse vêm marcados nos dois bits altos da classe; o resto dos periféricos é controle de jogo ou da TV.
            BluetoothClass.Device.Major.PERIPHERAL -> if (c.deviceClass and 0xC0 != 0) Gadget.Kind.KEYS else Gadget.Kind.GAME
            BluetoothClass.Device.Major.PHONE -> Gadget.Kind.PHONE
            else -> Gadget.Kind.OTHER
        }
    }.getOrDefault(Gadget.Kind.OTHER)

    private var work: Job? = null
    fun refresh() {
        if (staged != null) return
        work?.cancel(); work = hub.scope.launch {
            delay(60)
            val now = withContext(Dispatchers.IO) {
                if (!allowed || !on) return@withContext emptyList()
                val mine = runCatching { adapter?.bondedDevices }.getOrNull().orEmpty().map { d -> linked(d).let { up -> Gadget(d.address, nameOf(d) ?: d.address, kindOf(d), true, up, if (up) charge(d) else -1) } }
                mine.sortedWith(compareBy({ !it.connected }, { it.kind != Gadget.Kind.SOUND }, { it.name.lowercase() })) + near.values.toList().filter { d -> mine.none { it.id == d.address } }.map { Gadget(it.address, nameOf(it) ?: it.address, kindOf(it), false) }
            }
            list.value = now
        }
    }

    /** A busca atrapalha o som de um fone em uso: só acontece quando a pessoa a pede, e para sozinha. */
    fun search() { if (staged == null && mayLook && on) { near.clear(); looking.value = runCatching { adapter?.startDiscovery() }.getOrNull() == true } }
    fun still() { runCatching { if (adapter?.isDiscovering == true) adapter?.cancelDiscovery() }; looking.value = false }

    // ---- Ligar o Bluetooth, conectar, desconectar, esquecer ----

    /** Até o Android 12, um aplicativo pode ligar o Bluetooth. Depois disso, só com a depuração ligada ou pela tela da TV. */
    suspend fun turnOn(): Boolean {
        @Suppress("DEPRECATION") val asked = Build.VERSION.SDK_INT < 33 && runCatching { adapter?.enable() }.getOrNull() == true || hub.tv.access.value.hasShell && hub.tv.sh("cmd bluetooth_manager enable") != null
        if (asked) for (i in 0 until 30) { if (on) { refresh(); return true }; delay(200) }
        return false
    }

    private fun device(g: Gadget): BluetoothDevice? = near[g.id] ?: runCatching { adapter?.getRemoteDevice(g.id) }.getOrNull()

    private suspend fun until(ms: Long, ok: () -> Boolean): Boolean { var left = ms; while (left > 0) { if (withContext(Dispatchers.IO) { ok() }) return true; delay(250); left -= 250 }; return false }

    /** Conecta [g], pareando antes se for novo. Verdadeiro quando ele ficou conectado. [leave] tira as janelas do launcher da frente da tela da TV. */
    fun join(g: Gadget, leave: () -> Unit = {}) = hub.scope.launch {
        if (joiningNow.value != null) return@launch
        joiningNow.value = g.id
        try {
            if (staged != null) { delay(1_200); staged = staged!!.map { it.copy(connected = it.id == g.id || it.connected && it.kind != g.kind, paired = it.paired || it.id == g.id) }; hub.toast(t("Conectado a {0}", g.name)); return@launch }
            still(); val d = device(g) ?: return@launch
            if (runCatching { d.bondState }.getOrNull() != BluetoothDevice.BOND_BONDED) {
                if (runCatching { d.createBond() }.getOrNull() != true || !until(45_000) { d.bondState == BluetoothDevice.BOND_BONDED }) { hub.toast(t("{0} não aceitou o pareamento. Ponha-o em modo de pareamento e tente de novo.", g.name)); return@launch }
                refresh()
                // Alguns aparelhos se conectam sozinhos assim que o pareamento acaba.
                if (until(5_000) { linked(d) }) { hub.toast(t("Conectado a {0}", g.name)); return@launch }
            }
            if (link(d, "connect") && until(9_000) { linked(d) }) { hub.toast(t("Conectado a {0}", g.name)); return@launch }
            leave(); byHand(g.name, CONNECT) { linked(d) }.let { ok -> hub.toast(if (ok) t("Conectado a {0}", g.name) else t("Escolha {0} nesta tela da TV", g.name)) }
        } finally { joiningNow.value = null; refresh() }
    }

    fun leave(g: Gadget, away: () -> Unit = {}) = hub.scope.launch {
        if (staged != null) { staged = staged!!.map { if (it.id == g.id) it.copy(connected = false) else it }; return@launch }
        val d = device(g) ?: return@launch
        if (link(d, "disconnect") && until(4_000) { !linked(d) }) { refresh(); return@launch }
        away(); if (!byHand(g.name, DISCONNECT) { !linked(d) }) hub.toast(t("Escolha {0} nesta tela da TV", g.name)); refresh()
    }

    fun forget(g: Gadget): Boolean { if (staged != null) { staged = staged!!.filter { it.id != g.id }; return true }; val d = device(g) ?: return false; return runCatching { d.javaClass.getMethod("removeBond").invoke(d) as Boolean }.getOrDefault(false).also { refresh() } }

    /** O pedido direto ao sistema, que até o Android 10 vale para qualquer aplicativo. */
    private suspend fun link(d: BluetoothDevice, what: String): Boolean {
        if (Build.VERSION.SDK_INT >= 31) return false
        var sent = false
        for (p in listOf(BluetoothProfile.A2DP, HID)) withTimeoutOrNull(2_500) {
            val proxy = suspendCancellableCoroutine<BluetoothProfile?> { c ->
                val asked = runCatching { adapter?.getProfileProxy(app, object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) { if (c.isActive) c.resume(proxy) }
                    override fun onServiceDisconnected(profile: Int) = Unit
                }, p) }.getOrNull() == true
                if (!asked) c.resume(null)
            } ?: return@withTimeoutOrNull
            if (runCatching { proxy.javaClass.getMethod(what, BluetoothDevice::class.java).invoke(proxy, d) as Boolean }.getOrDefault(false)) sent = true
            runCatching { adapter?.closeProfileProxy(p, proxy) }
        }
        return sent
    }

    // ---- A tela de Bluetooth da TV ----

    /** Abre a tela da TV por cima do que estiver passando. [fresh]: a de parear um aparelho novo. */
    fun room(fresh: Boolean): Boolean {
        val ways = (if (fresh) listOf(PAIR) + LISTS else LISTS + PAIR).map(::Intent)
        return ways.any { i -> runCatching { app.packageManager.resolveActivity(i, 0) }.getOrNull()?.activityInfo?.exported == true && hub.tv.open(i) } || hub.tv.openSettings()
    }

    /**
     * Dá os toques pela pessoa, e só a pedido dela: abre a tela, procura o nome do aparelho e, depois, a palavra que a própria TV usa para
     * [what]. Não lê nada além disso. Quando dá certo, sai da tela; quando não acha, deixa-a aberta.
     */
    private suspend fun byHand(name: String, what: Words, done: () -> Boolean): Boolean {
        room(fresh = false)
        val s = HelperService.instance ?: return until(1_500, done)
        val words = withContext(Dispatchers.IO) { words(what) }; var opened = false; var asked = false; val end = android.os.SystemClock.elapsedRealtime() + 16_000
        while (android.os.SystemClock.elapsedRealtime() < end && !asked) {
            delay(400)
            val roots = s.tvRoots(); if (roots.isEmpty()) continue
            val verb = roots.firstNotNullOfOrNull { find(it) { x -> words.any { w -> w.equals(x, true) } } }
            if (verb != null && (opened || roots.any { find(it) { x -> x.equals(name, true) } != null })) { asked = press(verb); continue }
            if (!opened) roots.firstNotNullOfOrNull { find(it) { x -> x.equals(name, true) } }?.let { opened = press(it); delay(500) }
        }
        Log.i("FG", "bluetooth pela tela da TV: abriu $opened, pediu $asked")
        if (!asked) return false
        // Para desconectar, algumas TVs perguntam de novo.
        if (what === DISCONNECT) { delay(700); val yes = withContext(Dispatchers.IO) { words(YES) }; s.tvRoots().firstNotNullOfOrNull { r -> find(r) { x -> yes.any { it.equals(x, true) } } }?.let(::press) }
        val ok = until(12_000, done)
        if (ok) for (i in 0 until 4) { if (s.tvRoots().isEmpty()) break; s.back(); delay(450) }
        return ok
    }

    private fun find(root: AccessibilityNodeInfo, ok: (String) -> Boolean): AccessibilityNodeInfo? {
        val line = ArrayDeque(listOf(root)); var seen = 0
        while (line.isNotEmpty() && seen++ < 400) { val n = line.removeFirst(); if (n.isVisibleToUser && listOf(n.text, n.contentDescription).any { it != null && ok(it.toString().trim()) }) return n; for (i in 0 until n.childCount) n.getChild(i)?.let(line::add) }
        return null
    }

    private fun press(n: AccessibilityNodeInfo): Boolean { var at: AccessibilityNodeInfo? = n; var up = 0; while (at != null && up++ < 6) { if (at.isClickable) { at.performAction(AccessibilityNodeInfo.ACTION_FOCUS); return at.performAction(AccessibilityNodeInfo.ACTION_CLICK) }; at = at.parent }; return false }

    private class Words(val names: Regex, val usual: List<String>)

    /** A palavra no idioma da TV, tirada dos textos do próprio aplicativo de ajustes dela, e as mais comuns como garantia. */
    private fun words(w: Words): Set<String> = w.usual.toMutableSet().also { all ->
        for (pkg in Original.settings(hub)) runCatching {
            val r = app.packageManager.getResourcesForApplication(pkg)
            for (n in NAMES) if (w.names.matches(n)) r.getIdentifier(n, "string", pkg).takeIf { it != 0 }?.let { all += r.getString(it).trim() }
        }
    }

    companion object {
        private const val HID = 4
        private const val PAIR = "com.google.android.intent.action.CONNECT_INPUT"
        private val LISTS = listOf("com.android.tv.settings.CONNECTED_DEVICES", "com.google.android.tv.settings.CONNECTED_DEVICES", Settings.ACTION_BLUETOOTH_SETTINGS)
        private val NAMES = listOf("bluetooth_connect", "accessory_connect", "connected_devices_connect", "bluetooth_device_context_connect", "bluetooth_menu_connect", "bluetooth_disconnect", "accessory_disconnect", "connected_devices_disconnect", "bluetooth_device_context_disconnect", "settings_continue", "settings_ok", "bluetooth_disconnect_confirm", "yes")
        private val CONNECT = Words(Regex("(?!.*dis).*connect"), listOf("Connect", "Conectar", "Ligar", "Verbinden", "Se connecter", "Connecter", "Connetti", "Collega", "Подключить", "Подключиться", "Bağlan", "Hubungkan", "Sambungkan", "कनेक्ट करें", "接続", "接続する", "连接", "連線", "اتصال", "ربط"))
        private val DISCONNECT = Words(Regex(".*disconnect"), listOf("Disconnect", "Desconectar", "Desligar", "Trennen", "Verbindung trennen", "Déconnecter", "Se déconnecter", "Disconnetti", "Scollega", "Отключить", "Отключиться", "Bağlantıyı kes", "Putuskan koneksi", "डिसकनेक्ट करें", "接続を解除", "切断", "断开连接", "取消连接", "قطع الاتصال", "إلغاء الربط"))
        private val YES = Words(Regex("settings_continue|settings_ok|bluetooth_disconnect_confirm|yes"), listOf("OK", "Yes", "Sim", "Sí", "Ja", "Oui", "Sì", "Да", "Evet", "Ya", "हां", "हाँ", "はい", "是", "确定", "نعم"))
    }
}
