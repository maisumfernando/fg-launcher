package com.fglauncher.app.remote

import android.os.SystemClock
import android.view.KeyEvent
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.R
import com.fglauncher.app.UiEvent
import com.fglauncher.app.camera.Setup
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.get
import com.fglauncher.app.core.str
import com.fglauncher.app.core.t
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.Clip
import com.fglauncher.app.system.HelperService
import com.fglauncher.app.system.Notice
import com.fglauncher.app.system.Notices
import com.fglauncher.app.theme.isDark
import com.fglauncher.app.ui.kit.Ask
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom

/**
 * A página que o celular abre ao ler o código QR. É servida pela própria TV, só para a rede da casa, e cada endereço leva
 * uma chave sorteada: sem ler o código da tela, ninguém entra. Não há servidor externo no caminho.
 */
class PhonePanel(private val hub: Hub) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: ServerSocket? = null
    private val state = MutableStateFlow<String?>(null)
    /** Endereço completo, com a chave, ou nulo se a TV está sem rede. */
    val address: StateFlow<String?> = state
    private val visits = MutableStateFlow(0L)
    /** Último instante em que um celular falou com a TV. */
    val lastVisit: StateFlow<Long> = visits
    /** O celular como trackpad. */
    val pad = Pad(hub)
    /** O celular como controle. */
    val wire = Wire(hub)
    val key: String get() = hub.store.now.phoneKey.ifEmpty { newKey() }

    fun newKey(): String {
        val letters = "abcdefghjkmnpqrstuvwxyz23456789"
        val random = SecureRandom()
        val k = (1..12).map { letters[random.nextInt(letters.length)] }.joinToString("")
        hub.store.edit { it.copy(phoneKey = k) }
        refreshAddress()
        return k
    }

    fun start() {
        if (server?.isClosed != false) {
            val s = (PORT..PORT + 5).firstNotNullOfOrNull { p -> runCatching { ServerSocket(p) }.getOrNull() } ?: return
            server = s
            // Um celular que desiste no meio, ou a rede que oscila, faz a espera falhar uma vez. Parar por isso deixava o código QR na tela levando a lugar nenhum.
            scope.launch { while (!s.isClosed) { val c = runCatching { s.accept() }.getOrNull(); if (c == null) { if (!s.isClosed) kotlinx.coroutines.delay(250); continue }; launch { runCatching { serve(c) }; runCatching { c.close() } } } }
            if (!listening) { listening = true; hub.scope.launch { hub.net.now.collect { refreshAddress() } } }
        }
        refreshAddress()
    }

    private var listening = false

    /**
     * A página responde mesmo, pelo endereço que está no código? Quem pergunta é a própria TV. Se não responder, a espera recomeça do zero. Falso quando
     * nem assim: aí o problema é da TV, e não do celular nem do roteador.
     */
    suspend fun check(): Boolean = withContext(Dispatchers.IO) {
        fun answers(): Boolean = runCatching { val u = java.net.URI(state.value ?: return@runCatching false); Socket().use { it.connect(java.net.InetSocketAddress(u.host, u.port), 2_500); it.soTimeout = 2_500; it.getOutputStream().write("GET /vivo HTTP/1.1\r\n\r\n".toByteArray()); it.getInputStream().read() == 'H'.code } }.getOrDefault(false)
        if (answers()) return@withContext true
        runCatching { server?.close() }; server = null; start(); kotlinx.coroutines.delay(300); answers()
    }

    private fun refreshAddress() {
        val ip = hub.net.now.value.ip
        val port = server?.localPort
        state.value = if (ip.isEmpty() || port == null) null else "http://$ip:$port/${hub.store.now.phoneKey.ifEmpty { return }}"
    }

    /** Mantém no ar só se o celular foi pareado para notificações ou som. */
    fun release() {
        if (hub.store.now.phoneNotices || SoundShare.listeners.value > 0 || pad.on.value) return
        runCatching { server?.close() }
        server = null
        state.value = null
    }

    private class Request(val method: String, val path: List<String>, val query: Map<String, String>, val length: Long, val body: InputStream)

    private suspend fun serve(socket: Socket) {
        val from: InetAddress = socket.inetAddress
        // A rede de alguns provedores usa endereços que o Java não reconhece como de casa: vale também quem está na mesma faixa da TV.
        val near = from.hostAddress.orEmpty().substringBeforeLast('.', "?") == hub.net.now.value.ip.substringBeforeLast('.', "!")
        if (!(from.isSiteLocalAddress || from.isLoopbackAddress || from.isLinkLocalAddress || near)) return
        socket.soTimeout = 30_000
        val input = BufferedInputStream(socket.getInputStream(), 64 * 1024)
        fun line(): String { val b = StringBuilder(); while (b.length < 8_192) { val c = input.read(); if (c < 0 || c == '\n'.code) break; if (c != '\r'.code) b.append(c.toChar()) }; return b.toString() }
        val first = line().split(' ')
        if (first.size < 2) return
        val headers = HashMap<String, String>()
        while (headers.size < 60) { val h = line(); if (h.isEmpty()) break; headers[h.substringBefore(':').trim().lowercase()] = h.substringAfter(':').trim() }
        val length = headers["content-length"]?.toLongOrNull() ?: 0L
        val target = first[1]
        val path = target.substringBefore('?').split('/').filter { it.isNotEmpty() }.map { URLDecoder.decode(it, "UTF-8") }
        val query = target.substringAfter('?', "").split('&').filter { '=' in it }.associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        val out = socket.getOutputStream()
        fun reply(code: Int, type: String, body: ByteArray, extra: String = "") {
            // O que nunca muda com o mesmo endereço, como a letra e a capa de um aplicativo, o celular guarda e não pede de novo.
            out.write("HTTP/1.1 $code ${if (code == 200) "OK" else "No"}\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nCache-Control: ${if (extra == KEEP) "private, max-age=2592000" else "no-store"}\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n${if (extra == KEEP) "" else extra}\r\n".toByteArray())
            out.write(body); out.flush()
        }
        val expected = hub.store.now.phoneKey
        if (path.firstOrNull() == "vivo") { reply(200, "text/plain", ByteArray(0)); return }
        if (expected.isEmpty() || !java.security.MessageDigest.isEqual(path.firstOrNull().orEmpty().toByteArray(), expected.toByteArray())) { kotlinx.coroutines.delay(400); reply(404, "text/html; charset=utf-8", if (path.size > 1) ByteArray(0) else stale().toByteArray()); return }
        visits.value = SystemClock.elapsedRealtime()
        val r = Request(first[0], path.drop(1), query, length, input)
        fun text() = String(ByteArray(r.length.coerceAtMost(2_000_000).toInt()).also { b -> var at = 0; while (at < b.size) { val n = input.read(b, at, b.size - at); if (n < 0) break; at += n } })
        fun json(v: kotlinx.serialization.json.JsonElement) = reply(200, "application/json; charset=utf-8", v.toString().toByteArray())
        fun ok(v: Boolean = true, message: String = "") = json(buildJsonObject { put("ok", v); put("message", message) })

        when (r.path.firstOrNull().orEmpty()) {
            "" -> reply(200, "text/html; charset=utf-8", page().toByteArray())
            "state" -> json(status())
            "icone.png" -> reply(200, "image/png", icon())
            "key" -> ok(key(r.query["c"]?.toIntOrNull() ?: 0))
            "action" -> { r.query["id"]?.takeIf { id -> Actions.fixed.any { it.id == id } }?.let { Actions.run(hub, it) }; ok() }
            // Pelo mesmo caminho de um botão do controle: um aplicativo trancado pede o código na TV.
            "launch" -> r.query["pkg"].orEmpty().let { pkg -> ok(hub.apps.all.value.any { it.pkg == pkg } && wire.run("app:$pkg")) }
            "fio" -> wire.talk(socket, input, headers)
            "tudo" -> json(wire.catalog())
            "faz" -> ok(wire.run(r.query["id"].orEmpty()))
            "letra" -> reply(200, "font/ttf", hub.app.resources.openRawResource(if (r.path.getOrNull(1) == "titulo.ttf") R.font.red_hat_display else R.font.red_hat_text).use { it.readBytes() }, KEEP)
            "arte" -> Shelf.picture(hub, r.query)?.let { reply(200, "image/webp", it, KEEP) } ?: reply(404, "text/plain", ByteArray(0))
            "canais" -> json(channels(r.query["q"].orEmpty(), r.query["n"]?.toIntOrNull() ?: 0))
            "abre" -> link(text(), ::ok)
            "recado" -> note(text(), ::ok)
            "meu" -> if (r.method == "POST") ok(Shelf.keep(hub, r.query["de"].orEmpty(), text())) else reply(200, "application/json; charset=utf-8", (Shelf.kept(hub, r.query["de"].orEmpty()) ?: "{}").toByteArray())
            "text" -> type(text(), r.query, ::ok)
            "ask" -> json(waitAsk(r.query["v"].orEmpty()))
            "clip" -> {
                val v = text()
                if (!Clip.take(hub, v)) ok(false, t("Não há texto para copiar"))
                else if (r.query["paste"] == "1" || hub.store.now.clipPaste && waiting()) { val put = Clip.paste(hub, v); ok(put || r.query["paste"] != "1", if (put) t("Colado na TV") else if (r.query["paste"] == "1") Clip.why(hub) else t("Copiado para a TV")) }
                else { if (r.query["quiet"] != "1") hub.toast(t("Texto copiado do celular. Para colar, use o painel rápido.")); ok(true, t("Copiado para a TV")) }
            }
            "upload" -> upload(r, ::ok)
            "camera" -> addCamera(text(), ::ok)
            "playlist" -> { val j = Store.json.parseToJsonElement(text()); val e = hub.iptv.add(j["name"].str.orEmpty(), j["url"].str.orEmpty()); ok(e == null, e?.let { t(it) } ?: t("Lista adicionada. Ela já está em Canais, na TV.")) }
            "notice" -> { notice(text()); ok() }
            "pair" -> { hub.store.edit { it.copy(phoneNotices = true) }; ok() }
            "config" -> if (r.method == "POST") ok(hub.store.import(text())) else reply(200, "application/json", hub.store.export().toByteArray(), "Content-Disposition: attachment; filename=\"fg-launcher-backup.json\"\r\n")
            "shots" -> shots(r, ::reply)
            "listen" -> SoundShare.stream(socket)
            "pad" -> pad.talk(socket, input, headers)
            // A apresentação que está na TV: o que ela mostra, as imagens dos slides e os botões do passador.
            "deck" -> when (val what = r.path.getOrNull(1)) {
                null -> json(com.fglauncher.app.slides.Talk.wait(r.query["v"]?.toIntOrNull() ?: 0))
                "pic" -> { val talk = com.fglauncher.app.slides.Talk.now.value; val i = r.query["i"]?.toIntOrNull(); (if (i == null) talk?.sight() else talk?.leaf(i))?.let { reply(200, "image/jpeg", it) } ?: reply(404, "text/plain", ByteArray(0)) }
                else -> ok(withContext(Dispatchers.Main) { com.fglauncher.app.slides.Talk.obey(what, r.query["i"]?.toIntOrNull() ?: 0) })
            }
            else -> reply(404, "text/plain", ByteArray(0))
        }
    }

    /** Um endereço guardado no celular com a chave de antes: em vez de uma página em branco, ela diz o que fazer. */
    private fun stale(): String = "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><title>FG Launcher</title><body style='font:18px/1.5 system-ui,sans-serif;max-width:30em;margin:20vh auto 0;padding:0 24px;background:#16110e;color:#f3e9df' dir=${if (I18n.rtl) "rtl" else "ltr"}><h1 style='font-size:24px'>${t("Este endereço não vale mais")}</h1><p>${t("Abra de novo o código na TV e aponte a câmera do celular para ele.")}</p>"

    /** O ícone do launcher num quadrado cheio, para quem guarda esta página na tela inicial do celular. */
    private fun icon(): ByteArray {
        val side = 180
        val b = android.graphics.Bitmap.createBitmap(side, side, android.graphics.Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b)
        val art = hub.app.packageManager.getApplicationIcon(hub.app.packageName)
        // As camadas do ícone são maiores do que a parte à vista: um quarto de folga de cada lado.
        if (art is android.graphics.drawable.AdaptiveIconDrawable) listOfNotNull(art.background, art.foreground).forEach { it.setBounds(-side / 4, -side / 4, side + side / 4, side + side / 4); it.draw(c) }
        else { art.setBounds(0, 0, side, side); art.draw(c) }
        return java.io.ByteArrayOutputStream().also { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun page(): String = fill(hub.app.assets.open("celular.html").bufferedReader().use { it.readText() }) { t(it) }
        .replace("/*MARCAS*/[]", brands())
        // Já nas cores da TV: a página não pisca numa cor e troca para outra.
        .replace("/*TONS*/", hub.store.now.let { c -> wire.tones(c.theme, c.photoHue, c.isDark()) }.entries.joinToString("", ":root{", "}") { (k, v) -> v.str.orEmpty().let { h -> "--$k:$h;--$k-n:${h.drop(1).chunked(2).joinToString(",") { it.toInt(16).toString() }};" } })
        .replace("%BASE%", "/${hub.store.now.phoneKey}/").replace("%LANG%", I18n.current.tag).replace("%DIR%", if (I18n.rtl) "rtl" else "ltr")

    private fun brands() = kotlinx.serialization.json.buildJsonArray {
        com.fglauncher.app.camera.Brands.all.forEach { b ->
            add(buildJsonObject {
                put("id", b.id); put("name", t(b.name)); put("user", b.user); put("secret", t(b.secret))
                put("steps", kotlinx.serialization.json.JsonArray((b.steps + listOfNotNull(com.fglauncher.app.camera.Guide.BATTERY.takeIf { b.home })).map { kotlinx.serialization.json.JsonPrimitive(t(it)) }))
            })
        }
    }.toString().replace("</", "<\\/")

    private fun status() = buildJsonObject {
        val c = hub.store.now
        wire.tones(c.theme, c.photoHue, c.isDark()).forEach { (k, v) -> put(k, v) }
        put("playing", Notices.playing.value?.let { "${it.title}${if (it.artist.isBlank()) "" else ", " + it.artist}" }.orEmpty())
        put("arrows", Front.now != null || canSendKeys())
        put("listening", SoundShare.active.value)
        put("version", com.fglauncher.app.BuildConfig.VERSION_NAME)
    }

    /**
     * O texto vai para onde ele faz sentido agora: a janela de digitar aberta no launcher, o campo do aplicativo que está na
     * tela ou, com o launcher à frente e nenhum campo aberto, a busca. Antes ele se perdia em todas as telas menos na busca.
     */
    private suspend fun type(v: String, q: Map<String, String>, ok: (Boolean, String) -> Unit) {
        val live = q["live"] == "1"
        val how = withContext(Dispatchers.Main) {
            val a = Ask.now.value
            when {
                a != null && (q["id"].isNullOrEmpty() || q["id"] == a.id) -> { a.set(v); if (!live) a.finish(); "ask" }
                q["id"]?.startsWith("c") == true && Front.now == null -> if (withContext(Dispatchers.IO) { HelperService.instance?.let { h -> h.field()?.id == q["id"] && h.typeText(v, finish = !live) } == true }) "ask" else "late"
                // O campo já fechou na TV: o que ainda estava a caminho não pode cair em outro lugar.
                !q["id"].isNullOrEmpty() -> "late"
                live -> "none"
                Front.now is MainActivity -> { hub.events.emit(UiEvent.Open(com.fglauncher.app.Place.SEARCH)); kotlinx.coroutines.delay(450); hub.events.emit(UiEvent.Text(v)); "search" }
                Front.now != null -> "none"
                Actions.typeText(hub, v, finish = true) -> "app"
                else -> "none"
            }
        }
        ok(how in setOf("ask", "app", "search"), when { live -> ""; how == "ask" || how == "app" -> t("Chegou na TV"); how == "search" -> t("Não havia campo aberto. Procurei isso na TV."); how == "late" -> t("Esse campo já foi fechado na TV."); else -> Clip.why(hub) })
    }

    /** Há um campo vazio à espera de texto? */
    private suspend fun waiting(): Boolean = Ask.now.value?.text?.isEmpty() ?: (Front.now == null && withContext(Dispatchers.IO) { HelperService.instance?.field() != null })

    /**
     * Responde assim que a TV abrir ou fechar um campo de texto, no launcher ou em outro aplicativo; sem novidade, em vinte
     * segundos. Os outros aplicativos só são consultados enquanto há um celular com esta página aberta.
     */
    private suspend fun waitAsk(had: String): kotlinx.serialization.json.JsonElement {
        var a: Ask? = null; var f: HelperService.Field? = null; var calm = 0
        val end = SystemClock.elapsedRealtime() + 20_000
        while (true) {
            a = Ask.now.value
            f = if (a == null && Front.now == null) runCatching { HelperService.instance?.field() }.getOrNull() else null
            val id = a?.id ?: f?.id ?: "-"
            // Ao trocar de tela, o campo some e volta por um instante: só vale o que se mantém.
            if (id != had) { if (a != null || had.isEmpty() || ++calm >= 2) break } else calm = 0
            if (SystemClock.elapsedRealtime() > end) break
            if (a == null && f == null && Front.now != null) kotlinx.coroutines.withTimeoutOrNull(450) { Ask.now.first { it != null } } else kotlinx.coroutines.delay(450)
        }
        return buildJsonObject {
            put("id", a?.id ?: f?.id ?: "-")
            a?.let { put("title", it.title); put("hint", it.hint); put("kind", it.kind.name); put("text", if (it.kind == com.fglauncher.app.ui.kit.Typing.SECRET) "" else it.text) }
            if (a == null) f?.let { put("title", it.app); put("hint", it.hint); put("kind", if (it.secret) "SECRET" else "TEXT"); put("text", "") }
        }
    }

    /** Os canais da lista da pessoa, para achar um pelo nome no celular e tocar na TV. De cem em cem: há listas com milhares. */
    private suspend fun channels(words: String, from: Int) = buildJsonObject {
        hub.iptv.run { if (hub.store.now.playlists.any { it.id !in this.channels.value }) load() }
        val c = hub.store.now; val all = hub.iptv.shown(c); val guide = hub.iptv.guide.value; val now = System.currentTimeMillis()
        val want = words.trim()
        val list = if (want.isNotEmpty()) all.filter { it.name.contains(want, true) } else (c.channelFavorites.mapNotNull { f -> all.firstOrNull { it.id == f } } + c.channelRecents.mapNotNull { f -> all.firstOrNull { it.id == f } } + all).distinctBy { it.id }
        put("total", list.size)
        put("list", kotlinx.serialization.json.buildJsonArray { list.drop(from.coerceAtLeast(0)).take(100).forEach { x -> add(buildJsonObject { put("id", "channel:" + x.id); put("name", x.name); put("group", x.group); put("fav", x.id in c.channelFavorites); guide[x.guideId.lowercase()]?.firstOrNull { now in it.start..it.end }?.let { put("now", it.title) } }) } })
    }

    /** Abre na TV um endereço que a pessoa colou no celular. Só páginas da internet: nenhum outro tipo de endereço chega aos aplicativos da TV por aqui. */
    private suspend fun link(text: String, ok: (Boolean, String) -> Unit) {
        val u = Shelf.link(text) ?: return ok(false, t("Isso não parece um endereço da internet"))
        val opened = withContext(Dispatchers.Main) { hub.tv.open(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))) }
        ok(opened, if (opened) t("Abrindo na TV") else t("Nenhum aplicativo abre este endereço"))
    }

    /** Um recado que aparece na TV, por cima do que estiver passando. Quem o mandou quer que ele apareça agora, mesmo na hora do silêncio. */
    private suspend fun note(text: String, ok: (Boolean, String) -> Unit) {
        val v = text.trim().take(280); if (v.isEmpty()) return ok(false, "")
        val shown = withContext(Dispatchers.Main) {
            val h = HelperService.instance
            if (h != null) { val n = Notice("cel:recado", t("Celular"), t("Recado do celular"), v, System.currentTimeMillis(), fromPhone = false); Notices.add(hub, n, popup = false); h.showNotice(n); true } else if (Front.now != null) { hub.toast(v); true } else false
        }
        ok(shown, if (shown) t("O recado está na TV") else t("Para o recado aparecer por cima de outro aplicativo, ligue o \"Assistente do controle\" em Ajustes, Controle e botões."))
    }

    private fun canSendKeys() = hub.tv.access.value.hasShell || (HelperService.instance != null && android.os.Build.VERSION.SDK_INT >= 33)

    /** Repassa uma tecla: para o próprio launcher quando ele está na tela; senão, pelo assistente ou pela conexão avançada. */
    suspend fun key(code: Int): Boolean = withContext(Dispatchers.Main) {
        MainActivity.current?.takeIf { MainActivity.visible }?.let { a -> a.press(code); return@withContext true }
        Front.now?.takeIf { code != KeyEvent.KEYCODE_HOME }?.let { a -> Front.press(a, code); return@withContext true }
        com.fglauncher.app.system.Keys.send(hub, code)
    }

    private suspend fun upload(r: Request, ok: (Boolean, String) -> Unit) {
        val name = r.query["name"].orEmpty().substringAfterLast('/').replace(Regex("""[^\p{L}\p{N}._ ()-]"""), "_").trim('.', ' ').ifBlank { "arquivo" }
        val kind = r.query["kind"].orEmpty()
        val limit = 4L shl 30
        if (r.length !in 1..limit) return ok(false, t("Arquivo vazio ou grande demais"))
        if (r.length > hub.app.filesDir.usableSpace - (200L shl 20)) return ok(false, t("A TV está sem espaço para este arquivo"))
        val folder = when (kind) {
            "photo" -> hub.photos.mine
            "cover" -> hub.apps.covers.sent
            "video" -> File(hub.app.filesDir, "meus-videos")
            "apk" -> File(hub.app.cacheDir, "aplicativos")
            "list" -> File(hub.app.filesDir, "listas")
            else -> File(hub.app.getExternalFilesDir(null) ?: hub.app.filesDir, "recebidos")
        }.apply { mkdirs() }
        // O arquivo chega à parte e só depois toma o lugar do antigo: escrever por cima do que está aberto na tela derrubaria a apresentação.
        val file = File(folder, name); val inside = folder.path.startsWith(hub.app.filesDir.path) || folder.path.startsWith(hub.app.cacheDir.path)
        val part = File.createTempFile("chegando", null, hub.app.externalCacheDir?.takeIf { !inside } ?: hub.app.cacheDir)
        try {
            part.outputStream().use { o -> val b = ByteArray(128 * 1024); var left = r.length; while (left > 0) { val n = r.body.read(b, 0, minOf(b.size.toLong(), left).toInt()); if (n < 0) break; o.write(b, 0, n); left -= n } }
            if (part.length() < r.length) return ok(false, t("O envio foi interrompido"))
            if (!part.renameTo(file)) { file.delete(); part.copyTo(file, true) }
        } finally { part.delete() }
        when (kind) {
            "photo" -> withContext(Dispatchers.Main) {
                hub.store.edit { it.copy(photoSource = "mine", photoPinned = "", ambient = com.fglauncher.app.core.AmbientKind.PHOTO) }
                hub.photos.show(com.fglauncher.app.data.Photo(file.path, file.nameWithoutExtension, "", "", file.path, file.path))
            }
            "cover" -> {
                val pkg = hub.apps.covers.awaiting ?: return ok(true, t("Recebida. Na TV, segure OK num aplicativo e escolha \"Trocar a capa\""))
                if (!hub.apps.covers.wear(pkg, file)) { file.delete(); return ok(false, t("Este arquivo não pôde ser lido")) }
                hub.apps.covers.awaiting = null; return ok(true, t("Esta é a nova capa de {0}", hub.apps.labelOf(pkg)))
            }
            "video" -> hub.store.edit { it.copy(aerialSources = it.aerialSources + "mine") }
            "deck" -> { if (com.fglauncher.app.slides.Decks.kindOf(file) == null) return ok(false, t("Este arquivo não é uma apresentação. Servem HTML, PDF, PowerPoint e LibreOffice.")); withContext(Dispatchers.Main) { com.fglauncher.app.ui.StageActivity.show(hub, Front.now ?: hub.app, file) }; return ok(true, t("Abrindo na TV")) }
            "apk" -> { withContext(Dispatchers.Main) { hub.files.install(file) }; return ok(true, t("Confirme a instalação na tela da TV.")) }
            "list" -> { val e = hub.iptv.add(name.substringBeforeLast('.'), file.path); return ok(e == null, e?.let { t(it) }.orEmpty()) }
        }
        ok(true, t("Recebido na TV"))
    }

    private suspend fun addCamera(body: String, ok: (Boolean, String) -> Unit) {
        val j = Store.json.parseToJsonElement(body)
        when (val r = Setup.find(j["brand"].str ?: "other", j["name"].str.orEmpty(), j["host"].str.orEmpty(), j["user"].str.orEmpty(), j["password"].str.orEmpty(), j["channel"].str?.toIntOrNull() ?: 1, null) { _, _ -> }) {
            is Setup.Result.Done -> { Setup.keep(hub, r); ok(true, t("Câmera adicionada. Ela já aparece na TV.")) }
            is Setup.Result.Fail -> ok(false, t(r.reason))
        }
    }

    private fun notice(body: String) {
        if (!hub.store.now.phoneNotices) return
        val j = Store.json.parseToJsonElement(body)
        val title = j["title"].str.orEmpty().take(120)
        val text = j["text"].str.orEmpty().take(500)
        if (title.isBlank() && text.isBlank()) return
        Notices.add(hub, Notice("cel:" + (j["key"].str ?: SystemClock.elapsedRealtime().toString()), j["app"].str?.take(40) ?: t("Celular"), title, text, System.currentTimeMillis(), fromPhone = true), popup = true)
        j["camera"].str?.let { id -> hub.store.now.cameras.firstOrNull { it.id == id || it.name.equals(id, true) }?.let { c -> hub.scope.launch { HelperService.instance?.floatCamera(c) } } }
    }

    private fun shots(r: Request, reply: (Int, String, ByteArray, String) -> Unit) {
        val folder = File(hub.app.getExternalFilesDir(null), "capturas")
        val name = r.path.getOrNull(1)
        if (name == null) {
            val list = folder.listFiles().orEmpty().sortedByDescending { it.lastModified() }.take(20).joinToString(",") { "\"${it.name}\"" }
            reply(200, "application/json", "[$list]".toByteArray(), "")
        } else folder.listFiles().orEmpty().firstOrNull { it.name == name }?.let { reply(200, if (it.extension == "txt") "text/plain; charset=utf-8" else "image/png", it.readBytes(), "") } ?: reply(404, "text/plain", ByteArray(0), "")
    }

    companion object {
        const val PORT = 8765
        /** Marca, em reply, o que o celular pode guardar. */
        private const val KEEP = "guarda"

        /** Põe os textos no molde da página, cada um com o escape do lugar onde cai: um apóstrofo, como o de "didn't", encerrava uma frase do programa e parava a página inteira. */
        internal fun fill(html: String, text: (String) -> String): String {
            val program = html.indexOf("<script>").let { if (it < 0) html.length else it }
            fun String.put(safe: (String) -> String) = Regex("""\{\{(.+?)\}\}""").replace(this) { safe(text(it.groupValues[1])) }
            return html.take(program).put { it.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;") } +
                html.drop(program).put { it.replace("\\", "\\\\").replace("'", "\\'").replace("\"", "\\\"").replace("\n", "\\n").replace("</", "<\\/") }
        }
    }
}
