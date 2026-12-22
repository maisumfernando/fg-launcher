package com.fglauncher.app.files

import android.app.Application
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.StatFs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Por que uma cópia parou. [value] completa a explicação: um nome ou quantos bytes faltam. */
class CopyTrouble(val kind: Kind, val value: String = "") : Exception(kind.name) { enum class Kind { SPACE, GONE, INSIDE, BIG, BROKEN, PULLED } }

/** Um nome livre na pasta: "foto (2).jpg" quando já existe uma "foto.jpg". */
fun freeName(folder: File, name: String): File {
    val f = File(folder, name); if (!f.exists()) return f
    val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
    var i = 2; while (true) { val n = File(folder, name.substring(0, dot) + " ($i)" + name.substring(dot)); if (!n.exists()) return n; i++ }
}

/**
 * Copia ou move. Cada item vai primeiro para um nome provisório e escondido, e só ganha o nome certo depois de estar inteiro
 * e gravado de verdade: um arquivo pela metade nunca fica com cara de pronto.
 */
suspend fun copyFiles(from: List<File>, to: File, move: Boolean, roots: List<String>, say: (part: Float, name: String, temp: String) -> Unit) {
    fun volume(f: File) = roots.firstOrNull { f.path == it || f.path.startsWith("$it/") } ?: if (f.path.startsWith("/data")) "/data" else "tv"
    fun near(f: File) = move && volume(f) == volume(to)
    val whole = from.filter { !near(it) }.sumOf { f -> f.walkBottomUp().filter { it.isFile }.sumOf { it.length() } }
    val space = StatFs(to.path).availableBytes; if (whole > space - (4L shl 20)) throw CopyTrouble(CopyTrouble.Kind.SPACE, "${whole - space + (4L shl 20)}")
    var done = 0L; var told = 0L
    for (src in from) {
        if (!src.exists()) throw CopyTrouble(CopyTrouble.Kind.GONE, src.name)
        if (to.canonicalPath == src.canonicalPath || to.canonicalPath.startsWith(src.canonicalPath + "/")) throw CopyTrouble(CopyTrouble.Kind.INSIDE)
        if (move && src.parentFile == to) continue
        val target = freeName(to, src.name)
        if (move && src.renameTo(target)) continue
        val temp = File(to, ".${target.name}.parte"); temp.deleteRecursively()
        try {
            for (f in src.walkTopDown()) {
                coroutineContext.ensureActive()
                val out = if (f == src) temp else File(temp, f.relativeTo(src).path)
                if (f.isDirectory) { check(out.isDirectory || out.mkdirs()); continue }
                say(done / whole.coerceAtLeast(1).toFloat(), f.name, temp.path)
                f.inputStream().use { i -> FileOutputStream(out).use { o ->
                    val b = ByteArray(256 * 1024)
                    while (true) { coroutineContext.ensureActive(); val n = i.read(b); if (n < 0) break; o.write(b, 0, n); done += n; if (done - told > 1_500_000) { told = done; say(done / whole.coerceAtLeast(1).toFloat(), f.name, temp.path) } }
                    o.fd.sync()
                } }
                if (out.length() != f.length()) throw CopyTrouble(if (f.length() >= 4L shl 30) CopyTrouble.Kind.BIG else CopyTrouble.Kind.BROKEN)
                out.setLastModified(f.lastModified())
            }
            if (!temp.renameTo(target)) throw CopyTrouble(CopyTrouble.Kind.BROKEN)
        } catch (e: Throwable) { temp.deleteRecursively(); if (e is java.io.IOException && src.walkTopDown().any { it.isFile && it.length() >= 4L shl 30 }) throw CopyTrouble(CopyTrouble.Kind.BIG); throw e }
        if (move) src.deleteRecursively()
    }
    say(1f, "", "")
}

/**
 * Quem carrega os arquivos de pendrives e cartões, num processo separado. Quando um deles é retirado, o Android encerra na
 * hora todo processo que esteja com um arquivo dele aberto. Assim cai só este aqui, e o launcher continua de pé para avisar.
 */
