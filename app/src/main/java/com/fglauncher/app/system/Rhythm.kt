package com.fglauncher.app.system

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.KeyEvent
import androidx.compose.runtime.mutableIntStateOf
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.Place
import com.fglauncher.app.UiEvent
import com.fglauncher.app.core.k
import com.fglauncher.app.ui.kit.Pulse
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * O ritmo da interface na TV de verdade. Conta, enquanto a pessoa usa, quantos quadros se perderam; se a TV não dá conta da
 * nitidez que o launcher escolheu sozinho, ele passa a desenhar em menos pontos. E faz a mesma medida a pedido, passeando pelas
 * telas, para o número poder ser visto ou fotografado. Nada disso sai da TV.
 */
object Rhythm {
    /** Quadros que chegaram e quadros que deviam ter chegado e não chegaram. */
    class Count { var came = 0; var lost = 0; var worst = 0f
        fun add(gap: Float, frame: Float) { came++; val n = (gap / frame).roundToInt() - 1; if (n > 0) lost += n.coerceAtMost(30); if (gap > worst) worst = gap }
        /** Quantos por cento dos quadros faltaram. */
        val missing: Float get() = if (came + lost == 0) 0f else lost * 100f / (came + lost)
    }

    // ---- No uso de todo dia ----

    private var day = Count()
    private var calls = 0
    /** Muda quando a largura do desenho deve ser escolhida de novo. */
    val changed = mutableIntStateOf(0)

    /** Um quadro de uma animação em curso. */
    fun beat(gap: Long, frame: Long) {
        if (walking) return
        day.add(gap / 1e6f, frame / 1e6f)
        // A cada meio minuto de movimento, confere.
        if (day.came < WINDOW) return
        val c = day; day = Count(); calls++; Diary.round(c.came, c.missing, c.worst)
        // Logo depois de instalar ou de ligar a TV, tudo atrasa: a primeira conta não vale.
        if (calls > 1 && c.missing > LIMIT) MainActivity.current?.let { ease(it, c.missing) }
    }

    /** Se quem escolheu a nitidez foi o launcher, e ela está acima da mais leve, desce para a mais leve. */
    private fun ease(a: Context, missing: Float): Boolean {
        if (Hub.get(a).store.now.sharpness != 0 || !Sharpness.lighten(a)) return false
        Log.i("FG", "faltaram %.0f%% dos quadros: a interface passa a ser desenhada em menos pontos".format(missing)); changed.intValue++
        return true
    }

    private const val WINDOW = 1_800
    private const val LIMIT = 7f

    // ---- A pedido ----

    /** Uma parte do passeio: a tela, a média de quadros por segundo, quantos por cento faltaram e a maior espera, em milésimos. */
    data class Part(val name: String, val rate: Int, val missing: Float, val worst: Int)
    /** [width]: em quantos pontos de largura se desenha, numa tela de [screen]; [eased]: por causa desta medida, a nitidez desceu. */
    data class Report(val parts: List<Part>, val hz: Int, val width: Int, val screen: Int, val eased: Boolean, val stopped: Boolean, val facts: String) {
        val missing: Float get() = if (parts.isEmpty()) 0f else parts.map { it.missing }.average().toFloat()
        override fun toString() = parts.joinToString("; ") { "${it.name}: ${it.rate} por segundo, faltaram ${"%.1f".format(it.missing)}%, pior ${it.worst} ms" } + "; $hz Hz, $width de $screen"
    }

    @Volatile var walking = false
        private set
    var last: Report? = null
        private set
    private var trip: Job? = null

    /** Uma tecla de verdade durante o passeio o encerra: a TV é da pessoa. */
    fun interrupt() { trip?.cancel() }

    private class Ticks : Choreographer.FrameCallback {
        val count = Count(); private val frame = Pulse.frame / 1e6f; private var last = 0L; private var on = true; private val from = SystemClock.uptimeMillis()
        init { Choreographer.getInstance().postFrameCallback(this) }
        override fun doFrame(now: Long) { if (!on) return; if (last != 0L) count.add((now - last) / 1e6f, frame); last = now; Choreographer.getInstance().postFrameCallback(this) }
        fun part(name: String): Part { on = false; val s = (SystemClock.uptimeMillis() - from) / 1000f; return Part(name, (count.came / s).roundToInt().coerceAtMost((1000f / frame).roundToInt()), count.missing, count.worst.roundToInt()) }
    }

    /** O passeio: as mesmas teclas do controle, uma tela depois da outra, por uns quarenta segundos. No fim, [done]. */
    fun walk(a: MainActivity, hub: Hub, done: (Report) -> Unit) {
        if (walking) return
        walking = true
        val parts = ArrayList<Part>(); var whole = false
        val left = KeyEvent.KEYCODE_DPAD_LEFT; val right = KeyEvent.KEYCODE_DPAD_RIGHT; val up = KeyEvent.KEYCODE_DPAD_UP; val down = KeyEvent.KEYCODE_DPAD_DOWN
        suspend fun keys(gap: Long, vararg k: Int) { for (x in k) { a.press(x); delay(gap) } }
        suspend fun part(name: String, what: suspend () -> Unit) { val t = Ticks(); what(); parts += t.part(name) }
        fun many(n: Int, k: Int) = IntArray(n) { k }
        suspend fun visit(place: Place, name: String, what: suspend () -> Unit) { a.press(KeyEvent.KEYCODE_HOME); delay(900); hub.events.tryEmit(UiEvent.Open(place)); delay(1_600); part(name, what) }
        trip = hub.scope.launch {
            try {
                a.press(KeyEvent.KEYCODE_HOME); delay(1_400)
                part(HOME_SIDE) { repeat(3) { keys(140, *many(6, right), *many(6, left)) } }
                part(HOME_DOWN) { repeat(3) { keys(190, *many(4, down), *many(4, up)) } }
                visit(Place.CENTRAL, k("Painel rápido")) { repeat(3) { keys(170, down, down, down, right, up, up, up, left) } }
                visit(Place.APPS, k("Todos os aplicativos")) { repeat(2) { keys(160, right, right, right, down, down, down, left, left, left, up, up, up) } }
                val c = hub.store.now
                if (!(c.lockSettings && c.pinHash.isNotEmpty())) visit(Place.SETTINGS, k("Ajustes")) { keys(170, *many(9, down), *many(9, up)) }
                visit(Place.AMBIENT, k("Papel de parede")) { keys(190, *many(4, down), right, right, right, *many(3, down), *many(6, up)) }
                whole = true
            } finally {
                walking = false; trip = null
                a.press(KeyEvent.KEYCODE_HOME)
                val screen = hub.app.resources.displayMetrics.widthPixels; val width = Sharpness.saved(a).let { if (it == 0) screen else it }
                val r = Report(parts.toList(), (1e9f / Pulse.frame).roundToInt(), width, screen, false, !whole, com.fglauncher.app.desk.Pace.facts(hub))
                val eased = whole && r.missing > LIMIT && ease(a, r.missing)
                last = r.copy(eased = eased); Log.i("FG", "fluidez: $r")
                if (parts.isNotEmpty()) { delay(if (whole) 700 else 0); done(last!!) }
                // Só nos arquivos de teste: o diário dos engasgos vai junto, para quem investiga.
                if (whole && Diary.on) Diary.save(hub)?.let { hub.toast(com.fglauncher.app.core.t("Relatório guardado junto das capturas")) }
            }
        }
    }

    val HOME_SIDE = k("Tela inicial, para os lados")
    val HOME_DOWN = k("Tela inicial, para cima e para baixo")
}
