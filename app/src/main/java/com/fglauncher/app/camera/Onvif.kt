package com.fglauncher.app.camera

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

/** Uma câmera achada na rede da casa. */
data class Found(val host: String, val name: String, val brand: String?, val onvif: String?, val ports: Set<Int>)

/**
 * ONVIF é a língua comum das câmeras de segurança. Serve para achá-las na rede, perguntar o endereço do vídeo e girar as
 * que têm motor. Aqui está só o necessário do padrão, em SOAP escrito à mão.
 */
object Onvif {
    private val PORTS = listOf(554, 8554, 5000, 2020, 8899, 34567, 37777, 88, 8000)

    /** [onPart] recebe quanto da rede já foi olhado, de zero a um. */
    suspend fun discover(context: Context, myIp: String, onPart: (Float) -> Unit = {}, onFound: (List<Found>) -> Unit): List<Found> = coroutineScope {
        val seen = java.util.concurrent.atomic.AtomicInteger()
        val found = LinkedHashMap<String, Found>()
        fun merge(f: Found) = synchronized(found) {
            val old = found[f.host]
            found[f.host] = if (old == null) f else old.copy(name = old.name.ifBlank { f.name }, brand = old.brand ?: f.brand, onvif = old.onvif ?: f.onvif, ports = old.ports + f.ports)
            onFound(found.values.sortedBy { it.host.substringAfterLast('.').toIntOrNull() ?: 0 })
        }
        val multicast = async(Dispatchers.IO) { runCatching { shout(context, ::merge) } }
        val sweep = async(Dispatchers.IO) {
            val prefix = myIp.substringBeforeLast('.', "")
            if (prefix.isEmpty()) return@async
            val gate = Semaphore(48)
            (1..254).filter { "$prefix.$it" != myIp }.map { n ->
                async {
                    gate.withPermit {
                        val host = "$prefix.$n"
                        val open = PORTS.take(6).filter { reachable(host, it) }.toSet()
                        if (open.isNotEmpty() && (554 in open || 8554 in open || 34567 in open || 8899 in open || 2020 in open)) {
                            val more = open + PORTS.drop(6).filter { reachable(host, it) }
                            merge(Found(host, "", Brands.guess(more), null, more))
                        }
                        onPart(seen.incrementAndGet() / 254f)
                    }
                }
            }.awaitAll()
        }
        multicast.await(); sweep.await()
        synchronized(found) { found.values.toList() }
    }

    private fun reachable(host: String, port: Int) = runCatching { Socket().use { it.connect(InetSocketAddress(host, port), 260); true } }.getOrDefault(false)

    private fun shout(context: Context, merge: (Found) -> Unit) {
        @Suppress("DEPRECATION")
        val lock = (context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)?.createMulticastLock("fg-cameras")?.apply { acquire() }
        try {
            DatagramSocket().use { s ->
                s.soTimeout = 900
                val text = """<?xml version="1.0" encoding="UTF-8"?><e:Envelope xmlns:e="http://www.w3.org/2003/05/soap-envelope" xmlns:w="http://schemas.xmlsoap.org/ws/2004/08/addressing" xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery" xmlns:dn="http://www.onvif.org/ver10/network/wsdl"><e:Header><w:MessageID>uuid:${UUID.randomUUID()}</w:MessageID><w:To e:mustUnderstand="true">urn:schemas-xmlsoap-org:ws:2005:04:discovery</w:To><w:Action e:mustUnderstand="true">http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</w:Action></e:Header><e:Body><d:Probe><d:Types>dn:NetworkVideoTransmitter</d:Types></d:Probe></e:Body></e:Envelope>""".toByteArray()
                val group = InetAddress.getByName("239.255.255.250")
                val end = System.currentTimeMillis() + 4_500
                var next = 0L
                val buffer = ByteArray(16_384)
                while (System.currentTimeMillis() < end) {
                    if (System.currentTimeMillis() > next) { s.send(DatagramPacket(text, text.size, group, 3702)); next = System.currentTimeMillis() + 1_500 }
                    val p = DatagramPacket(buffer, buffer.size)
                    try { s.receive(p) } catch (_: SocketTimeoutException) { continue }
                    val xml = String(p.data, 0, p.length)
                    val address = tag(xml, "XAddrs")?.split(' ')?.firstOrNull { it.startsWith("http") } ?: continue
                    val name = Regex("""onvif://www\.onvif\.org/(?:name|hardware)/([^\s<]+)""").find(xml)?.groupValues?.get(1).orEmpty().let { java.net.URLDecoder.decode(it, "UTF-8") }
                    merge(Found(p.address.hostAddress.orEmpty(), name, brandOf(name), address, emptySet()))
                }
            }
        } finally {
            runCatching { lock?.release() }
        }
    }

    private fun brandOf(name: String): String? = name.lowercase().let { n ->
        when {
            "hikvision" in n || "hilook" in n -> "hikvision"; "dahua" in n -> "dahua"; "intelbras" in n -> "intelbras"; "tapo" in n || "tp-link" in n -> "tapo"
            "reolink" in n -> "reolink"; "ezviz" in n -> "ezviz"; "yoosee" in n || "gwell" in n -> "yoosee"; "h264" in n || "xm" in n -> "icsee"; "v380" in n -> "v380"; "uniview" in n || "ipc_" in n -> "uniview"
            else -> null
        }
    }

