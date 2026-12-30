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
class Tv(private val app: Context, private val store: Store, private val scope: CoroutineScope, private val pact: Pact) {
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

    /** Ver [com.fglauncher.app.Hub.ready]. */
    private val ready: Boolean get() = store.now.onboarded && !pact.refused

    /** Algumas TVs desligam os assistentes a cada reinício. Se a pessoa quis o dela ligado, ele volta. */
    fun keepHelper() { refresh(); val c = store.now; if (!pact.refused && c.helperOn && c.helperKeep && !state.value.helper) setHelper(true) }

    private var turns = emptyList<Long>()
    /**
     * O assistente foi desligado com o launcher de pé. Sem ele, o botão Início abre a tela original da TV, e até a 1.7 só a pessoa, abrindo o launcher de
     * novo, o trazia de volta. Agora ele volta em seguida, se a licença de ajustes protegidos foi dada. Quem o desligou nas telas de ajustes, com
     * [front] na frente, sabe o que quis; e com uma TV que insiste não se briga.
     */
    fun dropped(front: String?) {
        refresh(); val c = store.now
        if (!c.helperOn || !c.helperKeep || !ready) return
        scope.launch {
            delay(1_500); refresh()
            // Ainda marcado como ligado: é o próprio Android trocando de mãos, e ele mesmo o religa.
            if (HelperService.instance != null || state.value.helper || !state.value.secure || !store.now.helperOn) return@launch
            if (front != null && "setting" in front.lowercase()) { android.util.Log.i("FG", "o assistente foi desligado nos ajustes da TV"); return@launch }
            val t = com.fglauncher.app.core.Shut.again(turns, android.os.SystemClock.elapsedRealtime())
            android.util.Log.i("FG", "a TV desligou o assistente, com $front na frente: ${if (t == null) "ela insiste" else "volta"}")
            turns = t ?: return@launch; keepHelper()
        }
    }

    /** Quantas vezes a TV fechou o launcher à força nos últimos dias, quando vale a pena contar isso à pessoa; zero, quando não. */
    fun shut(): Int {
        val c = store.now; if (Build.VERSION.SDK_INT < 30 || !ready || !c.homeGuard || !c.helperOn) return 0
        // Na bancada, as provas fecham o launcher à força o tempo todo.
        if (com.fglauncher.app.BuildConfig.DEBUG && Settings.Global.getInt(resolver, "fg_conta_fechadas", 0) == 0) return 0
        val n = app.getSharedPreferences("placa", Context.MODE_PRIVATE); val now = System.currentTimeMillis(); val told = n.getLong("fechadoEm", 0)
        if (n.getInt("fechadoAvisos", 0) >= com.fglauncher.app.core.Shut.TELLS || now - told in 0..com.fglauncher.app.core.Shut.REST) return 0
        val ends = runCatching { app.getSystemService(android.app.ActivityManager::class.java).getHistoricalProcessExitReasons(me, 0, 0).filter { it.processName == me }.map { com.fglauncher.app.core.Shut.End(it.timestamp, it.reason == android.app.ApplicationExitInfo.REASON_USER_REQUESTED, it.description.orEmpty()) } }.getOrDefault(emptyList())
        return com.fglauncher.app.core.Shut.times(ends, now, told).let { if (it >= com.fglauncher.app.core.Shut.OFTEN) it else 0 }
    }

