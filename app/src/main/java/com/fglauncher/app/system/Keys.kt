package com.fglauncher.app.system

import android.accessibilityservice.AccessibilityService as Svc
import android.media.AudioManager
import android.os.Build
import android.view.KeyEvent
import com.fglauncher.app.Hub
import com.fglauncher.app.core.RemoteButton
import com.fglauncher.app.core.t

/** Os botões do controle: como se chamam e como fazer o papel de cada um. */
object Keys {
    /** Um botão com a marca de um aplicativo. */
    private class Brand(val name: String, vararg val apps: String)
    private val netflix = Brand("Netflix", "com.netflix.ninja")
    private val youtube = Brand("YouTube", "com.google.android.youtube.tv")
    private val prime = Brand("Prime Video", "com.amazon.amazonvideo.livingroom")
    private val globoplay = Brand("Globoplay", "com.globo.globotv")
    private val disney = Brand("Disney+", "com.disney.disneyplus")
    private val channel = Brand("TCL Channel", "com.tcl.channelplus", "com.tcl.waterfall.overseas")

    /**
     * Nos controles da TCL, os botões de aplicativo chegam com números que só a TCL usa, ou só com o sinal. Estes foram
     * publicados por donos dessas TVs. Servem para dar nome ao botão: quem manda é o que a pessoa escolher.
     */
    private val tclKeys = mapOf(4062 to netflix, 4065 to youtube, 4099 to prime, 4097 to globoplay, 4141 to disney, 4020 to channel)
    private val tclScans = mapOf(242 to netflix, 245 to youtube, 752 to prime, 586 to globoplay, 762 to disney, 227 to channel)
    private val tcl = Build.MANUFACTURER.contains("tcl", true) || Build.BRAND.contains("tcl", true)

    private fun brand(b: RemoteButton): Brand? = tclKeys[b.key] ?: if (tcl && (b.key == 0 || b.key > 1_000)) tclScans[b.scan] else null

    /** O aplicativo que este botão abria de fábrica, se der para saber. */
    fun factoryApp(hub: Hub, b: RemoteButton): String? = b.opens.ifEmpty { null } ?: brand(b)?.apps?.firstOrNull { p -> hub.app.packageManager.runCatching { getApplicationInfo(p, 0) }.isSuccess }

    fun nameOf(hub: Hub, b: RemoteButton): String = b.name.ifEmpty { null } ?: brand(b)?.name ?: b.opens.ifEmpty { null }?.let { hub.apps.labelOf(it) } ?: nameOf(b.key, b.scan)

    fun nameOf(code: Int, scan: Int = 0): String = common(code) ?: when {
        code == 0 -> if (scan == 0) t("Botão sem nome") else t("Botão {0}", scan)
        code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> t("Número {0}", code - KeyEvent.KEYCODE_0)
        else -> KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").let { n -> if (n.all { it.isDigit() }) t("Botão {0}", n) else n.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() } }
    }

    private fun common(code: Int): String? = when (code) {
        KeyEvent.KEYCODE_HOME -> t("Início"); KeyEvent.KEYCODE_BACK -> t("Voltar"); KeyEvent.KEYCODE_MENU -> "Menu"; KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> "OK"
        KeyEvent.KEYCODE_DPAD_UP -> t("Seta para cima"); KeyEvent.KEYCODE_DPAD_DOWN -> t("Seta para baixo"); KeyEvent.KEYCODE_DPAD_LEFT -> t("Seta para a esquerda"); KeyEvent.KEYCODE_DPAD_RIGHT -> t("Seta para a direita")
        KeyEvent.KEYCODE_VOLUME_UP -> t("Volume +"); KeyEvent.KEYCODE_VOLUME_DOWN -> t("Volume −"); KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_MUTE -> t("Mudo"); KeyEvent.KEYCODE_CHANNEL_UP -> t("Canal +"); KeyEvent.KEYCODE_CHANNEL_DOWN -> t("Canal −")
        KeyEvent.KEYCODE_PROG_RED -> t("Vermelho"); KeyEvent.KEYCODE_PROG_GREEN -> t("Verde"); KeyEvent.KEYCODE_PROG_YELLOW -> t("Amarelo"); KeyEvent.KEYCODE_PROG_BLUE -> t("Azul")
        KeyEvent.KEYCODE_TV_INPUT -> t("Entradas"); KeyEvent.KEYCODE_SETTINGS -> t("Ajustes"); KeyEvent.KEYCODE_INFO -> t("Informação"); KeyEvent.KEYCODE_GUIDE -> t("Guia"); KeyEvent.KEYCODE_BOOKMARK -> t("Favoritos")
        KeyEvent.KEYCODE_SEARCH -> t("Buscar"); KeyEvent.KEYCODE_ASSIST, KeyEvent.KEYCODE_VOICE_ASSIST -> t("Assistente de voz"); KeyEvent.KEYCODE_NOTIFICATION -> t("Notificações"); KeyEvent.KEYCODE_CAPTIONS -> t("Legendas"); KeyEvent.KEYCODE_ALL_APPS -> t("Todos os aplicativos")
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> t("Tocar ou pausar"); KeyEvent.KEYCODE_MEDIA_REWIND -> t("Retroceder"); KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> t("Avançar"); KeyEvent.KEYCODE_MEDIA_NEXT -> t("Próxima faixa"); KeyEvent.KEYCODE_MEDIA_PREVIOUS -> t("Faixa anterior")
        else -> null
    }

