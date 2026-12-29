package com.fglauncher.app.system

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.tv.TvContract
import android.media.tv.TvInputManager
import android.net.Uri
import android.view.KeyEvent
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.Place
import com.fglauncher.app.UiEvent
import com.fglauncher.app.cine.CineWhere
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.Keymap
import com.fglauncher.app.core.LightMode
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.data.nameOf
import com.fglauncher.app.theme.Themes
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.settings.withTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ActionInfo(val id: String, val title: String, val glyph: Glyph, val group: String, val hint: String = "")

/**
 * Tudo o que um atalho, um botão do controle, um bloco do painel ou uma macro pode fazer. Uma ação é um texto curto:
 * "sleep", "app:com.google.android.youtube.tv", "key:85", "http:GET https://..."; assim ela cabe na configuração e viaja no backup.
 */
object Actions {
    private val gNav = k("Navegação")
    private val gTv = k("TV")
    private val gFg = k("Launcher")
    private val gMedia = k("Reprodução")

    val fixed = listOf(
        ActionInfo("home", k("Tela inicial"), Ic.house, gNav),
        ActionInfo("back", k("Voltar"), Ic.arrowLeft, gNav),
        ActionInfo("recents", k("Aplicativos abertos"), Ic.copy, gNav),
        ActionInfo("last", k("Último aplicativo"), Ic.swap, gNav),
        ActionInfo("closeapp", k("Fechar o aplicativo aberto"), Ic.x, gNav),
        ActionInfo("pointer", k("Ponteiro na tela"), Ic.pointer, gNav, k("Move um cursor com as setas do controle")),
        ActionInfo("zoom", k("Ampliar a tela"), Ic.zoomIn, gNav, k("Aumenta a imagem em qualquer aplicativo, para enxergar melhor")),
        ActionInfo("panel", k("Painel rápido"), Ic.sliders, gFg),
        ActionInfo("strip", k("Barra de aplicativos"), Ic.dotsV, gFg, k("Os últimos abertos e os favoritos, por cima do que estiver na tela")),
        ActionInfo("search", k("Buscar"), Ic.search, gFg),
        ActionInfo("apps", k("Todos os aplicativos"), Ic.grid, gFg),
        ActionInfo("ambient", k("Papéis de parede"), Ic.image, gFg),
        ActionInfo("settings", k("Ajustes"), Ic.gear, gFg),
        ActionInfo("cameras", k("Câmeras"), Ic.camera, gFg),
        ActionInfo("cine", k("Câmera do FG Cine"), Ic.record, gFg, k("Janela pequena, tela cheia ou fechada")),
        ActionInfo("files", k("Arquivos e pendrive"), Ic.folder, gFg),
        ActionInfo("player", k("O que está tocando"), Ic.music, gFg),
        ActionInfo("listen", k("Ouvir pelo celular"), Ic.headphones, gFg, k("O som da TV nos fones de cada pessoa")),
        ActionInfo("channels", k("Canais"), Ic.tv, gFg),
        ActionInfo("phone", k("Usar o celular"), Ic.phone, gFg, k("Digitar, enviar fotos e aplicativos")),
        ActionInfo("desktop", k("Modo desktop"), Ic.layout, gFg, k("Janelas, navegador, textos e arquivos, com mouse, teclado ou o próprio controle")),
        ActionInfo("trackpad", k("Celular como trackpad"), Ic.pointer, gFg, k("A tela do celular ou do tablet move o ponteiro da TV")),
        ActionInfo("stats", k("Estatísticas do vídeo"), Ic.chart, gFg, k("Abre e fecha o painel completo: resolução, quadros, HDR, som e tela, por cima do que estiver passando")),
        ActionInfo("tools", k("Ferramentas"), Ic.wrench, gFg, k("Previsão do tempo, recados, timer, treino, conversor e outras")),
        ActionInfo("games", k("Jogos"), Ic.game, gFg, k("Voo do tucano, 2048, Feira de frutas e outros, sem internet")),
        ActionInfo("weather", k("Previsão do tempo"), Ic.cloudSun, gFg, k("As próximas horas e a semana")),
        ActionInfo("calc", k("Calculadora"), Ic.calculator, gFg),
        ActionInfo("timer", k("Timer e cronômetro"), Ic.timer, gFg),
        ActionInfo("sounds", k("Sons para dormir"), Ic.waves, gFg, k("Chuva, mar, vento e ventilador")),
        ActionInfo("lamp", k("Luminária"), Ic.lamp, gFg, k("A TV vira uma luz suave")),
        ActionInfo("paste", k("Colar"), Ic.clipboard, gFg, k("Põe no campo aberto o texto copiado no celular")),
        ActionInfo("notices", k("Notificações"), Ic.bell, gFg),
        ActionInfo("screensaver", k("Proteção de tela"), Ic.film, gFg),
        ActionInfo("theme", k("Próximo tema"), Ic.palette, gFg),
        ActionInfo("light", k("Alternar claro e escuro"), Ic.sun, gFg),
        ActionInfo("nextphoto", k("Próximo papel de parede"), Ic.shuffle, gFg),
        ActionInfo("off", k("Desligar a tela"), Ic.power, gTv),
        ActionInfo("reboot", k("Reiniciar a TV"), Ic.refresh, gTv),
        ActionInfo("black", k("Tela preta com o som ligado"), Ic.eyeOff, gTv, k("Para ouvir música sem luz. Qualquer botão traz a imagem de volta")),
        ActionInfo("sleep", k("Adormecer"), Ic.moonStars, gTv, k("15, 30, 60 ou 90 minutos")),
        ActionInfo("warm", k("Luz quente"), Ic.sunrise, gTv, k("Reduz o azul da imagem à noite")),
        ActionInfo("dim", k("Escurecer a imagem"), Ic.moon, gTv),
        ActionInfo("volume", k("Volume"), Ic.volume, gTv),
        ActionInfo("volup", k("Aumentar o volume"), Ic.volume, gTv),
        ActionInfo("voldown", k("Diminuir o volume"), Ic.volumeLow, gTv),
        ActionInfo("mute", k("Mudo"), Ic.mute, gTv),
        ActionInfo("screenshot", k("Capturar a tela"), Ic.frame, gTv, k("A imagem fica guardada na TV e abre pelo celular")),
        ActionInfo("net", k("Internet e Wi-Fi"), Ic.wifi, gTv, k("Mostra a conexão e abre as redes")),
        ActionInfo("wifi", k("Ligar ou desligar o Wi-Fi"), Ic.wifi, gTv),
        ActionInfo("bt", k("Bluetooth"), Ic.headphones, gTv, k("Conectar um fone, uma caixa ou um controle, e trocar de um para outro, por cima do que estiver passando")),
        ActionInfo("bluetooth", k("Ligar ou desligar o Bluetooth"), Ic.bluetooth, gTv),
        ActionInfo("clean", k("Liberar memória"), Ic.broom, gTv),
        ActionInfo("speed", k("Medir a internet"), Ic.gauge, gTv),
        ActionInfo("tvsettings", k("Ajustes originais da TV"), Ic.wrench, gTv),
        ActionInfo("tvpicture", k("Ajustes originais de imagem"), Ic.sun, gTv),
        ActionInfo("tvsound", k("Ajustes originais de som"), Ic.volume, gTv),
        ActionInfo("play", k("Tocar ou pausar"), Ic.play, gMedia),
        ActionInfo("rew", k("Retroceder"), Ic.undo, gMedia),
        ActionInfo("ff", k("Avançar"), Ic.refresh, gMedia),
        ActionInfo("next", k("Próxima faixa"), Ic.next, gMedia),
        ActionInfo("prev", k("Faixa anterior"), Ic.prev, gMedia),
        ActionInfo("none", k("Não fazer nada"), Ic.prohibit, gNav, k("Desativa o botão")),
    )
    private val byId = fixed.associateBy { it.id }

