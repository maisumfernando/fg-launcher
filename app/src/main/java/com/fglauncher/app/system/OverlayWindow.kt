package com.fglauncher.app.system

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/** Uma janela com Compose dentro, criada por um serviço, por cima do aplicativo que estiver aberto. */
@SuppressLint("ViewConstructor")
class OverlayWindow(context: Context, private val windows: WindowManager, private val params: WindowManager.LayoutParams, private val onBack: (() -> Unit)? = null, content: @Composable () -> Unit) {
    private val owner = object : LifecycleOwner, SavedStateRegistryOwner {
        val registry = LifecycleRegistry(this)
        val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    }
    private val root = object : com.fglauncher.app.ui.kit.Firm(context) {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            Fluid.touch()
            if (keys?.invoke(event) == true || HelperService.instance?.owns(event) == true) return true
            if (pace.skips(event)) return true
            if (event.keyCode == KeyEvent.KEYCODE_BACK && onBack != null) {
                if (super.dispatchKeyEvent(event)) return true
                if (event.action == KeyEvent.ACTION_UP) onBack.invoke()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
    }

    private val pace = Pace()
    /** Botões do controle, antes de a janela os receber. Só chegam aqui com ela em foco: ver [listen]. */
    var keys: ((KeyEvent) -> Boolean)? = null

    /** Passa a receber os botões do controle, ou os devolve ao aplicativo de baixo. */
    fun listen(on: Boolean) {
        val quiet = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if ((params.flags and quiet == 0) == on) return
        params.flags = if (on) (params.flags and quiet.inv()) or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL else (params.flags or quiet) and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL.inv()
        runCatching { windows.updateViewLayout(root, params) }
        if (on) root.requestFocus(View.FOCUS_DOWN)
    }

    /** O Android aceitou a janela. */
    val shown: Boolean

    init {
        owner.saved.performRestore(null)
        owner.registry.currentState = Lifecycle.State.CREATED
        root.setViewTreeLifecycleOwner(owner)
        root.setViewTreeSavedStateRegistryOwner(owner)
        root.addView(ComposeView(context).apply { setContent { androidx.compose.runtime.CompositionLocalProvider(com.fglauncher.app.ui.kit.LocalSolid provides true, content = content) } }, FrameLayout.LayoutParams(params.width.coerceAtLeast(-1), params.height))
        shown = runCatching { windows.addView(root, params) }.isSuccess
        owner.registry.currentState = Lifecycle.State.RESUMED
        root.requestFocus(View.FOCUS_DOWN)
    }

    /** O lugar dela na tela, em pontos. */
    internal fun box(): Patch { val at = IntArray(2); root.getLocationOnScreen(at); return Patch(at[0].toFloat(), at[1].toFloat(), (at[0] + root.width).toFloat(), (at[1] + root.height).toFloat()) }

    /** Muda o tamanho ou o lugar da janela aberta. */
    fun move(change: WindowManager.LayoutParams.() -> Unit) {
        params.change()
        (root.getChildAt(0)?.layoutParams)?.let { it.width = params.width.coerceAtLeast(-1); it.height = params.height; root.getChildAt(0).layoutParams = it }
        runCatching { windows.updateViewLayout(root, params) }
    }

    fun close() {
        if (owner.registry.currentState == Lifecycle.State.DESTROYED) return
        owner.registry.currentState = Lifecycle.State.DESTROYED
        leave(windows, root)
    }

    companion object {
        /**
         * O assistente está sendo desligado. Nas TVs com o Android 13 e o 14, o Android manda a cada janela um recado disso, e a janela que se fechou antes
         * de o recado chegar derruba o launcher inteiro: ele procura nela o que já não existe (ViewRootImpl.getAccessibilityFocusedRect). Por isso, na
         * despedida, as janelas somem da tela na hora e só são devolvidas ao Android depois do recado.
         */
        internal var parting = false

        /** Tira uma janela da tela: ver [parting]. */
        internal fun leave(windows: WindowManager, view: View) {
            if (!parting) { runCatching { windows.removeView(view) }; return }
            view.visibility = View.GONE
            Handler(Looper.getMainLooper()).postDelayed({ runCatching { windows.removeView(view) } }, 600)
        }
    }
}
