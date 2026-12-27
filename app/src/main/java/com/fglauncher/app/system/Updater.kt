package com.fglauncher.app.system

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.util.Log
import com.fglauncher.app.BuildConfig
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.Release
import com.fglauncher.app.core.Releases
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.UpdateMode
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.ui.CalmActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * As versões novas do launcher, sem passar pelo navegador da TV. Uma vez por dia ele lê um arquivo pequeno da página do projeto, igual
 * para todo mundo, e compara com a versão instalada. O pedido não leva nada sobre a TV nem sobre a pessoa: é o mesmo de quem abre a
 * página. O aplicativo vem das versões publicadas no GitHub e só é instalado se tiver a impressão digital anunciada, a mesma
 * assinatura desta versão e um número maior.
 */
class Updater(private val hub: Hub) {
    sealed class State {
        /** Nada a dizer. */
        data object Rest : State()
        data object Checking : State()
        /** Quem pediu para verificar já tem a mais nova. */
        data object Fresh : State()
        data class Found(val release: Release) : State()
        data class Fetching(val release: Release, val part: Float) : State()
        /** Com o instalador do Android. */
        data class Placing(val release: Release) : State()
        data class Trouble(val release: Release?, val why: String) : State()

        /** A versão de que se está falando. */
        val about: Release? get() = when (this) { is Found -> release; is Fetching -> release; is Placing -> release; is Trouble -> release; else -> null }
    }

    private val app get() = hub.app
    private val notes = app.getSharedPreferences("atualizacao", Context.MODE_PRIVATE)
    private val flow = MutableStateFlow<State>(State.Rest)
    val state: StateFlow<State> = flow
    private val shelf get() = File(app.cacheDir, "atualizacao")
    private val edition = if (BuildConfig.LEVE) "leve" else "completa"

    /** Sorteado aqui, uma vez, e nunca enviado: serve só para esta TV saber a vez dela. */
    private val slot: Int by lazy { notes.getInt("vez", -1).takeIf { it >= 0 } ?: (0..99).random().also { notes.edit().putInt("vez", it).apply() } }

    /** Do Android 12 em diante, um aplicativo pode trocar a si mesmo sem perguntar de novo, depois de a pessoa ter deixado uma vez. */
    val silent: Boolean get() = Build.VERSION.SDK_INT >= 31 && allowed
    val allowed: Boolean get() = runCatching { app.packageManager.canRequestPackageInstalls() }.getOrDefault(false)

    val checkedAt: Long get() = notes.getLong("visto", 0)

    /** O aviso discreto no alto da tela inicial: há versão nova, e a pessoa não disse "agora não" para ela. */
    fun offers(s: State): Release? = s.about?.takeIf { s !is State.Fetching && s !is State.Placing && hub.store.now.updates != UpdateMode.MANUAL && it.code != notes.getInt("depois", 0) }

    fun later(r: Release) { notes.edit().putInt("depois", r.code).apply(); flow.value = State.Rest }

    // ---- Verificar ----

    private var loop: Job? = null

    fun start() {
        if (loop != null) return
        loop = hub.scope.launch {
            remembered()?.let { flow.value = State.Found(it) }
            // Primeiro a tela inicial, a rede e o resto. A atualização é a última da fila.
            delay(FIRST)
            while (true) {
                hub.net.now.first { it.online }
                if (hub.store.now.updates != UpdateMode.MANUAL) {
                    if (Releases.due(notes.getLong("tentado", 0), System.currentTimeMillis(), notes.getBoolean("falhou", false), slot)) look(asked = false)
                    if (hub.store.now.updates == UpdateMode.AUTO) (flow.value as? State.Found)?.let { alone(it.release) }
                }
                delay(ROUND)
            }
        }
    }

    /** A versão nova vista da última vez, se ainda for nova: o aviso não depende de a página responder a cada ligada da TV. */
    private fun remembered(): Release? = notes.getString("achada", null)?.let { runCatching { Store.json.decodeFromString(Release.serializer(), it) }.getOrNull() }?.takeIf { it.code > BuildConfig.VERSION_CODE && Releases.sound(it.files[edition], BuildConfig.ORIGEM) }

    /** O botão "Verificar atualizações": passa à frente da fila e sempre responde. */
    fun ask() { if (flow.value !is State.Checking && flow.value !is State.Fetching && flow.value !is State.Placing) hub.scope.launch { look(asked = true) } }