    /** A pessoa viu a janela que conta. Com [enough], ela não quer mais saber. */
    fun shutTold(enough: Boolean = false) = app.getSharedPreferences("placa", Context.MODE_PRIVATE).let { it.edit().putLong("fechadoEm", System.currentTimeMillis()).putInt("fechadoAvisos", if (enough) 9 else it.getInt("fechadoAvisos", 0) + 1).apply() }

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
        if (HelperService.instance != null || !store.now.helperOn || pact.refused) return false
        android.util.Log.i("FG", "o assistente estava parado")
        if (state.value.secure) {
            if (state.value.helper) { rouse(); return false }
            return !tryHelper() && store.now.homeGuard && ready
        }
        // Logo depois de ligada, a TV demora a iniciar o que está marcado.
        if (state.value.helper) repeat(45) { delay(1_000); if (HelperService.instance != null) return false }
        refresh()
        val lost = HelperService.instance == null && store.now.let { it.helperOn && it.homeGuard } && ready
        if (lost) store.edit { it.copy(helperLost = it.helperLost + 1) }
        return lost
    }

    /**
     * Quem nunca ligou o assistente volta ao launcher pelo ícone, na tela de fábrica, e acha que ele se perdeu. Vale contar que há outro jeito, mas
     * duas vezes no máximo, em dias diferentes.
     */
    fun strays(): Boolean = HelperService.instance == null && !state.value.home && store.now.let { !it.helperOn && it.homeGuard } && ready &&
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
     * TV ao estado em que o launcher a encontrou. Nulo apaga o ajuste.
     */
    suspend fun write(space: Space, key: String, value: String?): Boolean {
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
        if (!put(space, key, before.takeIf { it != NOTHING })) return false
        store.edit { it.copy(undo = it.undo - id) }
        return true
    }

    suspend fun undoAll(): Pair<Int, Int> {
        var ok = 0
        val failed = HashMap<String, String>()
        for ((id, before) in store.now.undo) {
            val space = Space.entries.first { it.id == id.substringBefore(':') }
            val key = id.substringAfter(':')
            val done = put(space, key, before.takeIf { it != NOTHING })
            if (done) ok++ else failed[id] = before
        }
        store.edit { it.copy(undo = failed) }
        return ok to failed.size
    }

    /**
     * Apaga os ajustes do HDMI que uma versão antiga do launcher deixou em branco ao desfazer. Parece igual a não existirem, mas o Android 12
     * espera um número ali: ao ligar, o sistema cai na leitura, e a TV não passa do logotipo.
     */
    fun mend() {
        if (state.value.secure) for (key in CEC) if (read(Space.GLOBAL, key)?.isBlank() == true) runCatching { Settings.Global.putString(resolver, key, null); android.util.Log.i("FG", "$key estava em branco: apagado") }
    }

    /** Nulo apaga o ajuste, que é como a TV estava. Um texto vazio no lugar dele, nunca: ver [mend]. */
    private suspend fun put(space: Space, key: String, wanted: String?): Boolean {
        val value = if (key in CEC && wanted.isNullOrBlank()) null else wanted
        val direct = runCatching {
            when (space) {
                Space.SYSTEM -> state.value.write && Settings.System.putString(resolver, key, value)
                Space.SECURE -> state.value.secure && Settings.Secure.putString(resolver, key, value)
                Space.GLOBAL -> state.value.secure && Settings.Global.putString(resolver, key, value)
            }
        }.getOrDefault(false)
        if (direct && (value != null || read(space, key) == null)) return true
        val answer = sh(if (value == null) "settings delete ${space.id} ${quote(key)}" else "settings put ${space.id} ${quote(key)} ${quote(value)}") ?: return false
        return "Exception" !in answer && "Error" !in answer
    }

    // ---- Concessão de licenças ----

    /**
     * @param given esta licença já foi dada? Nulo quando o Android não deixa saber.
     * @param heavy dar esta licença pode fazer o Android encerrar o launcher: no 11, é o que acontece com a de instalar aplicativos.
     */
    data class Step(val title: String, val command: String, val heavy: Boolean = false, val given: (() -> Boolean)? = null)

    /** @param stats a licença opcional das estatísticas do vídeo: só entra quando a pessoa a pede. */
    fun grants(stats: Boolean = false): List<Step> {
        val helper = "$me/${HelperService::class.java.name}"
        val listener = "$me/${NoticeService::class.java.name}"
        fun has(vararg p: String) = p.all { app.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        fun runtime(title: String, vararg p: String) = Step(title, p.joinToString("; ") { "pm grant $me $it" }) { has(*p) }
        val sdk = Build.VERSION.SDK_INT
        return listOf(
            // Primeiro, para o Android aceitar os passos seguintes. Só existe do 13 em diante.
            Step(k("Aceitar as configurações restritas"), "appops set $me ACCESS_RESTRICTED_SETTINGS allow"),
            Step(k("Alterar ajustes do sistema"), "appops set $me WRITE_SETTINGS allow") { Settings.System.canWrite(app) },
            Step(k("Alterar ajustes protegidos"), "pm grant $me android.permission.WRITE_SECURE_SETTINGS") { has(android.Manifest.permission.WRITE_SECURE_SETTINGS) },
            Step(k("Ver o uso dos aplicativos"), "appops set $me GET_USAGE_STATS allow") { hasUsage() },
            Step(k("Aparecer sobre outros aplicativos"), "appops set $me SYSTEM_ALERT_WINDOW allow") { Settings.canDrawOverlays(app) },
            Step(k("Mostrar notificações e o que está tocando"), "cmd notification allow_listener $listener") { Settings.Secure.getString(resolver, "enabled_notification_listeners").orEmpty().contains("$me/") },
            Step(k("Ouvir os botões do controle"), "settings put secure enabled_accessibility_services ${quote(withHelper(helper))}; settings put secure accessibility_enabled 1") { Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().contains("$me/") },
            runtime(k("Continuar assistindo"), "android.permission.READ_TV_LISTINGS"),
            // Até a 1.7, estas duas ficavam de fora, e a conta parava em oito de dez.
            if (sdk >= 31) runtime(k("Dispositivos por perto"), android.Manifest.permission.BLUETOOTH_CONNECT, android.Manifest.permission.BLUETOOTH_SCAN) else runtime(k("Dispositivos por perto"), android.Manifest.permission.ACCESS_FINE_LOCATION),
            runtime(k("Som da TV"), android.Manifest.permission.RECORD_AUDIO),
            Step(k("Não ser encerrado em segundo plano"), "dumpsys deviceidle whitelist +$me") { app.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(me) },
            // Só existem nas TVs TCL; nas outras o comando não encontra a operação e nada muda.
            Step(k("Iniciar junto com a TV (TCL)"), "appops set $me APP_AUTO_START allow; appops set $me AUTO_START allow"),
        ) + (if (stats) listOf(Step(k("Ler os números do vídeo"), "pm grant $me ${Nerd.DUMP}") { has(Nerd.DUMP) }) else emptyList()) + listOf(
            // Por último, as que podem fechar o launcher: se ele cair aqui, todo o resto já está dado.
            if (sdk >= 30) Step(k("Gerenciar arquivos do pendrive"), "appops set $me MANAGE_EXTERNAL_STORAGE allow", true) { android.os.Environment.isExternalStorageManager() }
            else runtime(k("Gerenciar arquivos do pendrive"), android.Manifest.permission.READ_EXTERNAL_STORAGE, android.Manifest.permission.WRITE_EXTERNAL_STORAGE).copy(heavy = true),
            Step(k("Instalar a versão nova do launcher"), "appops set $me REQUEST_INSTALL_PACKAGES allow", true) { runCatching { app.packageManager.canRequestPackageInstalls() }.getOrDefault(false) },
        )
    }

    /** Quantas licenças ainda faltam, das que o Android deixa conferir. */
    fun missing(stats: Boolean = false): Int = grants(stats).count { s -> runCatching { s.given?.invoke() }.getOrNull() == false }

    /** A pessoa já autorizou a depuração antes, e o launcher pode ligá-la e desligá-la sozinho: dá para completar o que falta sem refazer os passos. */
    val keyed: Boolean get() = state.value.secure && File(app.filesDir, "chave-depuracao").exists()

    /** Completa as licenças que faltam: abre a depuração por alguns segundos, libera e fecha. Se já estava ligada, fica como a pessoa a deixou. */
    suspend fun complete(stats: Boolean, why: String, onStep: (Step, Boolean) -> Unit): Boolean = withContext(NonCancellable) {
        val was = debugging; val dev = developer
        try {
            if (!was) {
                notes.edit().putBoolean("depuracao", true).commit()
                if (!runCatching { Settings.Global.putInt(resolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 1); Settings.Global.putInt(resolver, Settings.Global.ADB_ENABLED, 1) }.getOrDefault(false)) return@withContext false
            }
            var tries = 0
            while (true) { val r = connect(ask = true); if (r is DebugShell.State.Ready) break; if (r is DebugShell.State.WaitingApproval || ++tries > 12) return@withContext false; delay(1_000) }
            grantAll(stats, why, onStep)
        } finally { if (!was) shut(dev) }
    }

    /** Soma o serviço do launcher aos que já existem, para não desligar um leitor de tela em uso. */
    fun withHelper(helper: String): String {
        val now = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().split(':').filter { it.isNotBlank() && !it.startsWith("$me/") }
        return (now + helper).joinToString(":")
    }

    private val notes get() = app.getSharedPreferences("placa", Context.MODE_PRIVATE)
    /**
     * A liberação parou no meio porque o Android encerrou o launcher ao dar uma licença: diz para que ela era, e a janela volta de onde parou. Só vale por
     * uns minutos, para não reabrir sozinha uma que a pessoa largou.
     */
    val halfway: String? get() = notes.getString("liberando", null)?.split('|')?.let { p -> p[0].takeIf { System.currentTimeMillis() - (p.getOrNull(1)?.toLongOrNull() ?: 0) in 0..240_000 } }
    fun arrivedAll() { notes.edit().remove("liberando").apply() }
    /** A tela do primeiro uso em que a pessoa estava, que o Android também pode interromper ao dar uma licença. */
    var page: Int get() = notes.getInt("passo", 0); set(v) { notes.edit().putInt("passo", v).apply() }

    /**
     * Um passo que pode encerrar o launcher segue na TV sem depender dele, e é a própria TV que o traz de volta. Até a 1.7, no Android 11, a tela sumia aqui,
     * voltava ao começo, e a conexão avançada parecia nunca ligar.
     */
    private suspend fun leap(step: Step, why: String): String? {
        notes.edit().putString("liberando", "$why|${System.currentTimeMillis()}").commit(); store.flush()
        suspend fun ask() = sh("trap '' HUP; nohup sh -c 'p=\$(pidof $me); sleep 0.4; ${step.command}; sleep 2; [ \"\$(pidof $me)\" = \"\$p\" ] || am start -n $me/com.fglauncher.app.MainActivity' </dev/null >/dev/null 2>&1 &")
        suspend fun came(): Boolean { for (i in 1..14) { delay(250); if (step.given?.invoke() != false) return true }; return false }
        val out = ask() ?: return null
        // Numa TV lenta, o recado que segue sozinho pode se perder: pede mais uma vez. Fora do Android 11 nada encerra o launcher, e dá para esperar a resposta.
        if (!came()) { if (Build.VERSION.SDK_INT == 30) { ask() ?: return null; if (!came()) return "Error" } else { val said = sh(step.command) ?: return null; if (!awaits(step)) return "Error $said" } }
        delay(600)
        return if (step.given?.invoke() != false) out else "Error"
    }

    /** O Android diz que sim, e a licença às vezes só aparece um instante depois. */
    private suspend fun awaits(step: Step): Boolean { for (i in 1..8) { if (step.given?.invoke() != false) return true; delay(150) }; return false }

    /** @param why para que é a liberação: quem a pediu volta a vê-la se o Android encerrar o launcher no meio. */
    suspend fun grantAll(stats: Boolean = false, why: String = "", onStep: (Step, Boolean) -> Unit): Boolean {
        for (step in grants(stats)) {
            if (step.given?.invoke() == true) { onStep(step, true); continue }
            if (step.heavy) { val out = leap(step, why) ?: return false; onStep(step, "Error" !in out); continue }
            val out = sh(step.command) ?: return false
            onStep(step, "Exception" !in out && "Error" !in out && (step.given == null || awaits(step)) || step.title.endsWith("(TCL)") || "RESTRICTED" in step.command && Build.VERSION.SDK_INT < 33)
        }
        arrivedAll(); refresh()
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

    /** Acende a tela de uma TV que dorme, mas continua na rede. Falso quando ela não deixou. */
    suspend fun screenOn(): Boolean {
        val power = app.getSystemService(android.os.PowerManager::class.java)
        if (power.isInteractive) return true
        @Suppress("DEPRECATION")
        runCatching { power.newWakeLock(android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK or android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP, "fglauncher:celular").acquire(3_000) }
        repeat(6) { if (power.isInteractive) return true; kotlinx.coroutines.delay(100) }
        return sh("input keyevent 224") != null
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
        private val CEC = listOf("hdmi_control_enabled", "hdmi_control_auto_device_off_enabled", "hdmi_control_auto_wakeup_enabled")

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
