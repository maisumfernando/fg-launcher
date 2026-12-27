package com.fglauncher.app.system

import android.content.Intent
import android.content.pm.PackageManager
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.os.Build
import android.provider.Settings
import com.fglauncher.app.Hub

/**
 * O que este aparelho tem. O launcher roda em TVs de muitas marcas, em caixinhas e em projetores, e um menu que não leva a nada só confunde: o que
 * depende de uma peça que falta não aparece. Tudo é perguntado ao Android, sem lista de modelos; na dúvida, o menu fica.
 */
class Device(private val hub: Hub) {
    private val pm = hub.app.packageManager
    private fun has(feature: String) = runCatching { pm.hasSystemFeature(feature) }.getOrDefault(true)

    val wifi by lazy { has(PackageManager.FEATURE_WIFI) }
    val bluetooth by lazy { has(PackageManager.FEATURE_BLUETOOTH) }
    /** Liga e desliga os outros aparelhos pelo cabo. Caixinhas também têm: é por ele que elas ligam a TV. */
    val cec by lazy { Build.VERSION.SDK_INT < 34 && inputs || has("android.hardware.hdmi.cec") || known("hdmi_control_enabled") }
    private fun known(key: String) = runCatching { Settings.Global.getString(hub.app.contentResolver, key) }.getOrNull() != null

    private fun list(): List<TvInputInfo> = runCatching { hub.app.getSystemService(TvInputManager::class.java)?.tvInputList }.getOrNull().orEmpty()
    /** Entradas de cabo, que só uma televisão ou um projetor com essas portas tem. */
    val inputs get() = list().any { it.isPassthroughInput }
    /** Antena ou TV a cabo dentro do próprio aparelho. */
    val tuner get() = list().any { !it.isPassthroughInput && it.type == TvInputInfo.TYPE_TUNER && runCatching { pm.getApplicationInfo(it.serviceInfo.packageName, 0).flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0 }.getOrDefault(false) }
    /** Uma caixinha ou um pino ligado a uma TV qualquer: os ajustes de imagem e de som são da TV, e ele não os alcança. */
    val box by lazy { !inputs && !tuner && Original.Menu.entries.all { Original.doors(hub, it, deep = false).isEmpty() } }
    /** Os da Amazon que ainda são Android por baixo. */
    val fire by lazy { has("amazon.hardware.fire_tv") && Build.MANUFACTURER.equals("Amazon", true) }

    /** Alguma tela da TV atende um destes pedidos? */
    fun opens(vararg actions: String) = actions.any { a -> doors.getOrPut(a) { runCatching { pm.resolveActivity(Intent(a), 0) != null }.getOrDefault(true) } }
    private val doors = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    /** Faz as perguntas demoradas longe da tela, antes de alguém abrir os Ajustes. */
    fun warm() { cec; box; sound; picture; wifi; bluetooth }
    val sound by lazy { Original.doors(hub, Original.Menu.SOUND, deep = false).isNotEmpty() || opens(Original.Menu.SOUND.generic) }
    val picture by lazy { Original.doors(hub, Original.Menu.PICTURE, deep = false).isNotEmpty() || opens(Original.Menu.PICTURE.generic) }

    /** Esta função serve para alguma coisa aqui? */
    fun offers(action: String): Boolean = when (action) { "wifi" -> wifi; "bluetooth", "bt" -> bluetooth; "tvsound" -> sound; "tvpicture" -> picture; else -> true }
}