    data class Streams(val profile: String, val main: String, val low: String?, val ptz: String?)

    /** Pergunta à câmera quais são os endereços dela. */
    suspend fun streams(service: String, user: String, password: String): Streams? = withContext(Dispatchers.IO) {
        runCatching {
            val caps = call(service, user, password, """<GetCapabilities xmlns="http://www.onvif.org/ver10/device/wsdl"><Category>All</Category></GetCapabilities>""")
            val media = section(caps, "Media")?.let { tag(it, "XAddr") } ?: service
            val ptz = section(caps, "PTZ")?.let { tag(it, "XAddr") }
            val profiles = call(media, user, password, """<GetProfiles xmlns="http://www.onvif.org/ver10/media/wsdl"/>""")
            val tokens = Regex("""<(?:\w+:)?Profiles\b[^>]*\btoken="([^"]+)"""").findAll(profiles).map { it.groupValues[1] }.toList()
            fun uri(token: String) = tag(call(media, user, password, """<GetStreamUri xmlns="http://www.onvif.org/ver10/media/wsdl"><StreamSetup><Stream xmlns="http://www.onvif.org/ver10/schema">RTP-Unicast</Stream><Transport xmlns="http://www.onvif.org/ver10/schema"><Protocol>RTSP</Protocol></Transport></StreamSetup><ProfileToken>$token</ProfileToken></GetStreamUri>"""), "Uri")?.replace("&amp;", "&")?.let { withLogin(it, URL(service).host, user, password) }
            val main = tokens.firstOrNull()?.let(::uri) ?: return@runCatching null
            Streams(tokens.first(), main, tokens.getOrNull(1)?.let(::uri), ptz)
        }.getOrNull()
    }

    /** Coloca o login no endereço e troca o IP interno que algumas câmeras devolvem errado. */
    private fun withLogin(uri: String, host: String, user: String, password: String): String {
        fun e(v: String) = java.net.URLEncoder.encode(v, "UTF-8").replace("+", "%20")
        val rest = uri.removePrefix("rtsp://").substringAfter('@')
        val port = rest.substringBefore('/').substringAfter(':', "554")
        val path = rest.substringAfter('/', "")
        return "rtsp://" + (if (user.isBlank()) "" else "${e(user)}:${e(password)}@") + "$host:$port/$path"
    }

    /** Gira a câmera. [x] e [y] vão de -1 a 1; [zoom] também. */
    suspend fun move(ptz: String, profile: String, user: String, password: String, x: Float, y: Float, zoom: Float = 0f) = withContext(Dispatchers.IO) {
        runCatching { call(ptz, user, password, """<ContinuousMove xmlns="http://www.onvif.org/ver20/ptz/wsdl"><ProfileToken>$profile</ProfileToken><Velocity><PanTilt x="$x" y="$y" xmlns="http://www.onvif.org/ver10/schema"/><Zoom x="$zoom" xmlns="http://www.onvif.org/ver10/schema"/></Velocity></ContinuousMove>""") }.isSuccess
    }

    suspend fun stop(ptz: String, profile: String, user: String, password: String) = withContext(Dispatchers.IO) {
        runCatching { call(ptz, user, password, """<Stop xmlns="http://www.onvif.org/ver20/ptz/wsdl"><ProfileToken>$profile</ProfileToken><PanTilt>true</PanTilt><Zoom>true</Zoom></Stop>""") }.isSuccess
    }

    private fun call(url: String, user: String, password: String, body: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 3_000; c.readTimeout = 6_000
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Content-Type", "application/soap+xml; charset=utf-8")
        c.outputStream.use { it.write("""<?xml version="1.0" encoding="UTF-8"?><s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"><s:Header>${security(user, password)}</s:Header><s:Body>$body</s:Body></s:Envelope>""".toByteArray()) }
        return (if (c.responseCode in 200..299) c.inputStream else throw java.io.IOException("ONVIF ${c.responseCode}")).bufferedReader().use { it.readText() }
    }

    fun security(user: String, password: String, nonce: ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }, created: String = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString()): String {
        if (user.isBlank()) return ""
        val digest = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest(nonce + created.toByteArray() + password.toByteArray()))
        return """<Security s:mustUnderstand="1" xmlns="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd"><UsernameToken><Username>${user.replace("&", "&amp;").replace("<", "&lt;")}</Username><Password Type="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordDigest">$digest</Password><Nonce EncodingType="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-soap-message-security-1.0#Base64Binary">${Base64.getEncoder().encodeToString(nonce)}</Nonce><Created xmlns="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd">$created</Created></UsernameToken></Security>"""
    }

    fun tag(xml: String, name: String): String? = Regex("""<(?:\w+:)?$name\b[^>]*>([^<]*)</""").find(xml)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
    fun section(xml: String, name: String): String? = Regex("""<(?:\w+:)?$name\b[^>]*>(.*?)</(?:\w+:)?$name>""", RegexOption.DOT_MATCHES_ALL).find(xml)?.groupValues?.get(1)
}
