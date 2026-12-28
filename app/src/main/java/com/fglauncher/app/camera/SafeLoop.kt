package com.fglauncher.app.camera

import android.os.Looper
import android.os.Process
import java.util.concurrent.CountDownLatch

/**
 * A linha em que o reprodutor do Android conversa com uma câmera. Ele espera respostas dentro do padrão: a uma que não traz o número da pergunta, ou que
 * vem torta, ele responde com um erro solto nesta linha, e um erro solto encerra o aplicativo. Aqui o erro é recebido, contado a quem pediu a imagem, e
 * a linha continua de pé até o reprodutor ser fechado.
 */
internal class SafeLoop(private val onFall: (Throwable) -> Unit) : Thread("FG câmera reprodutor") {
    private val ready = CountDownLatch(1)
    private var mine: Looper? = null
    val looper: Looper get() { ready.await(); return mine!! }
    @Volatile private var done = false

    init { isDaemon = true; start() }

    override fun run() {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO) }
        Looper.prepare(); mine = Looper.myLooper(); ready.countDown()
        while (true) {
            try { Looper.loop(); return } catch (e: Throwable) {
                if (done) return
                last = e; android.util.Log.w("FG", "câmera: o reprodutor caiu com a resposta dela", e); runCatching { onFall(e) }
            }
        }
    }

    fun quit() { done = true; looper.quitSafely() }

    /** O último erro recebido, para os testes. */
    companion object { @Volatile var last: Throwable? = null }
}
