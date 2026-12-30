package com.fglauncher.app.remote

import android.media.AudioManager
import android.os.PowerManager
import android.view.KeyEvent
import com.fglauncher.app.Hub
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.t
import com.fglauncher.app.data.nameOf
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.HelperService
import com.fglauncher.app.system.Keys
import com.fglauncher.app.system.Notices
import com.fglauncher.app.theme.Palette
import com.fglauncher.app.theme.Themes
import com.fglauncher.app.theme.isDark
import com.fglauncher.app.ui.settings.withTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import java.io.InputStream
import java.net.Socket
import kotlin.math.roundToInt

/**
 * O fio do controle: por ele o celular manda as teclas, e a TV conta o que está acontecendo nela sem ninguém perguntar. É o que faz o botão do celular
 * responder como o do controle, e o volume, a música e o aplicativo aberto aparecerem na mão da pessoa.
 *
 * Do celular para a TV: "k,22" aperta uma tecla, "r,22" repete a seta que está segura, "h,23" segura OK e "u,23" o solta, "v,40" põe o volume em 40%,
 * "s,90000" leva a música a um ponto, "a,sleep:30" faz uma ação e "p" só diz que o celular continua ali. Da TV para o celular vai sempre o estado inteiro.
 */
class Wire(private val hub: Hub) {
    /** Só os testes ouvem aqui: cada comando que chegou do celular. */
    internal var heard: ((String) -> Unit)? = null
    private val audio by lazy { hub.app.getSystemService(AudioManager::class.java) }
    private val power by lazy { hub.app.getSystemService(PowerManager::class.java) }

    suspend fun talk(socket: Socket, input: InputStream, headers: Map<String, String>) {
        val cord = Cord.open(socket, input, headers) ?: return
        val line = Channel<String>(Channel.UNLIMITED); val bell = Channel<Unit>(Channel.CONFLATED)
        val hand = CoroutineScope(Dispatchers.Main.immediate).launch { work(line, cord, bell) }
        val news = CoroutineScope(Dispatchers.IO).launch { tell(cord, bell) }
        try { while (true) { val m = cord.read() ?: break; if (m.isNotEmpty() && m != "p") line.send(m) } }
        finally { hand.cancel(); news.cancel(); hub.scope.launch { Front.letGo() } }
    }

    // ---- Do celular para a TV ----

    private suspend fun work(line: Channel<String>, cord: Cord, bell: Channel<Unit>) {
        for (first in line) {
            var m = first; heard?.invoke(m)
            // Com a TV ocupada, as repetições de uma seta e as posições de uma barra se juntam: só a última vale, e nada continua andando depois de o dedo sair.
            while (m[0] in "rvs" && m.length > 2) {
                val next = line.tryReceive().getOrNull() ?: break; heard?.invoke(next)
                if (next[0] != m[0]) obey(m, cord)
                m = next
            }
            obey(m, cord); bell.trySend(Unit)
        }
    }

    private suspend fun obey(m: String, cord: Cord) {
        val arg = m.substringAfter(',', ""); val n = arg.toFloatOrNull()?.takeIf { it.isFinite() }?.roundToInt()
        runCatching {
            when (m[0]) {
                'k' -> if (n != null && n in KEYS && !hub.phone.key(n)) refuse(cord, n)
                'r' -> if (n != null && n in STEERS) hub.phone.key(n)
                'h' -> if (n != null && n in STEERS && !hold(n)) refuse(cord, n)
                'u' -> Front.letGo()
                'v' -> if (n != null) loud(n)
                's' -> if (n != null) Notices.playing.value?.takeIf { it.canSeek }?.controller?.transportControls?.seekTo(n.toLong().coerceAtLeast(0))
                'a' -> run(arg)
                'z' -> hub.tv.screenOn()
            }
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    }

    /** A TV não deixou: o celular explica, em vez de parecer quebrado. */
    private fun refuse(cord: Cord, code: Int) { runCatching { cord.send(buildJsonObject { put("no", code) }.toString()) } }

    /** Segurar OK, que no launcher abre as opções de cada coisa. */
    private suspend fun hold(code: Int): Boolean {
        Front.now?.let { Front.hold(it, code); return true }
        return Keys.hold(hub, code)
    }

    private fun loud(percent: Int) {
        if (audio.isVolumeFixed) return
        val top = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        runCatching {
            if (percent > 0 && audio.isStreamMute(AudioManager.STREAM_MUSIC)) audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (percent.coerceIn(0, 100) * top / 100f).roundToInt(), 0)
        }
    }