    private suspend fun look(asked: Boolean) {
        val before = flow.value
        if (asked) flow.value = State.Checking
        val now = System.currentTimeMillis()
        val feed = runCatching { Http.within(15_000) { Releases.read(Http.text(BuildConfig.FONTE, mapOf("User-Agent" to "FGLauncher"))) ?: throw IOException("arquivo estranho") } }
        notes.edit().putLong("tentado", now).putBoolean("falhou", feed.isFailure).apply()
        val f = feed.getOrElse { e -> Log.i("FG", "a página das versões não respondeu: $e"); flow.value = if (asked) State.Trouble(before.about, if (e is com.fglauncher.app.core.Refused && e.code == 404) k("A internet está boa. A lista de versões entra na página do projeto junto com a próxima versão publicada, e não há nada a fazer agora.") else k("A página do projeto não respondeu. Confira a internet da TV e tente de novo.")) else before; return }
        val r = Releases.pick(f, BuildConfig.VERSION_CODE, Build.VERSION.SDK_INT, edition, slot, asked, BuildConfig.ORIGEM)
        notes.edit().putLong("visto", now).putString("achada", r?.let { Store.json.encodeToString(Release.serializer(), it) }).apply { if (asked) remove("depois") }.apply()
        if (flow.value is State.Fetching || flow.value is State.Placing) return
        flow.value = if (r != null) State.Found(r) else if (asked) State.Fresh else State.Rest
    }

    // ---- Baixar e conferir ----

    private var work: Job? = null
    /** A pessoa apertou OK. Só nesse caso uma pergunta do Android pode aparecer na tela. */
    private var asked = false

    fun install(r: Release) {
        if (work?.isActive == true) return
        asked = true
        work = hub.scope.launch { fetch(r)?.let { place(r, it) } }
    }

    fun cancel() { work?.cancel(); work = null; flow.value.about?.let { flow.value = State.Found(it) } }

    private fun fail(r: Release, why: String): File? { Log.w("FG", "a atualização parou: $why"); flow.value = if (asked) State.Trouble(r, why) else State.Found(r); return null }

    private suspend fun fetch(r: Release): File? {
        val parcel = r.files[edition] ?: return null
        val file = File(shelf, "${r.code}.apk")
        flow.value = State.Fetching(r, 0f)
        return try {
            withContext(Dispatchers.IO) {
                shelf.mkdirs(); shelf.listFiles()?.forEach { if (it != file) it.delete() }
                if (file.exists() && sha(file) == parcel.sha256) return@withContext
                val need = maxOf(parcel.size, 30_000_000L) * 3
                if (android.os.StatFs(app.cacheDir.path).availableBytes < need) throw NoRoom()
                var told = 0f
                Http.download(parcel.url, file) { done, total -> val p = if (total > 0) done.toFloat() / total else 0f; if (p - told > 0.01f) { told = p; flow.value = State.Fetching(r, p) } }
                if (sha(file) != parcel.sha256) { file.delete(); throw IOException("impressão digital diferente") }
            }
            if (!genuine(file, r)) { file.delete(); return fail(r, k("O arquivo baixado não é o do FG Launcher, e não foi instalado.")) }
            file
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (_: NoRoom) { fail(r, k("Falta espaço na TV. Libere uns 100 MB e tente de novo."))
        } catch (e: Exception) { Log.w("FG", "a versão nova não chegou", e); fail(r, k("O arquivo não chegou inteiro. Confira a internet da TV e tente de novo.")) }
    }

    private class NoRoom : IOException()

    private fun sha(f: File): String = MessageDigest.getInstance("SHA-256").let { d -> f.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }; d.digest().joinToString("") { "%02x".format(it) } }

