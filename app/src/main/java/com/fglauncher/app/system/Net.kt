package com.fglauncher.app.system

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.net.Inet4Address

enum class Link { NONE, WIFI, CABLE, OTHER }

data class NetState(val link: Link = Link.NONE, val online: Boolean = false, val name: String = "", val ip: String = "", val gateway: String = "", val dns: List<String> = emptyList(), val privateDns: String? = null, val level: Int = 0, val mbps: Int = 0) {
    /** O nome da rede ou, no cabo, a palavra no idioma escolhido. */
    val label: String get() = if (link == Link.WIFI) name else t(name)
}

data class WifiSpot(val name: String, val level: Int, val secure: Boolean, val saved: Int? = null, val wpa3: Boolean = false)

data class DnsPreset(val label: String, val host: String, val note: String)

class Net(private val app: Context, private val tv: Tv) {
    private val manager = app.getSystemService(ConnectivityManager::class.java)
    @Suppress("DEPRECATION")
    private val wifi = app.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val state = MutableStateFlow(NetState())
    val now: StateFlow<NetState> = state

    init {
        runCatching {
            manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, c: NetworkCapabilities) = publish(c, manager.getLinkProperties(network))
                override fun onLinkPropertiesChanged(network: Network, p: LinkProperties) = publish(manager.getNetworkCapabilities(network), p)
                override fun onLost(network: Network) { state.value = NetState() }
            })
        }
    }

    @Suppress("DEPRECATION")
    private fun publish(c: NetworkCapabilities?, p: LinkProperties?) {
        val link = when {
            c == null -> Link.NONE
            c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Link.WIFI
            c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Link.CABLE
            else -> Link.OTHER
        }
        val info = if (link == Link.WIFI) runCatching { wifi?.connectionInfo }.getOrNull() else null
        val name = info?.ssid?.trim('"')?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
        state.value = NetState(
            link = link,
            online = c?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
            name = name ?: when (link) { Link.WIFI -> "Wi-Fi"; Link.CABLE -> k("Cabo de rede"); Link.OTHER -> k("Conectada"); Link.NONE -> "" },
            ip = home(c, p),
            gateway = p?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress.orEmpty(),
            dns = p?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty(),
            privateDns = if (android.os.Build.VERSION.SDK_INT >= 28 && p?.isPrivateDnsActive == true) p.privateDnsServerName ?: t("automático") else null,
            level = info?.let { levelOf(it.rssi) } ?: 4,
            mbps = info?.linkSpeed ?: ((c?.linkDownstreamBandwidthKbps ?: 0) / 1000),
        )
    }

    /**
     * O endereço da TV na rede da casa, que é o que o celular alcança. Com uma VPN ligada na TV, o endereço da rede em uso é o de dentro da VPN, e o
     * código QR levava o celular a um lugar que não existe para ele.
     */
    private fun home(c: NetworkCapabilities?, p: LinkProperties?): String {
        fun of(x: LinkProperties?) = x?.linkAddresses?.map { it.address }?.filterIsInstance<Inet4Address>()?.filter { !it.isLoopbackAddress && !it.isLinkLocalAddress }?.let { l -> l.firstOrNull { it.isSiteLocalAddress } ?: l.firstOrNull() }?.hostAddress.orEmpty()
        val vpn = c?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        if (!vpn) of(p).let { if (it.isNotEmpty()) return it }
        @Suppress("DEPRECATION")
        val lan = runCatching { manager.allNetworks.toList() }.getOrDefault(emptyList()).mapNotNull { n -> manager.getNetworkCapabilities(n)?.takeIf { !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && (it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) }?.let { of(manager.getLinkProperties(n)) } }
        return lan.firstOrNull { it.isNotEmpty() } ?: of(p)
    }

    // ---- Wi-Fi, pela depuração local ----

    suspend fun setWifi(on: Boolean) = tv.sh("cmd wifi set-wifi-enabled ${if (on) "enabled" else "disabled"}") != null

    suspend fun scan(): List<WifiSpot>? {
        tv.sh("cmd wifi start-scan") ?: return null
        delay(2_500)
        val saved = tv.sh("cmd wifi list-networks").orEmpty()
        val found = tv.sh("cmd wifi list-scan-results") ?: return null
        return parseScan(found, parseSaved(saved))
    }

    suspend fun join(spot: WifiSpot, password: String): Boolean {
        val kind = when { !spot.secure -> "open"; spot.wpa3 -> "wpa3"; else -> "wpa2" }
        val out = tv.sh("cmd wifi connect-network ${Tv.quote(spot.name)} $kind ${if (spot.secure) Tv.quote(password) else ""}") ?: return false
        repeat(20) {
            delay(700)
            val status = tv.sh("cmd wifi status").orEmpty()
            if ("\"${spot.name}\"" in status && "COMPLETED" in status) return true
        }
        return "initiated" in out && state.value.online
    }

    suspend fun forget(id: Int) = tv.sh("cmd wifi forget-network $id") != null

    // ---- DNS privado ----

    suspend fun setPrivateDns(host: String?): Boolean {
        if (host.isNullOrBlank()) return tv.write(Space.GLOBAL, "private_dns_mode", if (host == null) "opportunistic" else "off")
        return tv.write(Space.GLOBAL, "private_dns_specifier", host) && tv.write(Space.GLOBAL, "private_dns_mode", "hostname")
    }

    fun privateDns(): String = when (tv.read(Space.GLOBAL, "private_dns_mode")) {
        "hostname" -> tv.read(Space.GLOBAL, "private_dns_specifier").orEmpty()
        "off" -> "off"
        else -> "auto"
    }

    // ---- Teste de velocidade ----

    data class Speed(val mbps: Double, val progress: Float, val ping: Int?, val done: Boolean = false)

    /** Baixa de um servidor da Cloudflare por até oito segundos e mede o que de fato chegou. */
    fun speedTest(): Flow<Speed> = flow {
        val ping = runCatching {
            (1..4).minOf { val t = System.nanoTime(); Http.text("https://speed.cloudflare.com/__down?bytes=0"); ((System.nanoTime() - t) / 1_000_000).toInt() }
        }.getOrNull()
        emit(Speed(0.0, 0f, ping))
        val start = System.nanoTime()
        var total = 0L
        var last = start
        val limit = 8_000_000_000L
        val buffer = ByteArray(128 * 1024)
        while (System.nanoTime() - start < limit) {
            val c = Http.open("https://speed.cloudflare.com/__down?bytes=50000000", emptyMap())
            try {
                c.inputStream.use { input ->
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        val now = System.nanoTime()
                        if (now - last > 90_000_000) {
                            last = now
                            emit(Speed(total * 8.0 / ((now - start) / 1000.0), ((now - start).toFloat() / limit).coerceAtMost(1f), ping))
                        }
                        if (now - start > limit) break
                    }
                }
            } finally {
                c.disconnect()
            }
        }
        emit(Speed(total * 8.0 / ((System.nanoTime() - start) / 1000.0), 1f, ping, done = true))
    }.flowOn(Dispatchers.IO)

    companion object {
        val presets = listOf(
            DnsPreset("AdGuard", "dns.adguard-dns.com", k("Bloqueia anúncios e rastreadores")),
            DnsPreset("AdGuard Família", "family.adguard-dns.com", k("Bloqueia anúncios e conteúdo adulto")),
            DnsPreset("Cloudflare", "one.one.one.one", k("Rápido, sem filtros")),
            DnsPreset("Cloudflare Segurança", "security.cloudflare-dns.com", k("Bloqueia sites maliciosos")),
            DnsPreset("Google", "dns.google", k("Estável, sem filtros")),
            DnsPreset("Quad9", "dns.quad9.net", k("Bloqueia sites maliciosos")),
        )

        fun levelOf(rssi: Int) = when { rssi >= -55 -> 4; rssi >= -66 -> 3; rssi >= -76 -> 2; rssi >= -86 -> 1; else -> 0 }

        fun parseSaved(text: String): Map<String, Int> = text.lines().mapNotNull { line ->
            Regex("""^\s*(\d+)\s+(.+?)\s{2,}\S.*$""").find(line)?.let { it.groupValues[2].trim() to it.groupValues[1].toInt() }
        }.toMap()

        /** Colunas: BSSID, frequência, sinal, idade, nome, recursos. O nome pode ter espaços. */
        fun parseScan(text: String, saved: Map<String, Int>): List<WifiSpot> = text.lines().mapNotNull { line ->
            val m = Regex("""^\s*([0-9a-fA-F:]{17})\s+(\d+)\s+(-?\d+)\S*\s+\S+\s+(.*?)\s+(\[.*)$""").find(line) ?: return@mapNotNull null
            val name = m.groupValues[4].trim()
            if (name.isEmpty()) return@mapNotNull null
            val flags = m.groupValues[5]
            WifiSpot(name, levelOf(m.groupValues[3].toInt()), secure = "WPA" in flags || "RSN" in flags || "WEP" in flags || "SAE" in flags, saved = saved[name], wpa3 = "SAE" in flags && "PSK" !in flags)
        }.groupBy { it.name }.map { (_, same) -> same.maxBy { it.level } }.sortedWith(compareByDescending<WifiSpot> { it.saved != null }.thenByDescending { it.level })
    }
}
