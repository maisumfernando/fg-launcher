package com.fglauncher.app.system

import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.fglauncher.app.MainActivity
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.k
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/** O que o launcher já tem licença para fazer nesta TV. */
data class Access(
    val write: Boolean = false,
    val secure: Boolean = false,
    val usage: Boolean = false,
    val overlay: Boolean = false,
    val notifications: Boolean = false,
    val helper: Boolean = false,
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

    init {
        refresh()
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
        )
    }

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

    fun disconnect() {
        shell.close()
        state.update { it.copy(shell = DebugShell.State.Off) }
    }

    /** Executa um comando pela depuração local. Devolve nulo se não houver conexão. */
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

    fun grants(): List<Step> {
        val helper = "$me/${HelperService::class.java.name}"
        val listener = "$me/${NoticeService::class.java.name}"
        return listOf(
            Step(k("Alterar ajustes do sistema"), "appops set $me WRITE_SETTINGS allow"),
            Step(k("Alterar ajustes protegidos"), "pm grant $me android.permission.WRITE_SECURE_SETTINGS"),
            Step(k("Ver o uso dos aplicativos"), "appops set $me GET_USAGE_STATS allow"),
            Step(k("Aparecer sobre outros aplicativos"), "appops set $me SYSTEM_ALERT_WINDOW allow"),
            Step(k("Mostrar notificações e o que está tocando"), "cmd notification allow_listener $listener"),
            Step(k("Ouvir os botões do controle"), "settings put secure enabled_accessibility_services ${quote(withHelper(helper))}; settings put secure accessibility_enabled 1"),
            Step(k("Gerenciar arquivos do pendrive"), "appops set $me MANAGE_EXTERNAL_STORAGE allow"),
            Step(k("Continuar assistindo"), "pm grant $me android.permission.READ_TV_LISTINGS"),
            Step(k("Não ser encerrado em segundo plano"), "dumpsys deviceidle whitelist +$me"),
            // Só existem nas TVs TCL; nas outras o comando não encontra a operação e nada muda.
            Step(k("Iniciar junto com a TV (TCL)"), "appops set $me APP_AUTO_START allow; appops set $me AUTO_START allow"),
        )
    }

    /** Soma o serviço do launcher aos que já existem, para não desligar um leitor de tela em uso. */
    fun withHelper(helper: String): String {
        val now = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().split(':').filter { it.isNotBlank() && !it.startsWith("$me/") }
        return (now + helper).joinToString(":")
    }

    suspend fun grantAll(onStep: (Step, Boolean) -> Unit): Boolean {
        for (step in grants()) {
            val out = sh(step.command) ?: return false
            onStep(step, "Exception" !in out && "Error" !in out || step.title.endsWith("(TCL)"))
        }
        refresh()
        return true
    }

    // ---- Tela inicial padrão ----

    fun isHome(): Boolean = app.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == me

    suspend fun makeHome(): Boolean {
        val component = ComponentName(app, MainActivity::class.java).flattenToString()
        sh("cmd package set-home-activity $component") ?: return false
        if (Build.VERSION.SDK_INT >= 29) sh("cmd role add-role-holder --user 0 android.app.role.HOME $me 0")
        refresh()
        return isHome()
    }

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
