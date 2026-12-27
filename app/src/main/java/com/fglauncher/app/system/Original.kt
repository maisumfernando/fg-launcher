package com.fglauncher.app.system

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.provider.Settings
import com.fglauncher.app.Hub
import com.fglauncher.app.core.k
import kotlinx.coroutines.delay

/**
 * As telas de imagem e de som da própria TV. Cada fabricante guarda as suas num canto, com um nome que muda de modelo para modelo, e o
 * Android só garante uma tela genérica de "Tela e som". Em vez de adivinhar um nome, o launcher pergunta à TV: acha quem atende a tela
 * de imagem, procura no mesmo aplicativo a irmã dela que trata de som e só cai na genérica se não houver nenhuma.
 */
object Original {
    enum class Menu(val id: String, val title: String, val names: Regex, val not: Regex, val actions: List<String>, val generic: String) {
        SOUND("som", k("Ajustes originais de som"), Regex("sound|audio|som", RegexOption.IGNORE_CASE), Regex("record|search|bluetooth|output|delay|sync|description|guid|wizard|test|picker|ringtone|system.?sound|dialog|earc|spdif|passthrough", RegexOption.IGNORE_CASE),
            listOf("com.tcl.settings.SOUND", "com.tcl.settings.action.SOUND", "com.tcl.settings.VIEW_SOUND_SETTINGS", "com.tcl.tv.settings.SOUND", "android.settings.TV_SOUND_SETTINGS", "com.android.tv.settings.SOUND"), Settings.ACTION_SOUND_SETTINGS),
        PICTURE("imagem", k("Ajustes originais de imagem"), Regex("picture|imagem|image", RegexOption.IGNORE_CASE), Regex("record|search|wizard|test|picker|viewer|crop|wall|dialog|calib|reset|picture.?in|access|permission|account|avatar", RegexOption.IGNORE_CASE),
            listOf("com.tcl.settings.PICTURE", "android.settings.TV_PICTURE_SETTINGS", "com.android.tv.settings.PICTURE"), Settings.ACTION_DISPLAY_SETTINGS),
    }

    /** Os aplicativos em que os fabricantes costumam pôr os ajustes de imagem e de som. */
    private val HOMES = listOf("com.tcl.settings", "com.tcl.tvsettings", "com.tcl.tv.settings", "com.android.tv.settings", "com.android.settings", "com.mediatek.wwtv.setting", "com.mediatek.tv.settings", "com.sony.dtv.settings", "org.droidtv.settings", "com.droidlogic.tv.settings", "com.hisense.settings", "com.xiaomi.mitv.settings", "com.skyworth.settings")

    /** Uma tela da TV que se pode abrir. [sure] é a que o fabricante mesmo anuncia, por uma ação com nome. */
    class Door(val at: ComponentName, val label: String, val sure: Boolean)

    private fun open(a: ActivityInfo) = a.exported && a.enabled && a.applicationInfo.enabled && a.permission.isNullOrEmpty()

