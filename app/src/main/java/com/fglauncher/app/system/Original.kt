package com.fglauncher.app.system

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.Settings
import com.fglauncher.app.Hub
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * As telas de imagem e de som da própria TV. Cada fabricante guarda as suas num canto, com um nome que muda de modelo para modelo, e o
 * Android só garante uma tela genérica de "Tela e som". Em vez de adivinhar, o launcher pergunta à TV quais telas ela tem e, no manifesto
 * do aplicativo delas, por qual ação cada uma se abre: as da TCL existem, aceitam ser chamadas pelo nome e se fecham na hora se a ação não
 * for a delas. Por isso nenhuma tentativa conta só por o Android ter aceitado o pedido: é preciso ver que a tela apareceu e ficou.
 */
object Original {
    enum class Menu(val id: String, val title: String, val names: Regex, val not: Regex, val actions: List<String>, val generic: String) {
        SOUND("som", k("Ajustes originais de som"), Regex("sound|audio|som", RegexOption.IGNORE_CASE), Regex("record|search|bluetooth|output|delay|sync|description|guid|wizard|test|picker|ringtone|system.?sound|dialog|earc|spdif|passthrough", RegexOption.IGNORE_CASE),
            listOf("com.android.tv.action.VIEW_SOUND_SETTINGS", "com.tcl.settings.SOUND", "com.tcl.settings.action.SOUND", "com.tcl.settings.VIEW_SOUND_SETTINGS", "com.tcl.tv.settings.SOUND", "android.settings.TV_SOUND_SETTINGS", "com.android.tv.settings.SOUND"), Settings.ACTION_SOUND_SETTINGS),
        PICTURE("imagem", k("Ajustes originais de imagem"), Regex("picture|imagem|image", RegexOption.IGNORE_CASE), Regex("record|search|wizard|test|picker|viewer|crop|wall|dialog|calib|reset|picture.?in|access|permission|account|avatar", RegexOption.IGNORE_CASE),
            listOf("com.android.tv.action.VIEW_PICTURE_SETTINGS", "com.tcl.settings.PICTURE", "android.settings.TV_PICTURE_SETTINGS", "com.android.tv.settings.PICTURE"), Settings.ACTION_DISPLAY_SETTINGS),
    }

    /** Os aplicativos em que os fabricantes costumam pôr os ajustes de imagem e de som. */
    private val HOMES = listOf("com.tcl.settings", "com.tcl.tvsettings", "com.tcl.tv.settings", "com.android.tv.settings", "com.android.settings", "com.mediatek.wwtv.setting", "com.mediatek.tv.settings", "com.sony.dtv.settings", "org.droidtv.settings", "com.droidlogic.tv.settings", "com.hisense.settings", "com.xiaomi.mitv.settings", "com.skyworth.settings") +
        // Na bancada, o aplicativo dos testes faz o papel do fabricante.
        if (com.fglauncher.app.BuildConfig.DEBUG) listOf("${com.fglauncher.app.BuildConfig.APPLICATION_ID}.test") else emptyList()

    /** Um jeito de abrir uma tela: o nome dela e a ação que o fabricante usa. Sem ação, só o nome. */
    data class Way(val at: ComponentName, val action: String?) {
        val text get() = "${at.flattenToString()}|${action.orEmpty()}"
        fun intent() = Intent(action).setComponent(at)
        companion object {
            /** O que foi guardado antes de haver ação não abre nada nas TVs que a exigem: é como se não houvesse. */
            fun of(t: String?): Way? = t?.takeIf { '|' in it }?.let { x -> ComponentName.unflattenFromString(x.substringBefore('|'))?.let { Way(it, x.substringAfter('|').ifEmpty { null }) } }
        }
    }

    /** Uma tela da TV que se pode abrir, e os jeitos de abri-la, do mais certo para o menos. [both] é a genérica do Android, a de "Tela e som". */
    class Door(val at: ComponentName, val label: String, val calls: List<String>, val both: Boolean) {
        val ways get() = (calls.map { Way(at, it) } + Way(at, null) + Way(at, Intent.ACTION_MAIN)).distinct()
    }