class Carrier : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val inbox = Messenger(Handler(Looper.getMainLooper()) { m ->
        when (m.what) {
            START -> {
                val b = m.data; val back = m.replyTo
                fun tell(what: Int, f: Bundle.() -> Unit = {}) { runCatching { back.send(Message.obtain(null, what).apply { data = Bundle().apply(f) }) } }
                job = scope.launch {
                    val r = runCatching { copyFiles(b.getStringArrayList("de")!!.map(::File), File(b.getString("para")!!), b.getBoolean("mover"), b.getStringArrayList("raizes")!!) { p, n, t -> tell(PART) { putFloat("parte", p); putString("nome", n); putString("passagem", t) } } }
                    val e = r.exceptionOrNull(); if (e == null) tell(DONE) else tell(FAIL) { val x = e as? CopyTrouble ?: CopyTrouble(CopyTrouble.Kind.BROKEN); putString("tipo", x.kind.name); putString("valor", x.value) }
                }
            }
            STOP -> job?.cancel()
        }
        true
    })

    override fun onBind(i: Intent): IBinder = inbox.binder
    /** Terminou: o processo vai embora e devolve toda a memória. */
    override fun onDestroy() { scope.coroutineContext[Job]?.cancel(); super.onDestroy(); Handler(Looper.getMainLooper()).postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 600) }

    companion object {
        private const val START = 1; private const val STOP = 2; private const val PART = 3; private const val DONE = 4; private const val FAIL = 5

        /** Verdadeiro no processo que só carrega arquivos: nele, nada mais do launcher precisa acordar. */
        fun here(): Boolean = (if (Build.VERSION.SDK_INT >= 28) Application.getProcessName() else runCatching { File("/proc/self/cmdline").readText().trimEnd('\u0000') }.getOrDefault("")).endsWith(":copia")

        /** Copia ou move, no processo separado sempre que um dos lados pode ser retirado. */
        suspend fun carry(app: Context, roots: List<File>, from: List<File>, to: File, move: Boolean, say: (Float, String) -> Unit) {
            val r = roots.map { it.path }
            if ((from + to).none { f -> r.any { f.path == it || f.path.startsWith("$it/") } }) return withContext(Dispatchers.IO) { copyFiles(from, to, move, r) { p, n, _ -> say(p, n) } }
            var temp = ""
            try { withContext(Dispatchers.Main) { away(app, r, from, to, move) { p, n, t -> temp = t; say(p, n) } } }
            // O processo caiu no meio: o pedaço que ficou do lado que continua ligado não serve para nada.
            catch (e: CopyTrouble) { if (e.kind == CopyTrouble.Kind.PULLED && temp.isNotEmpty()) withContext(Dispatchers.IO) { runCatching { File(temp).deleteRecursively() } }; throw e }
        }

        private suspend fun away(app: Context, roots: List<String>, from: List<File>, to: File, move: Boolean, say: (Float, String, String) -> Unit) = suspendCancellableCoroutine<Unit> { k ->
            var link: Messenger? = null; var over = false; lateinit var line: ServiceConnection
            fun end(e: Throwable?) { if (over) return; over = true; runCatching { app.unbindService(line) }; if (k.isActive) { if (e == null) k.resume(Unit) else k.resumeWithException(e) } }
            val ear = Messenger(Handler(Looper.getMainLooper()) { m ->
                when (m.what) { PART -> if (!over) say(m.data.getFloat("parte"), m.data.getString("nome").orEmpty(), m.data.getString("passagem").orEmpty()); DONE -> end(null); FAIL -> end(CopyTrouble(CopyTrouble.Kind.valueOf(m.data.getString("tipo")!!), m.data.getString("valor").orEmpty())) }
                true
            })
            line = object : ServiceConnection {
                override fun onServiceConnected(n: ComponentName, b: IBinder) {
                    link = Messenger(b); if (over) return
                    val data = Bundle().apply { putStringArrayList("de", ArrayList(from.map { it.path })); putString("para", to.path); putBoolean("mover", move); putStringArrayList("raizes", ArrayList(roots)) }
                    runCatching { link!!.send(Message.obtain(null, START).apply { this.data = data; replyTo = ear }) }.onFailure { end(CopyTrouble(CopyTrouble.Kind.PULLED)) }
                }
                override fun onServiceDisconnected(n: ComponentName) = end(CopyTrouble(CopyTrouble.Kind.PULLED))
                override fun onBindingDied(n: ComponentName) = end(CopyTrouble(CopyTrouble.Kind.PULLED))
            }
            if (!app.bindService(Intent(app, Carrier::class.java), line, Context.BIND_AUTO_CREATE)) end(CopyTrouble(CopyTrouble.Kind.BROKEN))
            // Cancelar pede que ele apague o que ficou pela metade antes de sair.
            k.invokeOnCancellation { over = true; runCatching { link?.send(Message.obtain(null, STOP)) }; Handler(Looper.getMainLooper()).postDelayed({ runCatching { app.unbindService(line) } }, 1_500) }
        }
    }
}