    fun info(hub: Hub, id: String): ActionInfo {
        byId[id]?.let { return it.copy(title = t(it.title)) }
        val conf = hub.store.now
        val (kind, arg) = id.substringBefore(':') to id.substringAfter(':', "")
        return when (kind) {
            "app" -> ActionInfo(id, hub.apps.labelOf(arg), Ic.apps, "app")
            "input" -> ActionInfo(id, hub.apps.inputs.value.firstOrNull { it.id == arg }?.let { conf.nameOf(it) } ?: conf.names[id] ?: hub.apps.inputLabel(arg) ?: t("Entrada"), Ic.input, "input")
            "tool" -> com.fglauncher.app.ui.tools.thing(arg)?.let { ActionInfo(id, t(it.title), it.glyph, "tool", it.note) } ?: ActionInfo(id, t("Ferramentas"), Ic.wrench, "tool")
            "playing" -> ActionInfo(id, t("Tocando agora"), Ic.music, "", k("Aparece quando há música ou vídeo"))
            "macro" -> ActionInfo(id, conf.macros.firstOrNull { it.id == arg }?.name ?: t("Macro"), Ic.lightning, "macro")
            "cam" -> ActionInfo(id, conf.cameras.firstOrNull { it.id == arg }?.name ?: t("Câmera"), Ic.camera, "cam")
            "camfloat" -> ActionInfo(id, t("{0} flutuante", conf.cameras.firstOrNull { it.id == arg }?.name ?: t("Câmera")), Ic.camera, "cam")
            "learn" -> ActionInfo(id, conf.learned.firstOrNull { it.id == arg }?.title ?: t("Ajuste aprendido"), Ic.faders, "learn")
            "url" -> ActionInfo(id, t("Abrir {0}", arg.removePrefix("https://").take(28)), Ic.globe, "url")
            "http" -> ActionInfo(id, t("Chamar {0}", arg.substringAfter("//").take(26)), Ic.link, "http")
            "sh" -> ActionInfo(id, t("Comando: {0}", arg.take(26)), Ic.terminal, "sh")
            "key" -> ActionInfo(id, t("Tecla {0}", Keys.nameOf(arg.toIntOrNull() ?: 0)), Ic.keyboard, "key")
            "five" -> ActionInfo(id, conf.fives.firstOrNull { it.id == arg }?.name?.ifEmpty { null } ?: t("Painel de cinco funções"), Ic.move, "five")
            Keymap.FACTORY -> ActionInfo(id, t("O que o botão já fazia"), Ic.undo, "")
            "text" -> ActionInfo(id, t("Digitar \"{0}\"", arg.take(20)), Ic.keyboard, "text")
            "tap" -> ActionInfo(id, t("Tocar no ponto {0}", arg), Ic.cursorClick, "tap")
            "wait" -> ActionInfo(id, t("Esperar {0} ms", arg), Ic.hourglass, "wait")
            else -> ActionInfo(id, id, Ic.lightning, "")
        }
    }

