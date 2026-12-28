package com.fglauncher.app.system

import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.fglauncher.app.MainActivity
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.k
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** O que o launcher já tem licença para fazer nesta TV. */
data class Access(
    val write: Boolean = false,
    val secure: Boolean = false,
    val usage: Boolean = false,
    val overlay: Boolean = false,
    val notifications: Boolean = false,
    val helper: Boolean = false,
    /** O Android recusa o assistente e a leitura de avisos até a pessoa aceitar as "configurações restritas". */
    val restricted: Boolean = false,
    /** O launcher liga o assistente, e a TV o desmarca em seguida: a proteção do Android voltou a valer, como em toda instalação por arquivo no Android 14. */
    val held: Boolean = false,
    val home: Boolean = false,
    val shell: DebugShell.State = DebugShell.State.Off,
) {
    val hasShell: Boolean get() = shell is DebugShell.State.Ready
    val full: Boolean get() = write && secure && usage && notifications && helper
}

enum class Space(val id: String) { SYSTEM("system"), SECURE("secure"), GLOBAL("global") }

/** Leitura e escrita dos ajustes da TV. Usa sempre o caminho de menor privilégio que resolva. */
class Tv(private val app: Context, private val store: Store, private val scope: CoroutineScope) {
    private val shell = DebugShell(File(app.filesDir, "chave-depuracao"))
    private val state = MutableStateFlow(Access())
    val access: StateFlow<Access> = state
    private val resolver: ContentResolver get() = app.contentResolver
    val me: String get() = app.packageName

    /** Verdadeiro depois que a pessoa foi até a tela do assistente. Se voltou sem ele ligado, vale explicar o bloqueio. */
    @Volatile var askedHelper = false
    /** Instalado por um arquivo, e não por uma loja: do Android 13 em diante, o sistema guarda o assistente e os avisos até a pessoa aceitar. */
    internal var fromFile: Boolean = Build.VERSION.SDK_INT >= 33 && runCatching {
        app.packageManager.getInstallSourceInfo(app.packageName).packageSource in setOf(PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE, PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)
    }.getOrDefault(false)

    /**
     * Nesta TV, a chave do assistente se desliga sozinha até a pessoa autorizar: é a proteção do Android para aplicativos
     * instalados por arquivo. Saber disso antes evita que ela ligue a chave várias vezes sem entender por quê.
     */
    val guarded: Boolean get() = (fromFile || Build.VERSION.SDK_INT >= 33 && askedHelper) && !state.value.helper && !state.value.secure

    init {
        refresh()
        if (app.getSharedPreferences("placa", Context.MODE_PRIVATE).getBoolean("depuracao", false)) shut(developer = true)
        // Reconecta em silêncio se a pessoa já autorizou antes. Nunca pede autorização sozinho.
        scope.launch { if (File(app.filesDir, "chave-depuracao").exists()) connect(ask = false) }
    }

    fun refresh() = state.update {
        it.copy(
            write = runCatching { Settings.System.canWrite(app) }.getOrDefault(false),
            secure = app.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED,
            usage = hasUsage(),
            overlay = runCatching { Settings.canDrawOverlays(app) }.getOrDefault(false),
            notifications = Settings.Secure.getString(resolver, "enabled_notification_listeners").orEmpty().contains(me),
            helper = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().contains("$me/"),
            home = isHome(),
        ).let { a -> a.copy(restricted = fromFile && askedHelper && !a.helper, held = a.held && a.secure && !a.helper) }
    }