    /** Faz o que a página pediu pelo nome. Falso quando ela não pode pedir isso. */
    fun run(id: String): Boolean {
        if (!allows(id)) return false
        val arg = id.substringAfter(':', "")
        when (id.substringBefore(':')) {
            "theme" -> if (arg.isEmpty()) Actions.run(hub, id) else if (Themes.all.any { it.id == arg }) hub.store.edit { it.withTheme(arg) } else return false
            "channel" -> com.fglauncher.app.ui.ChannelsActivity.open(hub.app, arg)
            else -> Actions.run(hub, id)
        }
        return true
    }

    // ---- Da TV para o celular ----

    private suspend fun tell(cord: Cord, bell: Channel<Unit>) {
        var had: Sight? = null
        while (true) {
            val now = look()
            if (now != had) { had = now; if (runCatching { cord.send(told(now)) }.isFailure) return }
            // A música e as escolhas da pessoa avisam na hora. O volume e o aplicativo da frente mudam sem dizer nada: são olhados duas vezes por segundo.
            withTimeoutOrNull(450) { merge(bell.receiveAsFlow(), Notices.playing.drop(1).map { }, hub.store.config.drop(1).map { }).first() }
            delay(40)
        }
    }

    private data class Sight(
        val kind: String, val pkg: String, val name: String, val volume: Int, val steps: Int, val mute: Boolean, val fixed: Boolean, val keys: Boolean, val more: Boolean, val lit: Boolean,
        val song: Song?, val sleep: Int, val dim: Int, val warm: Int, val helper: Boolean, val listening: Boolean, val wall: String, val theme: String, val dark: Boolean, val hue: Int, val glass: Int, val shelf: Int, val speed: Int, val natural: Boolean,
    )
    private data class Song(val title: String, val artist: String, val pkg: String, val art: Int, val length: Long, val playing: Boolean, val seek: Boolean, val from: Long, val at: Long, val rate: Float)