    /** O arquivo é deste aplicativo, tem o número anunciado e foi assinado com a mesma chave da versão instalada. */
    private suspend fun genuine(f: File, r: Release): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val pm = app.packageManager
            @Suppress("DEPRECATION") val what = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
            val new = pm.getPackageArchiveInfo(f.path, what) ?: return@runCatching false
            val mine = pm.getPackageInfo(app.packageName, what)
            fun code(p: PackageInfo) = @Suppress("DEPRECATION") p.versionCode
            new.packageName == app.packageName && code(new) == r.code && code(new) > code(mine) && keys(mine).let { it.isNotEmpty() && it == keys(new) }
        }.onFailure { Log.w("FG", "a versão nova não pôde ser conferida", it) }.getOrDefault(false)
    }

    private fun keys(p: PackageInfo): Set<String> = @Suppress("DEPRECATION") (if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners else p.signatures).orEmpty().map { it.toCharsString() }.toSet()

    // ---- Instalar ----

    private suspend fun place(r: Release, f: File) {
        flow.value = State.Placing(r)
        hub.store.flush(); Upgrade.save(app); Upgrade.leaving(app, MainActivity.visible)
        notes.edit().putString("chegando", Store.json.encodeToString(Release.serializer(), r)).commit()
        runCatching {
            withContext(Dispatchers.IO) {
                val installer = app.packageManager.packageInstaller
                // Um pedido que ficou pela metade ocuparia espaço até a TV reiniciar.
                installer.mySessions.forEach { s -> runCatching { installer.abandonSession(s.sessionId) } }
                val how = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(app.packageName); setSize(f.length())
                    if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                val id = installer.createSession(how)
                installer.openSession(id).use { s ->
                    s.openWrite("fg", 0, f.length()).use { o -> f.inputStream().use { it.copyTo(o, 1 shl 16) }; s.fsync(o) }
                    recipe(r, f)?.let { d -> s.openWrite("fg.dm", 0, d.size.toLong()).use { o -> o.write(d); s.fsync(o) } }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                    // Na fila rápida: a resposta acorda a versão nova assim que ela entra. O aviso geral de troca espera a vez na fila dos outros aplicativos, e até lá a
                    // TV, que não tem outra tela inicial para mostrar, fica preta.
                    s.commit(PendingIntent.getBroadcast(app, id, Intent(app, InstallReceiver::class.java).addFlags(Intent.FLAG_RECEIVER_FOREGROUND), flags).intentSender)
                }
            }
        }.onFailure { e -> Log.w("FG", "o instalador recusou", e); if (!plainer(r)) fail(r, k("A TV não aceitou instalar a versão nova. Baixe pela página do projeto.")) }
    }

    /**
     * A lista do que o Android deve deixar compilado, que a versão nova traz dentro dela. Entregue junto, o launcher já entra pronto, em vez de passar os
     * primeiros dias mais lento. Se uma TV recusar a instalação com ela, a próxima tentativa vai sem.
     */
    private fun recipe(r: Release, f: File): ByteArray? {
        val from = if (Build.VERSION.SDK_INT >= 31) 31 else if (Build.VERSION.SDK_INT >= 28) 28 else return null
        if (notes.getInt("semreceita", 0) == r.code) return null
        return runCatching { java.util.zip.ZipFile(f).use { z -> z.getEntry("assets/receita/$from.dm")?.takeIf { it.size in 1..4_000_000 }?.let { e -> z.getInputStream(e).use { it.readBytes() } } } }.getOrNull()
            ?.also { notes.edit().putInt("comreceita", r.code).commit() }
    }

    /** A instalação com a lista falhou: tenta de novo sem ela, uma vez. */
    private fun plainer(r: Release): Boolean {
        if (notes.getInt("comreceita", 0) != r.code || notes.getInt("semreceita", 0) == r.code) return false
        notes.edit().putInt("semreceita", r.code).commit(); Log.w("FG", "de novo, sem a receita")
        val f = File(shelf, "${r.code}.apk").takeIf { it.exists() } ?: return false
        work = hub.scope.launch { place(r, f) }
        return true
    }

    /** O que o instalador do Android respondeu. Quando dá certo, quem ouve já é a versão nova. */
    internal fun answered(i: Intent) {
        val r = flow.value.about ?: remembered()
        when (val status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> { Log.i("FG", "o instalador respondeu: trocado"); hub.scope.launch { Upgrade.after(hub, front = true) } }
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION") val ask = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                val id = i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
                // Sozinho, o launcher nunca põe uma pergunta na tela: desiste desta vez e deixa o aviso para a pessoa apertar quando quiser.
                if (!asked || ask == null) { runCatching { app.packageManager.packageInstaller.abandonSession(id) }; notes.edit().putInt("pergunta", r?.code ?: 0).apply(); r?.let { flow.value = State.Found(it) } }
                else runCatching { app.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { if (r != null) fail(r, k("A TV não aceitou instalar a versão nova. Baixe pela página do projeto.")) }
            }
            // A pessoa mudou de ideia na janela da TV.
            PackageInstaller.STATUS_FAILURE_ABORTED -> r?.let { flow.value = State.Found(it) }
            else -> {
                Log.w("FG", "a instalação falhou: $status ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                if (r != null && status != PackageInstaller.STATUS_FAILURE_STORAGE && plainer(r)) return
                if (r != null) fail(r, if (status == PackageInstaller.STATUS_FAILURE_STORAGE) k("Falta espaço na TV. Libere uns 100 MB e tente de novo.") else k("A TV não aceitou instalar a versão nova. Baixe pela página do projeto."))
            }
        }
    }

    // ---- Sozinho ----

    /** Baixa já e espera a TV ficar parada para trocar. Se esta versão já foi recusada ou exigiu uma pergunta, fica só o aviso. */
    private suspend fun alone(r: Release) {
        if (!silent || notes.getInt("pergunta", 0) == r.code || notes.getInt("tentada", 0) == r.code && notes.getInt("vezes", 0) >= 2) return
        if (work?.isActive == true || busy()) return
        asked = false
        work = hub.scope.launch {
            val f = fetch(r) ?: return@launch
            flow.value = State.Found(r)
            repeat(40) { if (still()) { val n = if (notes.getInt("tentada", 0) == r.code) notes.getInt("vezes", 0) + 1 else 1; notes.edit().putInt("tentada", r.code).putInt("vezes", n).commit(); place(r, f); return@launch }; delay(if (hurry) 3_000 else 60_000) }
        }
    }

    private fun busy() = hub.vigil.music.value || com.fglauncher.app.ui.Turn.busy

    /** Ninguém está usando a TV: a tela apagou, ou só o launcher está à mostra, sem música e sem botão apertado há um bom tempo. */
    private fun still(): Boolean {
        val on = app.getSystemService(PowerManager::class.java).isInteractive
        return !hub.vigil.music.value && !hub.deskAway && hub.vigil.idle > IDLE && (!on || MainActivity.visible && CalmActivity.now == null)
    }

    // ---- Chegou ----

    /** Esta é a primeira vez que a versão nova abre. */
    internal suspend fun arrived(from: Int) {
        withContext(Dispatchers.IO) { shelf.deleteRecursively() }
        val r = notes.getString("chegando", null)?.let { runCatching { Store.json.decodeFromString(Release.serializer(), it) }.getOrNull() }?.takeIf { it.code == BuildConfig.VERSION_CODE }
        notes.edit().remove("achada").remove("chegando").remove("depois").remove("pergunta").remove("tentada").remove("vezes").putString("novidades", r?.let { Store.json.encodeToString(Release.serializer(), it) }).putInt("novo", BuildConfig.VERSION_CODE).apply()
        flow.value = State.Rest
        Log.i("FG", "chegou da versão $from para a ${BuildConfig.VERSION_CODE}")
    }

    /** O que mudou nesta versão: o que a página contou ou, se ela veio por arquivo, o que o próprio launcher traz escrito. */
    fun news(): List<String> = notes.getString("novidades", null)?.let { runCatching { Store.json.decodeFromString(Release.serializer(), it) }.getOrNull() }?.takeIf { it.code == BuildConfig.VERSION_CODE }?.let { Releases.news(it, I18n.current.tag) }?.takeIf { it.isNotEmpty() } ?: NEWS.map { t(it) }

    /** Verdadeiro uma vez, logo depois de uma troca, para o launcher contar que mudou. */
    fun fresh(): Boolean = notes.getInt("novo", 0) == BuildConfig.VERSION_CODE && run { notes.edit().remove("novo").apply(); true }

    companion object {
        /** No teste do emulador, que pergunta a uma página de mentira, ninguém espera meia hora. */
        private val hurry = BuildConfig.FONTE.startsWith("http://10.0.2.2")
        private val FIRST = if (hurry) 8_000L else 45_000L
        private val ROUND = if (hurry) 5_000L else 30 * 60_000L
        private val IDLE = if (hurry) 15_000L else 12 * 60_000L

        /** As novidades desta versão, para quem a instalou por arquivo. */
        val NEWS = listOf(
            k("O launcher se atualiza sozinho: a versão nova chega pela própria TV."),
            k("O botão de configurações rápidas do controle abre o painel do launcher."),
            k("Segure OK num botão do alto para mudar de lugar, trocar ou pôr outro."),
            k("Apresentações de PowerPoint, LibreOffice, PDF e HTML abrem na TV."),
            k("Estatísticas do vídeo: resolução, quadros, HDR e som do que está passando."),
            k("O modo desktop ganhou botão direito, captura de tela e planilha."),
        )
    }
}
