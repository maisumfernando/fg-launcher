package com.fglauncher.app.system

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.UiEvent
import com.fglauncher.app.core.Arm
import com.fglauncher.app.core.Five
import com.fglauncher.app.core.Side
import com.fglauncher.app.core.t
import com.fglauncher.app.ui.AppStrip
import com.fglauncher.app.ui.FIVE_HEIGHT
import com.fglauncher.app.ui.FIVE_WIDTH
import com.fglauncher.app.ui.FivePanel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** O painel de cinco funções aberto agora: qual é, e que lado acabou de ser apertado. */
class LiveFive(val five: Five) { var hit by mutableStateOf<Arm?>(null); internal var hits by mutableStateOf(0) }

/**
 * O que os botões do controle fazem aparecer por cima de qualquer aplicativo: o painel de cinco funções, a barra de
 * aplicativos e a tela preta. São janelas pequenas, que só existem enquanto estão à vista.
 */
object Overs {
    private val main = Handler(Looper.getMainLooper())

    // ---- Painel de cinco funções ----

    private var window: OverlayWindow? = null
    private var live: LiveFive? = null
    private var hub: Hub? = null
    private val rest = Runnable { closeFive() }
    private var last = 0L
    val fiveOpen: Boolean get() = live != null
    /** Uma janela destas acabou de sair: a imagem de baixo ainda pode estar com ela. */
    private var gone = 0L

    /** O mesmo botão abre e fecha. */
    fun five(h: Hub, id: String) {
        val five = h.store.now.fives.firstOrNull { it.id == id }
        val was = live?.five?.id
        closeFive()
        if (five == null) { h.toast(t("Este painel não existe mais")); return }
        if (was == id) return
        hub = h
        val state = LiveFive(five)
        val side = five.side
        val w = Floats.open(h, focus = true, onBack = ::closeFive, place = {
            val d = h.app.resources.displayMetrics.density
            width = (FIVE_WIDTH.value * d).toInt(); height = (FIVE_HEIGHT.value * d).toInt()
            gravity = when (side) { Side.LEFT -> Gravity.CENTER_VERTICAL or Gravity.LEFT; Side.RIGHT -> Gravity.CENTER_VERTICAL or Gravity.RIGHT; Side.CENTER -> Gravity.CENTER }
        }) { FivePanel(h, state) }
        if (w == null) {
            // Sem licença para aparecer por cima dos outros, ele ainda serve dentro do launcher.
            if (MainActivity.visible) h.events.tryEmit(UiEvent.Show { close -> FivePanel(h, state, close) }) else Actions.needHelper(h)
            return
        }
        w.keys = ::fiveKey
        window = w; live = state
        rewind()
    }

    /** O ensaio já foi feito, ou não deve ser. */
    var warmed = false

    /**
     * O primeiro painel é o que mais demora a aparecer, porque o Android ainda está carregando o código que o desenha. Um ensaio
     * invisível, sem foco nem toque, logo que o assistente acorda, deixa a primeira vez de verdade tão rápida quanto as outras.
     */
    fun warm(h: Hub) {
        if (warmed || live != null || HelperService.instance == null) return
        warmed = true
        val five = h.store.now.fives.firstOrNull()
        if (five != null) {
            val density = h.app.resources.displayMetrics.density
            Floats.open(h, place = { width = (FIVE_WIDTH.value * density).toInt(); height = (FIVE_HEIGHT.value * density).toInt(); alpha = 0f }) { FivePanel(h, LiveFive(five)) }?.let { w -> main.postDelayed({ w.close() }, 1_200) }
        }
        main.postDelayed({ HelperService.instance?.warmPanel() }, if (five == null) 0 else 1_500)
    }

    private fun rewind() { main.removeCallbacks(rest); main.postDelayed(rest, 12_000) }

    /** Uma tecla com o painel aberto. Vem do assistente, antes de chegar ao aplicativo, ou da própria janela. */
    fun fiveKey(e: KeyEvent): Boolean {
        val s = live ?: return false
        if (e.keyCode == KeyEvent.KEYCODE_BACK) { if (e.action == KeyEvent.ACTION_UP) closeFive(); return true }
        val arm = arm(e.keyCode) ?: return false
        // Se a TV estava ocupada, a mesma tecla pode chegar pelos dois caminhos.
        if (e.action == KeyEvent.ACTION_DOWN && (e.repeatCount == 0 || s.five.stay && e.repeatCount % 3 == 0) && e.eventTime != last) { last = e.eventTime; use(s, arm) }
        return true
    }

