package com.fglauncher.app.ui.kit

import android.content.Context
import android.graphics.Rect
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.ui.platform.AbstractComposeView
import com.fglauncher.app.mouse.Reins

/**
 * A moldura de toda janela do launcher. Quando o Android já tirou uma janela da tela e ainda não avisou, ele diz por um instante que ela
 * tem zero de largura. Acontece, por exemplo, se a TV desliga o assistente com o painel rápido aberto. Uma interface medida assim faz contas
 * negativas e derruba o launcher inteiro, e com ele a tela inicial. Aqui essa medida para na porta: o conteúdo fica com a última que valia.
 */
open class Firm(context: Context) : FrameLayout(context) {
    private var blank = false

    override fun onMeasure(w: Int, h: Int) {
        blank = guard && (none(w) || none(h))
        if (blank) setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h)) else super.onMeasure(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { if (!blank) super.onLayout(changed, l, t, r, b); reins?.settled() }

    // ---- O mouse ----

    /** Quem cuida do mouse de verdade nesta tela. */
    var reins: Reins? = null
    /** Quem quiser ver uma tecla antes do teclado da tela. Verdadeiro fica com ela. */
    var early: ((KeyEvent) -> Boolean)? = null

    /** Segura o foco se ninguém aqui dentro o tem, sem escolher nenhum item. */
    fun grip() { if (hasFocus()) return; isFocusable = true; isFocusableInTouchMode = true; defaultFocusHighlightEnabled = false; val was = descendantFocusability; descendantFocusability = FOCUS_BLOCK_DESCENDANTS; requestFocus(); descendantFocusability = was }

    override fun dispatchKeyEventPreIme(e: KeyEvent): Boolean {
        reins?.let { r -> if (r.key(e)) return true; if (e.action == KeyEvent.ACTION_DOWN) r.other() }
        return early?.invoke(e) == true || super.dispatchKeyEventPreIme(e)
    }
    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean { reins?.see(e); return super.dispatchGenericMotionEvent(e) }
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        fun pass() = reins?.touch(e) { super.dispatchTouchEvent(it) } ?: super.dispatchTouchEvent(e)
        if (e.actionMasked != MotionEvent.ACTION_DOWN || e.getToolType(0) != MotionEvent.TOOL_TYPE_MOUSE) return pass()
        var lead = findFocus()?.takeIf(::keeps); val at = Rect()
        val ear = ViewTreeObserver.OnGlobalFocusChangeListener { _, v -> if (v != null && keeps(v) && v.getGlobalVisibleRect(at) && at.contains(e.x.toInt(), e.y.toInt())) lead = v }
        viewTreeObserver.addOnGlobalFocusChangeListener(ear)
        val used = try { pass() } finally { viewTreeObserver.removeOnGlobalFocusChangeListener(ear) }
        lead?.let { v -> val now = findFocus(); if (now !== v && now?.onCheckIsTextEditor() != true && v.isAttachedToWindow && v.isShown) v.requestFocus() }
        return used
    }

    /**
     * A cada clique de mouse, o Compose tira o foco de quem o tinha, mesmo que o clique caia no próprio texto ou num botão da
     * barra dele. Num computador não é assim: o documento, a folha ou a página em uso, ou a que acabou de ser clicada, fica com
     * o teclado, e só outro campo de texto o toma.
     */
    private fun keeps(v: View) = (v.onCheckIsTextEditor() || v is WebView) && v.parent !is AbstractComposeView
    override fun dispatchCapturedPointerEvent(e: MotionEvent) = reins?.drive(e) == true || super.dispatchCapturedPointerEvent(e)
    override fun onPointerCaptureChange(has: Boolean) { super.onPointerCaptureChange(has); reins?.hold(has) }
    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) reins?.review() }

    override fun dispatchApplyWindowInsets(i: WindowInsets): WindowInsets = super.dispatchApplyWindowInsets(i).also { reins?.settled() }

    private fun none(spec: Int) = MeasureSpec.getMode(spec) != MeasureSpec.UNSPECIFIED && MeasureSpec.getSize(spec) < LEAST

    internal companion object {
        const val LEAST = 24
        /** Só os testes desligam, para saber o que aconteceria sem ela. */
        @Volatile var guard = true
    }
}
