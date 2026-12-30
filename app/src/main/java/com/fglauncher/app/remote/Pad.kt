package com.fglauncher.app.remote

import com.fglauncher.app.Hub
import com.fglauncher.app.mouse.MouseEvents
import com.fglauncher.app.system.HelperService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.InputStream
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.hypot
import kotlin.math.pow

/**
 * O trackpad do celular. A página da TV abre uma linha direta com o launcher e manda por ela só números: quanto o dedo
 * andou, se tocou, se rolou. A linha é um [Cord].
 */
class Pad(private val hub: Hub) {
    private val open = AtomicInteger()
    private val state = MutableStateFlow(false)
    /** Há um celular servindo de trackpad agora. */
    val on: StateFlow<Boolean> = state
    private var own: Pair<android.app.Activity, ScreenTarget>? = null
    private var app: Pair<HelperService, AppTarget>? = null
    /** Só os testes ouvem aqui: cada comando que chegou do celular. */
    internal var heard: ((String) -> Unit)? = null

    /** A tela que recebe o dedo. Troca sozinha quando a TV troca de tela. */
    private fun target(): PadTarget? {
        val front = Front.now
        if (front !== own?.first) { own?.second?.leave(); own = null }
        if (front != null) { app?.second?.leave(); app = null; return front as? PadTarget ?: own?.second ?: ScreenTarget(hub, front).also { own = front to it } }
        val s = HelperService.instance ?: run { app = null; return null }
        if (app?.first !== s) app = s to AppTarget(hub, s)
        return app?.second
    }

    private fun drop() { own?.second?.leave(); own = null; app?.second?.leave(); app = null }

    // ---- A linha ----

    suspend fun talk(socket: Socket, input: InputStream, headers: Map<String, String>) {
        val cord = Cord.open(socket, input, headers) ?: return
        val line = Channel<String>(Channel.UNLIMITED)
        val scope = CoroutineScope(Dispatchers.Main.immediate)
        val hand: Job = scope.launch { try { work(line) } finally { } }
        val news: Job = CoroutineScope(Dispatchers.IO).launch { tell(cord) }
        state.value = open.incrementAndGet() > 0
        try { while (true) { val m = cord.read() ?: break; if (m.isNotEmpty()) line.send(m) } }
        finally {
            hand.cancel(); news.cancel()
            val left = open.decrementAndGet(); state.value = left > 0
            scope.launch { runCatching { target()?.release() }; if (left == 0) drop() }
        }
    }

    /** Conta ao celular em que tela a TV está e se há um campo esperando texto, só quando isso muda. */
    private suspend fun tell(cord: Cord) {
        var had = ""
        while (true) {
            val t = kotlinx.coroutines.withContext(Dispatchers.Main) { runCatching { target() }.getOrNull() }
            val now = "${t?.where ?: "none"},${if (kotlinx.coroutines.withContext(Dispatchers.Main) { t?.typing == true }) 1 else 0}"
            if (now != had) { had = now; if (runCatching { cord.send(now) }.isFailure) return }
            delay(350)
        }
    }

    // ---- O que cada mensagem faz ----

    private suspend fun work(line: Channel<String>) {
        for (first in line) {
            var m = first
            heard?.invoke(m)
            // Do apontador da apresentação só interessa onde o dedo está agora.
            while (m.startsWith("p,")) { val next = line.tryReceive().getOrNull() ?: break; heard?.invoke(next); if (!next.startsWith("p,")) obey(m); m = next }
            // Se a TV se atrasou, os movimentos à espera viram um só: o ponteiro alcança o dedo em vez de repetir o caminho.
            while (m.startsWith("m,") || m.startsWith("s,")) {
                val next = line.tryReceive().getOrNull() ?: break; heard?.invoke(next)
                if (next.take(2) == m.take(2)) { val a = m.split(','); val b = next.split(','); m = "${a[0]},${num(a, 1) + num(b, 1)},${num(a, 2) + num(b, 2)},${maxOf(num(a, 3), num(b, 3))}" }
                else { obey(m); m = next; if (!m.startsWith("m,") && !m.startsWith("s,")) break }
            }
            obey(m)
        }
    }

    private fun num(l: List<String>, i: Int) = l.getOrNull(i)?.toFloatOrNull()?.takeIf { it.isFinite() } ?: 0f

    private fun obey(m: String) {
        // O apontador da apresentação não é o ponteiro da tela: ele diz onde o dedo está sobre a imagem do slide.
        if (m.startsWith("p,")) { val at = m.split(','); val k = com.fglauncher.app.slides.Talk.now.value ?: return; if (at.size > 2) k.point(num(at, 1), num(at, 2)); num(at, 3).takeIf { it > 0f }?.let(k::open); return }
        val t = target() ?: return
        val l = m.split(',', limit = if (m.startsWith("t,")) 2 else 6)
        val scale = hub.app.resources.displayMetrics.widthPixels / 1920f
        when (l[0]) {
            // Devagar, o ponteiro anda pouco e acerta o alvo; depressa, atravessa a tela num gesto só.
            "m" -> { val dx = num(l, 1); val dy = num(l, 2); val pace = num(l, 3).coerceIn(0f, 6f); val k = (1.15f + 1.7f * (pace / 1.1f).coerceAtMost(1.9f).pow(1.25f)) * scale * hub.store.now.desk.phoneSpeed / 100f; if (hypot(dx, dy) > 0f) t.move(dx * k, dy * k) }
            "s" -> { val k = 2.1f * scale * if (hub.store.now.desk.natural) -1f else 1f; t.scroll(num(l, 1) * k, num(l, 2) * k) }
            "c" -> t.click(when (l.getOrNull(1)) { "2" -> MouseEvents.RIGHT; "3" -> MouseEvents.MIDDLE; else -> MouseEvents.LEFT })
            "d" -> t.press()
            "u" -> t.release()
            "z" -> t.pinch(num(l, 1).toInt(), num(l, 2).coerceIn(0.2f, 5f))
            "g" -> l.getOrNull(1)?.takeIf { it in WAYS }?.let(t::sweep)
            "k" -> num(l, 1).toInt().takeIf { it in KEYS }?.let { t.key(it, num(l, 2).toInt() and MASK) }
            "t" -> t.write(l.getOrNull(1).orEmpty().take(4_000))
            "b" -> t.erase(num(l, 1).toInt().coerceIn(1, 200))
        }
    }

    private companion object {
        val WAYS = setOf("up", "down", "left", "right")
        val KEYS = setOf(4, 19, 20, 21, 22, 61, 66, 67, 82, 92, 93, 111, 112, 122, 123) + (29..54) + (7..16)
        const val MASK = 0x1000 or 0x1 or 0x2 or 0x2000 or 0x10 or 0x40
    }
}