    /** Liga ou desliga o assistente sem sair do launcher. Só funciona quando a pessoa já liberou os ajustes protegidos. */
    fun setHelper(on: Boolean): Boolean = runCatching {
        if (!state.value.secure) return false
        val mine = "$me/${HelperService::class.java.name}"
        val others = withHelper(mine).split(':').filter { it != mine }
        Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, (if (on) others + mine else others).joinToString(":"))
        if (on) Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        store.edit { it.copy(helperOn = on) }
        refresh()
        true
    }.getOrDefault(false)

    /** Algumas TVs desligam os assistentes a cada reinício. Se a pessoa quis o dela ligado, ele volta. */
    fun keepHelper() { refresh(); val c = store.now; if (c.helperOn && c.helperKeep && !state.value.helper) setHelper(true) }

    /** Liga o assistente e confere se a TV deixou. Quando ela o desmarca logo depois, só a depuração resolve: [reclaim]. */
    suspend fun tryHelper(): Boolean {
        if (!setHelper(true)) return false
        repeat(6) { delay(400); refresh(); if (!state.value.helper) { setHelper(true); delay(900); refresh(); if (!state.value.helper) { android.util.Log.i("FG", "a TV desmarca o assistente"); state.update { it.copy(held = Build.VERSION.SDK_INT >= 33) }; return false } } }
        return true
    }

    /**
     * Do Android 14 em diante, cada instalação por arquivo guarda o assistente de novo, e nem os ajustes protegidos passam por cima. A
     * pedido da pessoa, a depuração abre por alguns segundos, aceita a proteção, o assistente volta e ela se fecha. Se já estava ligada,
     * fica como a pessoa a deixou.
     */
    suspend fun reclaim(): Boolean = withContext(NonCancellable) {
        val was = debugging; val dev = developer; val notes = app.getSharedPreferences("placa", Context.MODE_PRIVATE)
        try {
            if (!was) {
                // Se o launcher for encerrado no meio, o próximo início fecha o que ficou aberto.
                notes.edit().putBoolean("depuracao", true).commit()
                if (runCatching { Settings.Global.putInt(resolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 1); Settings.Global.putInt(resolver, Settings.Global.ADB_ENABLED, 1) }.getOrDefault(false).not()) return@withContext false
            }
            // A TV leva um instante para começar a responder.
            var tries = 0
            while (true) { val r = connect(ask = true); if (r is DebugShell.State.Ready) break; if (r is DebugShell.State.WaitingApproval || ++tries > 12) return@withContext false; delay(1_000) }
            sh("appops set $me ACCESS_RESTRICTED_SETTINGS allow") ?: return@withContext false
            setHelper(true)
            for (i in 1..20) { delay(400); if (HelperService.instance != null) break }
            refresh()
            // Recém-instalado, o launcher ainda não foi compilado, e o Android só faria isso depois de horas parado. O pedido fica com o sistema: não é
            // preciso esperar por ele com a depuração aberta.
            sh("(cmd package compile -m ${recipe()} -f $me >/dev/null 2>&1 &)")
            HelperService.instance != null || state.value.helper
        } finally {
            if (!was) shut(dev)
        }
    }

    private fun shut(developer: Boolean) {
        stopDebugging()
        if (!developer) runCatching { Settings.Global.putInt(resolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) }
        app.getSharedPreferences("placa", Context.MODE_PRIVATE).edit().remove("depuracao").apply()
    }

    /** Desliga e liga: acorda o assistente que está marcado como ligado e não está rodando. */
    suspend fun rouse() = withContext(NonCancellable) { rousing.withLock { if (HelperService.instance == null && state.value.secure) { if (state.value.helper) { setHelper(false); delay(700) }; setHelper(true); delay(1_200) } } }
    private val rousing = kotlinx.coroutines.sync.Mutex()

    /**
     * O assistente está marcado como ligado, mas não está rodando: acontece quando o Android o encerra e desiste de religar. Desligar e
     * ligar de novo o acorda. Sem a licença de ajustes protegidos, só a pessoa pode fazer isso, e a resposta é verdadeiro: ela precisa
     * saber, porque sem ele o botão Início abre a tela original da TV, e parece que o launcher se perdeu.
     */
    suspend fun wakeHelper(): Boolean {
        delay(5_000); refresh()
        if (HelperService.instance != null || !store.now.helperOn) return false
        android.util.Log.i("FG", "o assistente estava parado")
        if (state.value.secure) {
            if (state.value.helper) { rouse(); return false }
            return !tryHelper() && store.now.let { it.homeGuard && it.onboarded }
        }
        // Logo depois de ligada, a TV demora a iniciar o que está marcado.
        if (state.value.helper) repeat(45) { delay(1_000); if (HelperService.instance != null) return false }
        refresh()
        val lost = HelperService.instance == null && store.now.let { it.helperOn && it.homeGuard && it.onboarded }
        if (lost) store.edit { it.copy(helperLost = it.helperLost + 1) }
        return lost
    }

    /**
     * Quem nunca ligou o assistente volta ao launcher pelo ícone, na tela de fábrica, e acha que ele se perdeu. Vale contar que há outro jeito, mas
     * duas vezes no máximo, em dias diferentes.
     */
    fun strays(): Boolean = HelperService.instance == null && !state.value.home && store.now.let { !it.helperOn && it.homeGuard && it.onboarded } &&
        app.getSharedPreferences("placa", Context.MODE_PRIVATE).let { it.getInt("dicas", 0) < 2 && System.currentTimeMillis() - it.getLong("dicaEm", 0) > 20 * 3_600_000L }

    /** A pessoa viu a dica. Com [enough], ela já disse que não quer, e não é perguntada de novo. */
    fun hinted(enough: Boolean = false) = app.getSharedPreferences("placa", Context.MODE_PRIVATE).let { it.edit().putInt("dicas", if (enough) 9 else it.getInt("dicas", 0) + 1).putLong("dicaEm", System.currentTimeMillis()).apply() }

    private fun hasUsage(): Boolean = runCatching {
        val ops = app.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), me) == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    // ---- Depuração local ----

    suspend fun connect(ask: Boolean): DebugShell.State {
        val result = shell.connect(store.now.adbPort, ask) { state.update { it.copy(shell = DebugShell.State.WaitingApproval) } }
        state.update { it.copy(shell = result) }
        return result
    }

    /** O pedido da TV saiu da tela sem resposta. */
    fun giveUp() { if (state.value.shell is DebugShell.State.WaitingApproval) shell.giveUp() }

    fun disconnect() {
        shell.close()
        state.update { it.copy(shell = DebugShell.State.Off) }
    }

    /**
     * Quanto compilar: só o que a pessoa usa, pela lista que vem com o launcher. Compilar tudo deixava a abertura igual e prendia uns vinte megabytes a mais de
     * memória, porque o Android carrega o código compilado inteiro. Se a TV não aceita a lista, vale tudo, como antes.
     */
    private suspend fun recipe(): String = withContext(Dispatchers.IO) {
        val got = kotlinx.coroutines.CompletableDeferred<Int>()
        runCatching {
            androidx.profileinstaller.ProfileInstaller.writeProfile(app, { it.run() }, object : androidx.profileinstaller.ProfileInstaller.DiagnosticsCallback {
                override fun onDiagnosticReceived(code: Int, data: Any?) = Unit
                override fun onResultReceived(code: Int, data: Any?) { got.complete(code) }
            })
        }.onFailure { got.complete(-1) }
        val code = kotlinx.coroutines.withTimeoutOrNull(8_000) { got.await() }
        if (code == androidx.profileinstaller.ProfileInstaller.RESULT_INSTALL_SUCCESS || code == androidx.profileinstaller.ProfileInstaller.RESULT_ALREADY_INSTALLED) "speed-profile" else "speed".also { android.util.Log.i("FG", "sem a receita: $code") }
    }

    /**
     * Pede ao Android que compile o launcher, uma vez por versão. Sem isso ele faz o mesmo sozinho, mas só depois de algumas horas com a
     * TV parada.
     */
    fun compile(now: Boolean = false) = scope.launch {
        val notes = app.getSharedPreferences("placa", Context.MODE_PRIVATE)
        val mark = runCatching { app.packageManager.getPackageInfo(me, 0).lastUpdateTime }.getOrDefault(0)
        if (!state.value.hasShell || notes.getLong("compilado", 0) == mark) return@launch
        if (!now) delay(20_000)
        // Ocupa todos os núcleos por um bom tempo. Com um vídeo de fundo abrindo ou tocando, espera ele sair.
        while (com.fglauncher.app.ui.Turn.busy) delay(5_000)
        if (sh("cmd package compile -m ${recipe()} -f $me")?.contains("Success") == true) notes.edit().putLong("compilado", mark).apply()
    }

    /** Só nos testes: faz de conta que as opções do desenvolvedor e a depuração estão assim, porque desligá-las de verdade derrubaria o teste. */
    internal var staged: Pair<Boolean, Boolean>? = null

    /** As opções do desenvolvedor já aparecem nos ajustes da TV? */
    val developer: Boolean get() = staged?.first ?: debugging || runCatching { Settings.Global.getInt(resolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1 }.getOrDefault(false)

    /** A depuração USB da TV está ligada? */
    val debugging: Boolean get() = staged?.second ?: runCatching { Settings.Global.getInt(resolver, Settings.Global.ADB_ENABLED, 0) == 1 }.getOrDefault(false)

    /**
     * Desliga a depuração USB. As licenças já dadas continuam valendo; deixá-la ligada só abriria uma porta à toa. Precisa da
     * licença de ajustes protegidos, que a própria conexão deu.
     */
    fun stopDebugging(): Boolean {
        disconnect()
        return runCatching { Settings.Global.putInt(resolver, Settings.Global.ADB_ENABLED, 0) }.getOrDefault(false).also { refresh() }
    }

    /** A conexão avançada está de pé agora. */
    val linked: Boolean get() = shell.connected

    suspend fun sh(command: String): String? {
        if (!shell.connected) {
            if (state.value.hasShell) state.update { it.copy(shell = DebugShell.State.Off) }
            if (!File(app.filesDir, "chave-depuracao").exists() || connect(ask = false) !is DebugShell.State.Ready) return null
        }
        return runCatching { shell.run(command) }.onFailure { state.update { s -> s.copy(shell = DebugShell.State.Off) } }.getOrNull()
    }

    // ---- Ajustes ----

    fun read(space: Space, key: String): String? = runCatching {
        when (space) {
            Space.SYSTEM -> Settings.System.getString(resolver, key)
            Space.SECURE -> Settings.Secure.getString(resolver, key)
            Space.GLOBAL -> Settings.Global.getString(resolver, key)
        }
    }.getOrNull()

    /**
     * Grava um ajuste e guarda o valor que havia antes da primeira mudança: é o que permite ao "Desfazer tudo" devolver a
     * TV ao estado em que o launcher a encontrou.
     */
    suspend fun write(space: Space, key: String, value: String): Boolean {
        val id = "${space.id}:$key"
        val before = read(space, key)
        if (!put(space, key, value)) return false
        if (id !in store.now.undo) store.edit { it.copy(undo = it.undo + (id to (before ?: NOTHING))) }
        return true
    }

    /** Devolve cada ajuste ao valor original. O resultado diz quantos voltaram e quantos a TV recusou. */
    /** Devolve um ajuste ao que era antes do launcher, se foi o launcher que o mudou. */
    suspend fun restore(space: Space, key: String): Boolean {
        val id = "${space.id}:$key"
        val before = store.now.undo[id] ?: return false
        if (!put(space, key, if (before == NOTHING) "" else before)) return false
        store.edit { it.copy(undo = it.undo - id) }
        return true
    }

    suspend fun undoAll(): Pair<Int, Int> {
        var ok = 0
        val failed = HashMap<String, String>()
        for ((id, before) in store.now.undo) {
            val space = Space.entries.first { it.id == id.substringBefore(':') }
            val key = id.substringAfter(':')
            val done = if (before == NOTHING) put(space, key, "") else put(space, key, before)
            if (done) ok++ else failed[id] = before
        }
        store.edit { it.copy(undo = failed) }
        return ok to failed.size
    }

    private suspend fun put(space: Space, key: String, value: String): Boolean {
        val direct = runCatching {
            when (space) {
                Space.SYSTEM -> state.value.write && Settings.System.putString(resolver, key, value)
                Space.SECURE -> state.value.secure && Settings.Secure.putString(resolver, key, value)
                Space.GLOBAL -> state.value.secure && Settings.Global.putString(resolver, key, value)
            }
        }.getOrDefault(false)
        if (direct) return true
        val answer = sh("settings put ${space.id} ${quote(key)} ${quote(value)}") ?: return false
        return "Exception" !in answer && "Error" !in answer
    }

    // ---- Concessão de licenças ----

    data class Step(val title: String, val command: String)

    /** @param stats a licença opcional das estatísticas do vídeo: só entra quando a pessoa a pede. */
    fun grants(stats: Boolean = false): List<Step> {
        val helper = "$me/${HelperService::class.java.name}"
        val listener = "$me/${NoticeService::class.java.name}"
        return listOf(
            // Primeiro, para o Android aceitar os passos seguintes. Só existe do 13 em diante.
            Step(k("Aceitar as configurações restritas"), "appops set $me ACCESS_RESTRICTED_SETTINGS allow"),
            Step(k("Alterar ajustes do sistema"), "appops set $me WRITE_SETTINGS allow"),
            Step(k("Alterar ajustes protegidos"), "pm grant $me android.permission.WRITE_SECURE_SETTINGS"),
            Step(k("Ver o uso dos aplicativos"), "appops set $me GET_USAGE_STATS allow"),
            Step(k("Aparecer sobre outros aplicativos"), "appops set $me SYSTEM_ALERT_WINDOW allow"),
            Step(k("Mostrar notificações e o que está tocando"), "cmd notification allow_listener $listener"),
            Step(k("Ouvir os botões do controle"), "settings put secure enabled_accessibility_services ${quote(withHelper(helper))}; settings put secure accessibility_enabled 1"),
            Step(k("Gerenciar arquivos do pendrive"), "appops set $me MANAGE_EXTERNAL_STORAGE allow"),
            Step(k("Continuar assistindo"), "pm grant $me android.permission.READ_TV_LISTINGS"),
            Step(k("Não ser encerrado em segundo plano"), "dumpsys deviceidle whitelist +$me"),
            Step(k("Instalar a versão nova do launcher"), "appops set $me REQUEST_INSTALL_PACKAGES allow"),
            // Só existem nas TVs TCL; nas outras o comando não encontra a operação e nada muda.
            Step(k("Iniciar junto com a TV (TCL)"), "appops set $me APP_AUTO_START allow; appops set $me AUTO_START allow"),
        ) + if (stats) listOf(Step(k("Ler os números do vídeo"), "pm grant $me ${Nerd.DUMP}")) else emptyList()
    }

    /** Soma o serviço do launcher aos que já existem, para não desligar um leitor de tela em uso. */
    fun withHelper(helper: String): String {
        val now = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().split(':').filter { it.isNotBlank() && !it.startsWith("$me/") }
        return (now + helper).joinToString(":")
    }

    suspend fun grantAll(stats: Boolean = false, onStep: (Step, Boolean) -> Unit): Boolean {
        for (step in grants(stats)) {
            val out = sh(step.command) ?: return false
            onStep(step, "Exception" !in out && "Error" !in out || step.title.endsWith("(TCL)") || "RESTRICTED" in step.command && Build.VERSION.SDK_INT < 33)
        }
        refresh()
        return true
    }

    // ---- Tela inicial padrão ----

    fun isHome(): Boolean = app.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == me

    /** As telas iniciais que vieram na TV: as do Google e, se houver, a do fabricante. As que a pessoa instalou não entram. */
    private val factory: Set<String> by lazy {
        val found = runCatching {
            app.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_ALL).filter { r ->
                // Os ajustes da TV trazem uma tela inicial vazia, que só existe enquanto a TV liga.
                r.priority > -100 && r.activityInfo.packageName != me && !r.activityInfo.packageName.startsWith("com.fglauncher.") && !r.activityInfo.packageName.endsWith(".settings") && r.activityInfo.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0
            }.map { it.activityInfo.packageName }
        }.getOrDefault(emptyList())
        STOCK.toSet() + found
    }
    fun stock(pkg: String) = pkg in factory

    // ---- Energia ----

    suspend fun screenOff(): Boolean {
        if (HelperService.instance?.lockScreen() == true) return true
        return sh("input keyevent 223") != null
    }

    suspend fun reboot(): Boolean {
        store.flush()
        return sh("svc power reboot") != null
    }

        fun open(intent: Intent): Boolean = runCatching { app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    fun openSettings(action: String = Settings.ACTION_SETTINGS, pkg: String? = null): Boolean =
        open(Intent(action).apply { if (pkg != null) data = Uri.fromParts("package", pkg, null) }) || open(Intent(Settings.ACTION_SETTINGS))

    companion object {
        private const val NOTHING = "\u0000"

        /** Telas iniciais de fábrica. O launcher só passa à frente delas; nunca as desativa nem as remove. */
        val STOCK = listOf(
            "com.google.android.apps.tv.launcherx",
            "com.google.android.tungsten.setupwraith",
            "com.google.android.tvlauncher",
            "com.google.android.leanbacklauncher",
        )

        /** Protege um texto para o interpretador de comandos. */
        fun quote(v: String): String = "'" + v.replace("'", "'\\''") + "'"
    }
}