    /** @param alone ninguém apertou nada: é a TV que acabou de ligar. O que a desligaria ou reiniciaria fica de fora, ou ela não sairia disso. */
    fun run(hub: Hub, id: String, alone: Boolean = false) { hub.scope.launch { perform(hub, id, 0, alone) } }

    private suspend fun perform(hub: Hub, id: String, depth: Int, alone: Boolean = false) {
        if (hub.pact.refused) return
        if (alone && !id.startsWith("macro:") && com.fglauncher.app.core.Power.cuts(id, hub.store.now.macros)) { android.util.Log.w("FG", "$id não se faz sozinho com a TV ligando"); return }
        val app = hub.app
        val tv = hub.tv
        val helper = HelperService.instance
        val audio = app.getSystemService(AudioManager::class.java)
        val arg = id.substringAfter(':', "")
        when (id.substringBefore(':')) {
            "home" -> home(app)
            "back" -> helper?.back() ?: tv.sh("input keyevent 4") ?: needHelper(hub)
            "recents" -> helper?.recents() ?: tv.sh("input keyevent 187") ?: needHelper(hub)
            "last" -> hub.apps.previous()?.let { run(hub, "app:$it") } ?: hub.toast(t("Nenhum aplicativo aberto antes deste"))
            "closeapp" -> if (MainActivity.visible) hub.toast(t("Nenhum aplicativo aberto para fechar")) else helper?.front?.takeIf { it != tv.me }?.let { pkg -> home(app); delay(400); hub.apps.stop(pkg) } ?: home(app)
            "pointer" -> helper?.togglePointer() ?: needHelper(hub)
            "zoom" -> helper?.zoom?.toggle() ?: needHelper(hub)
            "panel" -> panel(hub)
            "five" -> Overs.five(hub, arg)
            "strip" -> Overs.strip(hub)
            "stats" -> hub.nerd.toggle()
            "black" -> Overs.black(hub)
            "search" -> show(hub, Place.SEARCH)
            "apps" -> show(hub, Place.APPS)
            "ambient" -> show(hub, Place.AMBIENT)
            "settings" -> show(hub, Place.SETTINGS)
            "phone" -> show(hub, Place.PHONE)
            "speed" -> show(hub, Place.SPEED)
            "notices" -> panel(hub)
            "cameras" -> com.fglauncher.app.ui.CameraActivity.open(app)
            "cine" -> hub.cine.state.value.let { s ->
                when {
                    s.phone == null && s.where == CineWhere.NONE -> { if (!MainActivity.visible) { home(app); delay(700) }; hub.events.emit(UiEvent.Show { close -> com.fglauncher.app.ui.CineSheet(hub, close) }) }
                    s.where == CineWhere.NONE -> hub.cine.open(if (Floats.can(hub)) CineWhere.FLOAT else CineWhere.FULL)
                    s.where == CineWhere.FLOAT -> hub.cine.open(CineWhere.FULL)
                    else -> hub.cine.close()
                }
            }
            "desktop" -> com.fglauncher.app.desk.Desk.enter(hub, arg)
            "trackpad" -> { if (com.fglauncher.app.remote.Front.now !is com.fglauncher.app.desk.DesktopActivity && !MainActivity.visible) { home(app); delay(700) }; hub.events.emit(UiEvent.Show { close -> com.fglauncher.app.ui.PadSheet(hub, close) }) }
            "tools" -> com.fglauncher.app.ui.tools.ToolsActivity.open(app)
            "games", "calc", "timer", "sounds", "lamp", "weather" -> com.fglauncher.app.ui.tools.ToolsActivity.open(app, id)
            "tool" -> com.fglauncher.app.ui.tools.ToolsActivity.open(app, arg)
            "files" -> com.fglauncher.app.ui.FilesActivity.open(app)
            "player" -> com.fglauncher.app.ui.PlayerActivity.nowPlaying(app)
            "listen" -> com.fglauncher.app.remote.ListenActivity.toggle(app)
            "channels" -> com.fglauncher.app.ui.ChannelsActivity.open(app)
            "screensaver" -> if (MainActivity.visible) hub.events.emit(UiEvent.Calm) else { hub.calmAt = android.os.SystemClock.elapsedRealtime(); home(app, reset = false) }
            "theme" -> hub.store.edit { c -> val i = Themes.all.indexOfFirst { it.id == c.theme }; c.withTheme(Themes.all[(i + 1) % Themes.all.size].id) }
            "light" -> hub.store.edit { c -> c.copy(light = if (c.light == LightMode.LIGHT) LightMode.DARK else LightMode.LIGHT) }
            "nextphoto" -> if (hub.store.now.ambient == AmbientKind.LIVING) hub.store.edit { c -> val i = com.fglauncher.app.ui.livings.indexOfFirst { it.id == c.living }; c.copy(living = com.fglauncher.app.ui.livings[(i + 1) % com.fglauncher.app.ui.livings.size].id) }
                else { hub.store.edit { (if (it.ambient == AmbientKind.PHOTO) it else it.turning(180)).copy(ambient = AmbientKind.PHOTO, photoPinned = "") }; val before = hub.photos.now.value; val new = hub.photos.next(); if (new == null || new == before) hub.toast(t("A foto não pôde ser baixada. Confira a internet da TV.")) }
            "off" -> if (!tv.screenOff()) needHelper(hub)
            "reboot" -> if (!tv.reboot()) helper?.powerDialog() ?: needShell(hub)
            "sleep" -> if (arg.isEmpty()) hub.sleep.cycle().let { m -> hub.toast(if (m == 0) t("Adormecer desligado") else t("A TV desliga em {0} minutos", m)) } else hub.sleep.start(arg.toIntOrNull() ?: 0)
            "warm" -> filter(hub) { c -> c.copy(warmth = arg.toIntOrNull() ?: if (c.warmth > 0) 0 else 45) }
            "dim" -> filter(hub) { c -> c.copy(dim = arg.toIntOrNull() ?: if (c.dim > 0) 0 else 35) }
            // Na tela inicial, a barra da TV some logo e nem sempre aparece: no painel rápido, a barra do volume já abre em foco e obedece às setas.
            "volume" -> if (MainActivity.visible) { aim = "volume"; panel(hub) } else audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
            "volup" -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            "voldown" -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            "mute" -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
            "screenshot" -> screenshot(hub)
            "wifi" -> (tv.read(Space.GLOBAL, "wifi_on") == "0").let { on -> if (!hub.net.setWifi(on)) needShell(hub) else hub.toast(if (on) t("Wi-Fi ligado") else t("Wi-Fi desligado")) }
            "bluetooth" -> (tv.read(Space.GLOBAL, "bluetooth_on") == "0").let { on -> if (tv.sh("cmd bluetooth_manager ${if (on) "enable" else "disable"}") == null) needShell(hub) else hub.toast(if (on) t("Bluetooth ligado") else t("Bluetooth desligado")) }
            "clean" -> hub.apps.clean().let { mb -> hub.toast(if (mb > 0) t("{0} MB de memória liberados", mb) else t("A memória já estava livre")) }
            "bt" -> over(hub) { close -> com.fglauncher.app.ui.settings.BluetoothSheet(hub, close, away = close) }
            "tvsettings" -> tv.openSettings()
            "tvpicture" -> Original.show(hub, Original.Menu.PICTURE)
            "tvsound" -> Original.show(hub, Original.Menu.SOUND)
            "net" -> if (tv.access.value.hasShell && android.os.Build.VERSION.SDK_INT >= 30) { if (!MainActivity.visible) { home(app); delay(700) }; hub.events.emit(UiEvent.Show { close -> com.fglauncher.app.ui.settings.WifiSheet(hub, close) }) }
                else tv.open(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)) || tv.openSettings(android.provider.Settings.ACTION_WIRELESS_SETTINGS)
            "play" -> media(hub, audio, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            "rew" -> media(hub, audio, KeyEvent.KEYCODE_MEDIA_REWIND)
            "ff" -> media(hub, audio, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
            "next" -> media(hub, audio, KeyEvent.KEYCODE_MEDIA_NEXT)
            "prev" -> media(hub, audio, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            "none" -> Unit
            "app" -> if (arg in hub.store.now.locked && hub.store.now.pinHash.isNotEmpty()) unlock(hub, arg) else if (!hub.apps.launch(arg)) hub.toast(t("Este aplicativo não está mais instalado"))
            "input" -> if (!openInput(hub, arg)) hub.toast(t("Esta entrada não está mais nesta TV"))
            "cam" -> com.fglauncher.app.ui.CameraActivity.open(app, arg)
            "camfloat" -> hub.store.now.cameras.firstOrNull { it.id == arg }?.let { helper?.floatCamera(it) ?: needHelper(hub) }
            "learn" -> hub.store.now.learned.firstOrNull { it.id == arg }?.let { Learner.advance(hub, it) }
            "macro" -> if (depth < 4) hub.store.now.macros.firstOrNull { it.id == arg }?.steps?.forEach { step -> perform(hub, step, depth + 1, alone); if (!step.startsWith("wait:")) delay(120) }
            "wait" -> delay(arg.toLongOrNull()?.coerceIn(0, 60_000) ?: 0)
            "url" -> if (!tv.open(Intent(Intent.ACTION_VIEW, Uri.parse(arg)))) hub.toast(t("Nenhum aplicativo abre este endereço"))
            "http" -> webhook(hub, arg)
            "sh" -> tv.sh(arg)?.let { if (it.isNotBlank()) hub.toast(it.take(120)) } ?: needShell(hub)
            "key" -> hub.phone.key(arg.toIntOrNull() ?: 0).let { if (!it) needShell(hub) }
            "text" -> typeText(hub, arg)
            "paste" -> {
                val v = Clip.latest(hub)
                // O painel rápido acabou de fechar: o campo do aplicativo precisa de um instante para retomar o foco.
                if (v == null) hub.toast(t("Nada copiado ainda. Copie um texto no celular conectado.")) else { delay(420); if (!Clip.paste(hub, v)) hub.toast(Clip.why(hub)) }
            }
            "tap" -> arg.split(',').mapNotNull { it.trim().toFloatOrNull() }.takeIf { it.size == 2 }?.let { (x, y) -> helper?.tap(x, y) ?: tv.sh("input tap ${x.toInt()} ${y.toInt()}") }
        }
    }

    /**
     * Traz o launcher para a frente. Com [reset], volta ao começo, como o botão Início: sem essa marca, ele reapareceria na tela
     * em que estava, e quem apertasse Início dentro dos ajustes continuaria nos ajustes.
     */
    fun home(app: Context, reset: Boolean = true) = app.startActivity(Intent(app, MainActivity::class.java).apply { if (reset) { action = Intent.ACTION_MAIN; addCategory(Intent.CATEGORY_HOME) } }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP))

    /** Abre um lugar do launcher, mesmo que outro aplicativo esteja na frente. */
    fun show(hub: Hub, place: Place) {
        hub.pending.value = place
        if (!MainActivity.visible) home(hub.app, reset = false)
    }

    /** O bloco do painel rápido que deve começar em foco na próxima vez que ele abrir. */
    internal var aim: String? = null

    /** Uma janela do launcher onde a pessoa estiver: dentro dele, como as outras; por cima de um jogo ou de um aplicativo, sem sair dali. */
    private suspend fun over(hub: Hub, content: @androidx.compose.runtime.Composable (close: () -> Unit) -> Unit) {
        val s = HelperService.instance
        if (!MainActivity.visible && s != null) return s.float(content)
        if (!MainActivity.visible) { home(hub.app); delay(700) }
        hub.events.emit(UiEvent.Show { close -> content(close) })
    }

    private suspend fun panel(hub: Hub) {
        if (MainActivity.visible) hub.events.emit(UiEvent.Open(Place.CENTRAL))
        else HelperService.instance?.togglePanel() ?: show(hub, Place.CENTRAL)
    }

    private fun filter(hub: Hub, change: (com.fglauncher.app.core.Config) -> com.fglauncher.app.core.Config) {
        hub.store.edit(change)
        if (HelperService.instance == null) needHelper(hub)
    }

    private suspend fun media(hub: Hub, audio: AudioManager, key: Int) {
        val was = audio.isMusicActive
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
        // Na tela inicial, sem nada tocando, o botão parecia não funcionar.
        if (!was && MainActivity.visible) { delay(900); if (!audio.isMusicActive && Notices.playing.value == null) hub.toast(t("Nada tocando agora")) }
    }

    /** Um aplicativo trancado pede o código também quando quem o abre é um botão do controle. */
    private suspend fun unlock(hub: Hub, pkg: String) {
        if (!MainActivity.visible) { home(hub.app); delay(700) }
        hub.events.emit(UiEvent.Show { close ->
            val m = com.fglauncher.app.ui.kit.LocalModals.current
            androidx.compose.runtime.LaunchedEffect(Unit) { close(); com.fglauncher.app.ui.openApp(hub, m, pkg) }
        })
    }

    /** Onde ficam as capturas de tela. */
    fun shots(app: Context) = java.io.File(app.getExternalFilesDir(null), "capturas").apply { mkdirs() }

    private suspend fun screenshot(hub: Hub) {
        Overs.clear()
        val file = java.io.File(shots(hub.app), "tela-${System.currentTimeMillis()}.png")
        val done = hub.tv.sh("screencap -p ${Tv.quote(file.path)} && echo ok")?.contains("ok") == true || HelperService.instance?.screenshot(file) == true
        hub.toast(if (done) t("Captura guardada. Baixe pelo celular em \"Usar o celular\".") else t("Esta TV não permitiu a captura"))
    }

    suspend fun typeText(hub: Hub, text: String, finish: Boolean = false): Boolean {
        if (withContext(Dispatchers.IO) { HelperService.instance?.typeText(text, finish) == true }) return true
        return keys(hub, text)
    }

    /**
     * O último recurso: a conexão avançada aperta as letras uma a uma, como um teclado. Alcança até aplicativos com teclado
     * próprio na tela, mas só sabe letras sem acento.
     */
    suspend fun keys(hub: Hub, text: String): Boolean {
        if (!hub.tv.access.value.hasShell) return false
        val plain = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").filter { it.code in 32..126 }
        if (plain.isEmpty()) return false
        val out = hub.tv.sh("input text ${Tv.quote(plain.replace(" ", "%s"))}") ?: return false
        return "Exception" !in out && "Error" !in out
    }

    private suspend fun webhook(hub: Hub, arg: String) {
        val method = arg.substringBefore(' ').uppercase()
        val rest = if (method in setOf("GET", "POST", "PUT")) arg.substringAfter(' ') else arg
        val url = rest.substringBefore(" | ")
        val body = rest.substringAfter(" | ", "")
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                Http.open(url, emptyMap()).run {
                    requestMethod = if (method in setOf("POST", "PUT")) method else "GET"
                    if (body.isNotEmpty()) { doOutput = true; setRequestProperty("Content-Type", if (body.startsWith("{")) "application/json" else "text/plain"); outputStream.use { it.write(body.toByteArray()) } }
                    responseCode.also { disconnect() } in 200..299
                }
            }.getOrDefault(false)
        }
        if (!ok) hub.toast(t("O endereço não respondeu"))
    }

    fun openInput(hub: Hub, inputId: String): Boolean {
        val any = Intent(Intent.ACTION_VIEW, TvContract.Channels.CONTENT_URI)
        if (inputId == com.fglauncher.app.data.Inputs.CHANNELS) return hub.tv.open(any) || hub.apps.inputs.value.firstOrNull { it.id == inputId }?.joined?.any { openInput(hub, it.id) } == true
        val manager = hub.app.getSystemService(TvInputManager::class.java)
        val info = runCatching { manager?.getTvInputInfo(inputId) }.getOrNull()
        return (info != null && hub.tv.open(inputIntent(inputId, info.isPassthroughInput))) || hub.tv.open(Intent("com.android.tv.action.VIEW_INPUTS"))
    }

    /** Para onde vai uma entrada: a de cabo abre direto; a de canais abre o aplicativo de TV do aparelho, que costuma voltar ao último canal visto. */
    fun inputIntent(inputId: String, passthrough: Boolean) = Intent(Intent.ACTION_VIEW, if (passthrough) TvContract.buildChannelUriForPassthroughInput(inputId) else TvContract.buildChannelsUriForInput(inputId))

    fun needHelper(hub: Hub) = hub.toast(if (com.fglauncher.app.BuildConfig.LEVE) t("Isto só existe na edição completa do FG Launcher") else t("Ligue o \"Assistente do controle\" em Ajustes, Controle e botões"))
    fun needShell(hub: Hub) = hub.toast(t("Esta TV só permite isso pela conexão avançada, em Ajustes, Avançado"))
}