    private fun look(): Sight {
        val c = hub.store.now; val front = Front.now; val helper = HelperService.instance
        val app = if (front == null) helper?.front?.takeIf { p -> p != hub.app.packageName && hub.apps.all.value.any { it.pkg == p } } else null
        val shell = hub.tv.access.value.hasShell
        return Sight(
            kind = when { front is com.fglauncher.app.desk.DesktopActivity -> "desk"; front != null -> "fg"; app != null -> "app"; else -> "" }, pkg = app.orEmpty(),
            name = if (front != null) placeOf(front) else app?.let { hub.apps.labelOf(it) }.orEmpty(),
            volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC), steps = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1), mute = audio.isStreamMute(AudioManager.STREAM_MUSIC), fixed = audio.isVolumeFixed,
            keys = front != null || shell || helper != null && android.os.Build.VERSION.SDK_INT >= 33, more = front != null || shell, lit = power.isInteractive,
            song = Notices.playing.value?.let { Song(it.title, it.artist, it.pkg, it.art?.generationId ?: 0, it.duration, it.playing, it.canSeek, it.position, it.positionAt, it.rate) },
            sleep = hub.sleep.minutesLeft ?: 0, dim = c.dim, warm = c.warmth, helper = helper != null, listening = SoundShare.active.value,
            wall = if (c.ambient == AmbientKind.PHOTO) hub.photos.now.value?.id?.hashCode()?.toString(36).orEmpty() else "",
            theme = c.theme, dark = c.isDark(), hue = c.photoHue, glass = c.glass, shelf = shelf(), speed = c.desk.phoneSpeed, natural = c.desk.natural,
        )
    }

    private fun placeOf(a: android.app.Activity): String = when (a) {
        is com.fglauncher.app.MainActivity -> t("Tela inicial")
        is com.fglauncher.app.desk.DesktopActivity -> t("Modo desktop")
        is com.fglauncher.app.ui.CameraActivity -> t("Câmeras")
        is com.fglauncher.app.ui.ChannelsActivity -> t("Canais")
        is com.fglauncher.app.ui.FilesActivity -> t("Arquivos")
        is com.fglauncher.app.ui.PlayerActivity -> t("O que está tocando")
        is com.fglauncher.app.ui.PdfActivity -> t("Leitor de PDF")
        is com.fglauncher.app.ui.StageActivity -> t("Apresentações")
        is com.fglauncher.app.ui.tools.ToolsActivity -> t("Ferramentas")
        else -> "FG Launcher"
    }

    private fun told(s: Sight): String = buildJsonObject {
        put("on", s.lit); put("at", s.kind); put("pkg", s.pkg); put("name", s.name)
        put("vol", s.volume * 100 / s.steps); put("steps", s.steps); put("mute", s.mute); put("fixed", s.fixed); put("keys", s.keys); put("more", s.more)
        s.song?.let { m -> put("song", buildJsonObject { put("title", m.title); put("artist", m.artist); put("app", hub.apps.labelOf(m.pkg)); put("art", m.art); put("length", m.length.coerceAtLeast(0)); put("playing", m.playing); put("seek", m.seek); put("pos", Notices.playing.value?.positionNow() ?: m.from) }) }
        put("sleep", s.sleep); put("dim", s.dim); put("warm", s.warm); put("helper", s.helper); put("listening", s.listening); put("wall", s.wall); put("theme", s.theme); put("dark", s.dark); put("glass", s.glass); put("shelf", s.shelf); put("speed", s.speed); put("natural", s.natural)
        put("tones", tones(s.theme, s.hue, s.dark))
    }.toString()

    private var toned: Pair<String, JsonObject>? = null
    /** As cores do tema, calculadas uma vez para cada tema. */
    fun tones(theme: String, hue: Int, dark: Boolean): JsonObject {
        val key = "$theme $hue $dark"; toned?.takeIf { it.first == key }?.let { return it.second }
        val p = Palette.of(Themes.of(theme, hue), dark)
        fun hex(v: Int) = "#%06X".format(v and 0xFFFFFF)
        return buildJsonObject { put("base", hex(p.base)); put("surface", hex(p.surface)); put("raised", hex(p.raised)); put("text", hex(p.text)); put("muted", hex(p.muted)); put("accent", hex(p.accent)); put("onAccent", hex(p.onAccent)); put("line", hex(p.line)) }.also { toned = key to it }
    }

    /** Muda quando muda o que o celular tem para oferecer: aplicativos, câmeras, entradas, macros. Só então ele pede a lista de novo. */
    private fun shelf(): Int {
        val c = hub.store.now; val apps = hub.apps.all.value; val inputs = hub.apps.inputs.value; val was = shelved
        if (was != null && was[0] === c && was[1] === apps && was[2] === inputs) return was[3] as Int
        val n = listOf(apps, inputs, c.favorites, c.hidden, c.names, c.covers, c.cameras.map { it.id + it.name }, c.macros.map { it.id + it.name }, c.playlists.map { it.id }, c.inputsHidden, c.inputsOrder, c.language).hashCode()
        shelved = arrayOf(c, apps, inputs, n); return n
    }
    @Volatile private var shelved: Array<Any?>? = null

    /** Tudo o que se pode abrir ou acionar nesta TV pelo celular, para a página montar os botões. */
    suspend fun catalog(): JsonObject = withContext(Dispatchers.IO) {
        val c = hub.store.now; val apps = hub.apps.all.value.filter { it.pkg !in c.hidden && it.enabled }
        buildJsonObject {
            put("shelf", shelf()); put("model", android.os.Build.MODEL)
            put("apps", buildJsonArray { (c.favoriteApps.mapNotNull { p -> apps.firstOrNull { it.pkg == p } } + apps.filter { it.pkg !in c.favoriteApps }).forEach { a -> addJsonObject { put("id", "app:" + a.pkg); put("name", hub.apps.labelOf(a.pkg)); put("fav", a.pkg in c.favoriteApps); put("tv", a.forTv); put("art", (c.covers[a.pkg].orEmpty() + a.installed).hashCode().toString(36)) } } })
            put("inputs", buildJsonArray { hub.apps.inputs.value.filter { it.id !in c.inputsHidden }.forEach { i -> addJsonObject { put("id", "input:" + i.id); put("name", c.nameOf(i)) } } })
            put("cams", buildJsonArray { c.cameras.forEach { k -> addJsonObject { put("id", "cam:" + k.id); put("name", k.name) } } })
            put("macros", buildJsonArray { c.macros.forEach { m -> addJsonObject { put("id", "macro:" + m.id); put("name", m.name) } } })
            put("acts", buildJsonArray { Actions.fixed.filter { it.id != "none" && hub.device.offers(it.id) }.forEach { a -> addJsonObject { put("id", a.id); put("name", t(a.title)); put("hint", if (a.hint.isEmpty()) "" else t(a.hint)); put("group", t(a.group)); put("path", a.glyph.line) } } })
            put("tools", buildJsonArray { com.fglauncher.app.ui.tools.THINGS.forEach { x -> addJsonObject { put("id", "tool:" + x.id); put("name", t(x.title)); put("hint", if (x.note.isEmpty()) "" else t(x.note)); put("path", x.glyph.line) } } })
            put("themes", buildJsonArray { Themes.all.forEach { x -> addJsonObject { put("id", x.id); put("name", t(x.name)); val p = Palette.of(Themes.of(x.id, c.photoHue), c.isDark()); put("tones", buildJsonArray { listOf(p.base, p.surface, p.accent, p.text).forEach { v -> add("#%06X".format(v and 0xFFFFFF)) } }) } } })
            put("channels", c.playlists.isNotEmpty())
        }
    }

    companion object {
        private val STEERS = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)
        /** As teclas de um controle de TV. As de letra ficam com o trackpad, que tem o teclado. */
        private val KEYS = STEERS + setOf(
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_STOP,
            KeyEvent.KEYCODE_TV_INPUT, KeyEvent.KEYCODE_SETTINGS, KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_CAPTIONS, KeyEvent.KEYCODE_PROG_RED, KeyEvent.KEYCODE_PROG_GREEN, KeyEvent.KEYCODE_PROG_YELLOW, KeyEvent.KEYCODE_PROG_BLUE,
        ) + (KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9)

        private val OPENS = setOf("app", "input", "tool", "cam", "camfloat", "macro", "five", "channel", "theme")
        private val MEASURES = setOf("sleep", "warm", "dim")

        /**
         * O que a página pode pedir pelo nome: o que a pessoa já tem na TV e as ações do launcher. Um endereço, um comando da conexão avançada ou um toque
         * num ponto da tela só se configuram na TV, e não saem daqui.
         */
        fun allows(id: String): Boolean = Actions.fixed.any { it.id == id } || ':' in id && id.substringAfter(':').let { arg -> when (id.substringBefore(':')) { in OPENS -> arg.isNotBlank() && arg.length < 200; in MEASURES -> arg.toIntOrNull()?.let { it in 0..600 } == true; else -> false } }
    }
}
