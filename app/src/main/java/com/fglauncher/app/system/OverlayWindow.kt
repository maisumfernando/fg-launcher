package com.fglauncher.app.system

import android.annotation.SuppressLint
import android.content.Context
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
class OverlayWindow(context: Context, private val windows: WindowManager, params: WindowManager.LayoutParams, private val onBack: (() -> Unit)? = null, content: @Composable () -> Unit) {
    private val owner = object : LifecycleOwner, SavedStateRegistryOwner {
        val registry = LifecycleRegistry(this)
        val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    }
    private val root = object : FrameLayout(context) {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK && onBack != null) {
                if (super.dispatchKeyEvent(event)) return true
                if (event.action == KeyEvent.ACTION_UP) onBack.invoke()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
    }

    init {
        owner.saved.performRestore(null)
        owner.registry.currentState = Lifecycle.State.CREATED
        root.setViewTreeLifecycleOwner(owner)
        root.setViewTreeSavedStateRegistryOwner(owner)
        root.addView(ComposeView(context).apply { setContent { androidx.compose.runtime.CompositionLocalProvider(com.fglauncher.app.ui.kit.LocalSolid provides true, content = content) } }, FrameLayout.LayoutParams(params.width.coerceAtLeast(-1), params.height))
        runCatching { windows.addView(root, params) }
        owner.registry.currentState = Lifecycle.State.RESUMED
        root.requestFocus(View.FOCUS_DOWN)
    }

    fun close() {
        if (owner.registry.currentState == Lifecycle.State.DESTROYED) return
        owner.registry.currentState = Lifecycle.State.DESTROYED
        runCatching { windows.removeView(root) }
    }
}