    /** Todas as telas que podem ser a procurada, da mais provável para a menos. */
    fun doors(hub: Hub, m: Menu): List<Door> {
        val pm = hub.app.packageManager
        fun door(a: ActivityInfo, sure: Boolean) = Door(ComponentName(a.packageName, a.name), runCatching { a.loadLabel(pm).toString() }.getOrDefault("").ifBlank { a.name.substringAfterLast('.') }, sure)
        val said = m.actions.mapNotNull { runCatching { pm.resolveActivity(Intent(it), 0)?.activityInfo }.getOrNull() }.filter(::open)
        // A irmã mora com a tela do outro assunto: quem tem PictureActivity costuma ter SoundActivity.
        val near = Menu.entries.flatMap { it.actions }.mapNotNull { runCatching { pm.resolveActivity(Intent(it), 0)?.activityInfo?.packageName }.getOrNull() }
        val rest = (near + HOMES).distinct().flatMap { pkg ->
            runCatching { pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES).activities }.getOrNull().orEmpty().filter { a -> val n = a.name.substringAfterLast('.'); open(a) && m.names.containsMatchIn(n) && !m.not.containsMatchIn(n) }
                // "SoundActivity" antes de "AdvancedSoundEffectActivity": o menu principal tem o nome mais curto.
                .sortedBy { it.name.substringAfterLast('.').length }
        }
        return (said.map { door(it, true) } + rest.map { door(it, false) }).distinctBy { it.at }
    }

    private fun go(hub: Hub, c: ComponentName) = hub.tv.open(Intent(Intent.ACTION_MAIN).setComponent(c))

    /** Abre a tela que a pessoa ensinou, a que a TV anuncia ou a mais provável. Verdadeiro quando é mesmo a da TV, e não a genérica. */
    suspend fun show(hub: Hub, m: Menu): Boolean {
        hub.store.now.screens[m.id]?.let(ComponentName::unflattenFromString)?.let { if (go(hub, it)) return true }
        for (d in doors(hub, m)) if (go(hub, d.at)) return true
        // Em alguns modelos da TCL, a tela é uma janela desenhada por um serviço dela, e não uma atividade.
        if (window(hub, m)) return true
        // Do Android 12 em diante, algumas TVs juntam as duas numa tela só, e só respondem pelo nome de uma delas.
        if (!hub.tv.open(Intent(m.generic)) && !hub.tv.open(Intent(if (m == Menu.SOUND) Settings.ACTION_DISPLAY_SETTINGS else Settings.ACTION_SOUND_SETTINGS))) hub.tv.openSettings()
        return false
    }

    private suspend fun window(hub: Hub, m: Menu): Boolean {
        val ask = Intent("com.tcl.settings.SHOW_WINDOW").putExtra("Type", if (m == Menu.SOUND) "sound" else "picture")
        val s = runCatching { hub.app.packageManager.queryIntentServices(Intent(ask.action), 0) }.getOrNull().orEmpty().map { it.serviceInfo }.firstOrNull { it.exported && it.permission.isNullOrEmpty() } ?: return false
        if (runCatching { hub.app.startService(ask.setComponent(ComponentName(s.packageName, s.name))) }.getOrNull() == null) return false
        // O serviço não responde se abriu. Se o launcher continua com o foco da tela, nada apareceu.
        delay(1_100)
        return com.fglauncher.app.remote.Front.now?.hasWindowFocus() != true
    }

    fun teach(hub: Hub, m: Menu, d: Door?) = hub.store.edit { it.copy(screens = if (d == null) it.screens - m.id else it.screens + (m.id to d.at.flattenToString())) }

    // ---- O painel e a tela inicial da TV ----

    /** As telas que são mesmo a inicial da TV, e não um painel do mesmo aplicativo. */
    fun homes(hub: Hub): Set<String> = names(hub, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
    /** Os aplicativos de ajustes desta TV: o que se abre a partir do painel dela, como a tela de Bluetooth, mora num deles. */
    fun settings(hub: Hub): Set<String> = (HOMES.filter { p -> runCatching { hub.app.packageManager.getApplicationInfo(p, 0).enabled }.getOrDefault(false) } +
        listOf(Settings.ACTION_SETTINGS, Settings.ACTION_BLUETOOTH_SETTINGS, Settings.ACTION_SOUND_SETTINGS, "com.google.android.intent.action.CONNECT_INPUT").mapNotNull { runCatching { hub.app.packageManager.resolveActivity(Intent(it), 0)?.activityInfo?.packageName }.getOrNull() }).filterTo(HashSet()) { it != "android" && it != hub.app.packageName }
    /** O painel que a TV abre com o botão de configurações rápidas ou de notificações. */
    fun panels(hub: Hub): Set<String> = PANELS.flatMap { names(hub, Intent(it)) }.toSet()

    private fun names(hub: Hub, i: Intent) = runCatching { hub.app.packageManager.queryIntentActivities(i, PackageManager.MATCH_ALL).filter { it.activityInfo.packageName != hub.app.packageName }.flatMap { listOfNotNull(it.activityInfo.name, it.activityInfo.targetActivity) }.toSet() }.getOrDefault(emptySet())
    private val PANELS = listOf("com.android.tv.action.OPEN_NOTIFICATIONS_PANEL", "com.google.android.apps.tv.launcherx.DASHBOARD", "com.tcl.settings.action.QUICKSETTINGS")
}