    /** Botões que todo controle tem. Chegam iguais de qualquer um, e por isso o sinal deles não importa. */
    fun plain(code: Int): Boolean = code != 0 && (common(code) != null || code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9)

    /** As teclas que se pode dar a outro botão, na ordem em que fazem falta num controle. */
    val roles = listOf(
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_MENU,
        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_NEXT,
        KeyEvent.KEYCODE_TV_INPUT, KeyEvent.KEYCODE_SETTINGS, KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_CAPTIONS, KeyEvent.KEYCODE_PROG_RED, KeyEvent.KEYCODE_PROG_GREEN, KeyEvent.KEYCODE_PROG_YELLOW, KeyEvent.KEYCODE_PROG_BLUE,
    )

    private val media = setOf(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
    private val arrows = mapOf(KeyEvent.KEYCODE_DPAD_UP to Svc.GLOBAL_ACTION_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN to Svc.GLOBAL_ACTION_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT to Svc.GLOBAL_ACTION_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT to Svc.GLOBAL_ACTION_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER to Svc.GLOBAL_ACTION_DPAD_CENTER, KeyEvent.KEYCODE_ENTER to Svc.GLOBAL_ACTION_DPAD_CENTER)

    /** O assistente consegue fazer o papel desta tecla sozinho, sem a conexão avançada. */
    fun easy(code: Int): Boolean = code in media || code == KeyEvent.KEYCODE_HOME || code == KeyEvent.KEYCODE_BACK || code in KeyEvent.KEYCODE_VOLUME_UP..KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_MUTE || code == KeyEvent.KEYCODE_SETTINGS || code in arrows && Build.VERSION.SDK_INT >= 33 || code == KeyEvent.KEYCODE_MENU && Build.VERSION.SDK_INT >= 36

    /** Faz o papel da tecla no aplicativo que estiver aberto. Devolve falso se a TV não deixou. */
    suspend fun send(hub: Hub, code: Int): Boolean {
        val h = HelperService.instance
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { hub.nerd.pressed(code) }
        when (code) {
            KeyEvent.KEYCODE_HOME -> { Actions.home(hub.app); return true }
            KeyEvent.KEYCODE_VOLUME_UP -> { Actions.run(hub, "volup"); return true }
            KeyEvent.KEYCODE_VOLUME_DOWN -> { Actions.run(hub, "voldown"); return true }
            KeyEvent.KEYCODE_VOLUME_MUTE -> { Actions.run(hub, "mute"); return true }
            KeyEvent.KEYCODE_BACK -> if (h != null) return h.back()
            KeyEvent.KEYCODE_SETTINGS -> if (h != null) { hub.tv.openSettings(); return true }
        }
        if (code in media) { hub.app.getSystemService(AudioManager::class.java).run { dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }; return true }
        if (h != null) {
            arrows[code]?.let { if (Build.VERSION.SDK_INT >= 33) return h.performGlobalAction(it) }
            if (code == KeyEvent.KEYCODE_MENU && Build.VERSION.SDK_INT >= 36 && h.performGlobalAction(Svc.GLOBAL_ACTION_MENU)) return true
        }
        return hub.tv.sh("cmd input keyevent $code || input keyevent $code") != null
    }

    /** Segura OK no aplicativo que estiver aberto: pela conexão avançada, como um controle de verdade; sem ela, o assistente pede o mesmo ao item em foco. */
    suspend fun hold(hub: Hub, code: Int): Boolean {
        if (hub.tv.access.value.hasShell && hub.tv.sh("input keyevent --longpress $code") != null) return true
        return code == KeyEvent.KEYCODE_DPAD_CENTER && HelperService.instance?.holdFocus() == true
    }

    /** O que o botão fazia de fábrica, depois de o launcher ter ficado com ele para contar os toques. */
    suspend fun factory(hub: Hub, b: RemoteButton) {
        factoryApp(hub, b)?.let { hub.apps.launch(it); return }
        if (b.key == 0 || !send(hub, b.key)) hub.toast(t("A TV não deixa devolver a função original deste botão"))
    }

    /** O toque simples continua fazendo o de sempre se só os outros toques forem escolhidos? */
    fun returns(hub: Hub, b: RemoteButton): Boolean = easy(b.key) || factoryApp(hub, b) != null || b.key != 0 && hub.tv.access.value.hasShell
}