    fun arm(code: Int): Arm? = when (code) {
        KeyEvent.KEYCODE_DPAD_UP -> Arm.UP; KeyEvent.KEYCODE_DPAD_RIGHT -> Arm.RIGHT; KeyEvent.KEYCODE_DPAD_DOWN -> Arm.DOWN; KeyEvent.KEYCODE_DPAD_LEFT -> Arm.LEFT
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> Arm.CENTER
        else -> null
    }

    fun use(s: LiveFive, arm: Arm, close: () -> Unit = ::closeFive) {
        val h = hub ?: return
        val id = s.five.at(arm)
        if (s === live) rewind()
        s.hit = arm; s.hits++
        if (id.isEmpty()) { main.postDelayed({ if (s.hit == arm) s.hit = null }, 160); return }
        if (s.five.stay) { Actions.run(h, id); main.postDelayed({ s.hit = null }, 170); return }
        // Um instante aceso, para se ver o que foi escolhido. Depois ele sai da frente, e só então a ação começa.
        main.removeCallbacks(rest)
        h.scope.launch { delay(130); close(); delay(30); Actions.run(h, id) }
    }

    fun closeFive() { main.removeCallbacks(rest); if (window != null) gone = SystemClock.uptimeMillis(); window?.close(); window = null; live = null }

    // ---- Barra de aplicativos ----

    private var strip: OverlayWindow? = null

    fun strip(h: Hub) {
        if (strip != null) { closeStrip(); return }
        closeFive()
        strip = Floats.open(h, focus = true, onBack = ::closeStrip, place = { width = WindowManager.LayoutParams.MATCH_PARENT; gravity = Gravity.BOTTOM }) { AppStrip(h, ::closeStrip) }
        if (strip == null) if (MainActivity.visible) h.events.tryEmit(UiEvent.Show { close -> AppStrip(h, close) }) else Actions.needHelper(h)
    }

    fun closeStrip() { if (strip != null) gone = SystemClock.uptimeMillis(); strip?.close(); strip = null }

    // ---- Tela preta, com o som ligado ----

    private var dark: View? = null
    val isDark: Boolean get() = dark != null

    fun black(h: Hub) {
        if (dark != null) { light(); return }
        val s = HelperService.instance ?: return Actions.needHelper(h)
        closeFive(); closeStrip()
        val view = BlackView(s)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Sem foco: o vídeo ou a música de baixo continuam como estavam. Acordada: a proteção de tela não entra por cima.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            android.graphics.PixelFormat.OPAQUE,
        )
        if (runCatching { s.getSystemService(WindowManager::class.java).addView(view, lp) }.isSuccess) { dark = view; woke = false }
    }

    private var woke = false
    /** Qualquer botão, menos os de volume, só traz a imagem de volta. */
    fun darkKey(e: KeyEvent): Boolean {
        if (dark == null || e.keyCode in KeyEvent.KEYCODE_VOLUME_UP..KeyEvent.KEYCODE_VOLUME_DOWN || e.keyCode == KeyEvent.KEYCODE_VOLUME_MUTE) return false
        if (e.action == KeyEvent.ACTION_DOWN) woke = true else if (woke) light()
        return true
    }

    fun light() { dark?.let { v -> runCatching { v.context.getSystemService(WindowManager::class.java).removeView(v) } }; dark = null }

    /** Espera a tela ficar limpa antes de fotografá-la ou de escrever nela. */
    suspend fun clear() { val left = 420 - (SystemClock.uptimeMillis() - gone); if (left > 0) delay(left) }

    /** Há uma janela destas com o foco. Um "voltar" agora fecharia a janela, e não o aplicativo de baixo. */
    val holding: Boolean get() = window != null || strip != null

    fun closeAll() { closeFive(); closeStrip(); light() }
}

@SuppressLint("ViewConstructor")
private class BlackView(context: Context) : View(context) { init { setBackgroundColor(Color.BLACK) } }