    private val BOTH = Regex("display.*sound|sound.*display|screen.*sound", RegexOption.IGNORE_CASE)
    /** O Android só entrega as telas ligadas. O campo que diz isso conta como ela nasceu, e não como está: há fabricantes que as ligam depois. */
    private fun open(a: ActivityInfo) = a.exported && a.applicationInfo.enabled && a.permission.isNullOrEmpty()

    /** Todas as telas que podem ser a procurada, da mais provável para a menos. Sem [deep], só diz quais existem, sem ler por onde se abrem. */
    fun doors(hub: Hub, m: Menu, deep: Boolean = true): List<Door> {
        val pm = hub.app.packageManager
        fun who(action: String) = runCatching { pm.resolveActivity(Intent(action), 0)?.activityInfo }.getOrNull()
        val said = LinkedHashMap<ComponentName, MutableList<String>>(); val found = LinkedHashMap<ComponentName, ActivityInfo>()
        for (x in m.actions) who(x)?.takeIf(::open)?.let { a -> ComponentName(a.packageName, a.name).let { said.getOrPut(it) { ArrayList() } += x; found.putIfAbsent(it, a) } }
        // A irmã mora com a tela do outro assunto: quem tem PictureActivity costuma ter SoundActivity.
        val near = Menu.entries.flatMap { it.actions }.mapNotNull { who(it)?.packageName }
        for (pkg in (near + HOMES).distinct()) {
            val list = runCatching { pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES).activities }.getOrNull().orEmpty().filter { a -> val n = a.name.substringAfterLast('.'); open(a) && m.names.containsMatchIn(n) && !m.not.containsMatchIn(n) }
            if (list.isEmpty()) continue
            val calls = if (deep) calls(hub, pkg) else emptyMap()
            // "SoundActivity" antes de "AdvancedSoundEffectActivity": o menu principal tem o nome mais curto.
            for (a in list.sortedBy { it.name.substringAfterLast('.').length }) ComponentName(a.packageName, a.name).let { at -> found.putIfAbsent(at, a); said.getOrPut(at) { ArrayList() }.let { l -> calls[a.name].orEmpty().forEach { if (it !in l) l += it } } }
        }
        return found.map { (at, a) ->
            val app = runCatching { a.applicationInfo.loadLabel(pm).toString() }.getOrDefault("")
            val label = runCatching { a.loadLabel(pm).toString() }.getOrDefault("").takeIf { it.isNotBlank() && it != app && '.' !in it } ?: at.className.substringAfterLast('.').removeSuffix("Activity").replace(Regex("(?<=[a-z])(?=[A-Z])"), " ")
            Door(at, label, said[at].orEmpty(), BOTH.containsMatchIn(at.className.substringAfterLast('.')))
        }.sortedBy { it.both }
    }

    /** As ações que cada tela de [pkg] atende, lidas do manifesto dele: é por elas que o próprio fabricante a chama. */
    private fun calls(hub: Hub, pkg: String): Map<String, List<String>> = known.getOrPut(pkg) { runCatching {
        val assets = hub.app.packageManager.getResourcesForApplication(pkg).assets; var out: Map<String, List<String>>? = null
        // Junto dos recursos do aplicativo vêm os do Android e os das bibliotecas dele, cada um com o seu manifesto.
        for (n in 1..16) { val x = runCatching { assets.openXmlResourceParser(n, "AndroidManifest.xml") }.getOrNull() ?: continue; out = x.use { read(it, pkg) }; if (out != null) break }
        out
    }.getOrNull().orEmpty() }
    private val known = java.util.concurrent.ConcurrentHashMap<String, Map<String, List<String>>>()

    private fun read(x: android.content.res.XmlResourceParser, pkg: String): Map<String, List<String>>? {
        fun name() = (0 until x.attributeCount).firstOrNull { x.getAttributeNameResource(it) == android.R.attr.name || x.getAttributeName(it) == "name" }?.let(x::getAttributeValue).orEmpty()
        val out = HashMap<String, MutableList<String>>(); var at = ""
        while (true) when (x.next()) {
            org.xmlpull.v1.XmlPullParser.END_DOCUMENT -> return out
            org.xmlpull.v1.XmlPullParser.START_TAG -> when (x.name) {
                "manifest" -> if (x.getAttributeValue(null, "package") != pkg) return null
                "activity", "activity-alias" -> at = name().let { if (it.startsWith(".")) pkg + it else if ('.' in it) it else "$pkg.$it" }
                "service", "receiver", "provider" -> at = ""
                "action" -> if (at.isNotEmpty()) name().let { if (it.isNotEmpty() && it != Intent.ACTION_MAIN) out.getOrPut(at) { ArrayList() } += it }
            }
        }
    }

    // ---- Abrir, e ver se abriu ----

    private var turn = 0
    /** Abre a tela que a pessoa ensinou, a que já funcionou aqui ou a mais provável. Verdadeiro quando é mesmo a da TV, e não a genérica. */
    suspend fun show(hub: Hub, m: Menu): Boolean {
        val mine = ++turn
        val doors = withContext(Dispatchers.IO) { doors(hub, m) }; val screens = hub.store.now.screens; val good = "${m.id}!"
        // Onde todas já recusaram duas vezes, não se faz a pessoa esperar por elas de novo. "Automático", na lista, recomeça a procura.
        val lost = screens["${m.id}?"]?.toIntOrNull() ?: 0
        val ways = (listOfNotNull(Way.of(screens[m.id])) + if (lost >= 2) emptyList() else listOfNotNull(Way.of(screens[good])) + doors.filter { !it.both }.take(5).flatMap { it.ways }).distinct()
        warm.clear(); late?.cancel(); late = hub.scope.launch { delay(1_400); hub.toast(t("Abrindo a tela da TV…")) }
        val t0 = SystemClock.uptimeMillis()
        try { for (w in ways) {
            // Uma TV que recusa todas não pode deixar a pessoa esperando: depois de um tempo, vai-se direto à tela do Android.
            if (SystemClock.uptimeMillis() - t0 > 7_500) break
            val f = land(hub, w.at.packageName) { hub.tv.open(w.intent()) }
            if (f == Fate.SHOWN && w.text != screens[m.id] && w.text != screens[good]) hub.store.edit { it.copy(screens = it.screens + (good to w.text) - "${m.id}?") }
            if (f != Fate.NOTHING || mine != turn) return true
            android.util.Log.i("FG", "${w.at.flattenToShortString()} ${w.action.orEmpty()}: não apareceu")
        }
        if (ways.isNotEmpty() && lost < 2) hub.store.edit { it.copy(screens = it.screens + ("${m.id}?" to "${lost + 1}")) }
        // Em alguns modelos da TCL, a tela é um painel desenhado por um serviço dela, e não uma atividade.
        for (i in drawn(hub)) if (land(hub, i.component!!.packageName) { runCatching { hub.app.startService(i) }.getOrNull() != null } != Fate.NOTHING || mine != turn) return true
        // Do Android 12 em diante, algumas TVs juntam as duas numa tela só, e só respondem pelo nome de uma delas.
        for (a in listOf(m.generic, if (m == Menu.SOUND) Settings.ACTION_DISPLAY_SETTINGS else Settings.ACTION_SOUND_SETTINGS, Settings.ACTION_SETTINGS)) if (land(hub, Intent(a).resolveActivity(hub.app.packageManager)?.packageName ?: a) { hub.tv.open(Intent(a)) } != Fate.NOTHING || mine != turn) return false
        } finally { if (mine == turn) late?.cancel() }
        hub.toast(t("Esta TV não deixou abrir a tela. Procure por ela nas configurações da TV"))
        return false
    }

    /** Abre só esta tela, por qualquer jeito que sirva, e guarda o que serviu. Falso quando nada apareceu. */
    suspend fun teach(hub: Hub, m: Menu, d: Door): Boolean {
        val mine = ++turn; warm.clear()
        for (w in d.ways) { if (land(hub, d.at.packageName) { hub.tv.open(w.intent()) } != Fate.NOTHING) { hub.store.edit { it.copy(screens = it.screens + (m.id to w.text)) }; return true }; if (mine != turn) return true }
        return false
    }
    fun forget(hub: Hub, m: Menu) = hub.store.edit { it.copy(screens = it.screens - m.id - "${m.id}!" - "${m.id}?") }
    fun taught(screens: Map<String, String>, m: Menu, d: Door) = Way.of(screens[m.id])?.at == d.at

    private fun drawn(hub: Hub): List<Intent> {
        val s = runCatching { hub.app.packageManager.queryIntentServices(Intent(PANEL), 0) }.getOrNull().orEmpty().map { it.serviceInfo }.firstOrNull { it.exported && it.permission.isNullOrEmpty() } ?: return emptyList()
        fun ask(type: String) = Intent(PANEL).setComponent(ComponentName(s.packageName, s.name)).putExtra("Type", type).putExtra("flag", "1")
        // O segundo é o que o botão de ajustes do controle dela pede: abre na página de imagem, com o som logo ao lado.
        return listOf(ask("device_display_sound"), ask("Settings"))
    }
    private const val PANEL = "com.tcl.settings.SHOW_WINDOW"

    private enum class Fate { NOTHING, PERHAPS, SHOWN }
    private val warm = HashSet<String>()
    private var late: kotlinx.coroutines.Job? = null
    /**
     * Pede uma tela e espera para ver se ela apareceu e ficou. Uma que se fecha sozinha tira o launcher da frente por um instante, ou por alguns
     * segundos se o aplicativo dela ainda ia começar, e devolve: só conta a que continua ali ou a que a pessoa já está usando. O primeiro pedido a um
     * aplicativo espera mais, porque ele ainda vai começar; pedir a tela seguinte cedo demais punha uma por cima da outra.
     */
    private suspend fun land(hub: Hub, pkg: String, ask: () -> Boolean): Fate {
        val me = hub.app.packageName; val old = HelperService.instance?.seen()?.takeIf { it.all.isNotEmpty() }; val screen = com.fglauncher.app.remote.Front.now
        // Sem nenhuma tela do launcher à vista e sem o assistente, não há como olhar: vale a palavra do Android.
        if (screen == null && old == null) return if (ask()) Fate.PERHAPS else Fate.NOTHING
        /** Nulo: nada mudou. Verdadeiro: uma janela nova, de outro aplicativo, está com as teclas. Falso: só se sabe que o launcher não está com elas. */
        fun away(): Boolean? {
            val now = if (old == null) null else HelperService.instance?.seen()
            if (now?.keys == null) return if (screen != null && !screen.hasWindowFocus()) false else null
            return if (now.keys in old!!.all || now.owner == me) null else now.owner != null
        }
        val t0 = SystemClock.uptimeMillis(); if (!ask()) return Fate.NOTHING
        val weak = Fluid.weak(hub.app); val patience = if (warm.add(pkg)) (if (weak) 5_500L else 3_600L) else if (weak) 2_800L else 1_800L; var since = 0L; var gone = 0L
        while (true) {
            delay(80); val now = SystemClock.uptimeMillis(); val out = away()
            if (out != null) {
                if (since == 0L) since = now; gone = 0L; late?.cancel()
                if (out && now - since > 700 || now - since > 4_500) return Fate.SHOWN
            } else {
                // Alguém apertou uma tecla depois de a tela aparecer: foi a pessoa que voltou. Sem o assistente, as teclas dadas lá fora não se veem.
                if (since > 0L && (now - since > 350 && Fluid.pressedSince(since + 200) || old == null && now - since > 1_500)) return Fate.PERHAPS
                // Apareceu e se fechou sozinha: esta não quis abrir, e não adianta esperar por ela.
                if (since > 0L) gone = now; since = 0L
                if (now - t0 > patience || gone > 0L && now - gone > 600) return Fate.NOTHING
            }
        }
    }

    // ---- O painel e a tela inicial da TV ----

    /** As telas que são mesmo a inicial da TV, e não um painel do mesmo aplicativo. */
    fun homes(hub: Hub): Set<String> = names(hub, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
    /** Abre a tela inicial da própria TV, para quem não quer o launcher. Falso, se ela não existe mais ou não se deixa abrir. */
    fun home(hub: Hub): Boolean = runCatching { hub.app.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0) }.getOrDefault(emptyList())
        // A de emergência, nos ajustes do Android, é uma tela preta que espera por outra; a da primeira configuração da TV recomeçaria tudo.
        .filter { it.activityInfo.packageName != hub.app.packageName && !it.activityInfo.name.endsWith("FallbackHome") && "setup" !in it.activityInfo.packageName }
        .sortedWith(compareByDescending<android.content.pm.ResolveInfo> { hub.tv.stock(it.activityInfo.packageName) }.thenByDescending { it.priority })
        .any { r -> runCatching { hub.app.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClassName(r.activityInfo.packageName, r.activityInfo.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }

    /** Os aplicativos de ajustes desta TV: o que se abre a partir do painel dela, como a tela de Bluetooth, mora num deles. */
    fun settings(hub: Hub): Set<String> = (HOMES.filter { p -> runCatching { hub.app.packageManager.getApplicationInfo(p, 0).enabled }.getOrDefault(false) } +
        listOf(Settings.ACTION_SETTINGS, Settings.ACTION_BLUETOOTH_SETTINGS, Settings.ACTION_SOUND_SETTINGS, "com.google.android.intent.action.CONNECT_INPUT").mapNotNull { runCatching { hub.app.packageManager.resolveActivity(Intent(it), 0)?.activityInfo?.packageName }.getOrNull() }).filterTo(HashSet()) { it != "android" && it != hub.app.packageName }
    /** O painel que a TV abre com o botão de configurações rápidas ou de notificações. */
    fun panels(hub: Hub): Set<String> = PANELS.flatMap { names(hub, Intent(it)) }.toSet()

    /** Os aplicativos que atendem o botão de voz: o escolhido na TV e o do Google. */
    fun voices(hub: Hub): Set<String> = (listOf("assistant", "voice_interaction_service").mapNotNull { runCatching { Settings.Secure.getString(hub.app.contentResolver, it) }.getOrNull()?.substringBefore('/')?.takeIf { p -> p.isNotBlank() } } +
        runCatching { hub.app.packageManager.queryIntentActivities(Intent(Intent.ACTION_ASSIST), 0).map { it.activityInfo.packageName } }.getOrDefault(emptyList()) + listOf("com.google.android.katniss").filter { p -> runCatching { hub.app.packageManager.getApplicationInfo(p, 0).enabled }.getOrDefault(false) })
        .filterTo(HashSet()) { it != hub.app.packageName && !hub.tv.stock(it) }

    private fun names(hub: Hub, i: Intent) = runCatching { hub.app.packageManager.queryIntentActivities(i, PackageManager.MATCH_ALL).filter { it.activityInfo.packageName != hub.app.packageName }.flatMap { listOfNotNull(it.activityInfo.name, it.activityInfo.targetActivity) }.toSet() }.getOrDefault(emptySet())
    private val PANELS = listOf("com.android.tv.action.OPEN_NOTIFICATIONS_PANEL", "com.google.android.apps.tv.launcherx.DASHBOARD", "com.tcl.settings.action.QUICKSETTINGS")
}
