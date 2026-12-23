package com.fglauncher.app.system

import android.service.dreams.DreamService
import android.view.KeyEvent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.fglauncher.app.Hub
import com.fglauncher.app.theme.FgTheme
import com.fglauncher.app.ui.CalmScreen
import com.fglauncher.app.ui.steers

/** O modo calmo como proteção de tela oficial da TV: funciona também quando outro aplicativo está aberto. */
class Screensaver : DreamService(), LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        val hub = Hub.get(this)
        val view = ComposeView(this).apply { setContent { val conf by hub.store.config.collectAsState(); FgTheme(conf) { CalmScreen(hub, conf.calmStyle) } } }
        window.decorView.setViewTreeLifecycleOwner(this)
        window.decorView.setViewTreeSavedStateRegistryOwner(this)
        setContentView(com.fglauncher.app.ui.kit.Firm(this).apply { addView(view) })
    }

    /** As setas para os lados trocam de vídeo, sem acordar a TV. Qualquer outra tecla acorda, como o Android faz. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = Hub.get(this).steers(event) || super.dispatchKeyEvent(event)

    /** O Android pode encerrar a proteção de tela antes de avisar que ela parou. Voltar de encerrada para criada derrubava o launcher inteiro. */
    private fun go(to: Lifecycle.State) { if (registry.currentState != Lifecycle.State.DESTROYED) registry.currentState = to }
    override fun onDreamingStarted() { super.onDreamingStarted(); go(Lifecycle.State.RESUMED) }
    override fun onDreamingStopped() { go(Lifecycle.State.CREATED); super.onDreamingStopped() }
    override fun onDestroy() { super.onDestroy(); go(Lifecycle.State.DESTROYED) }
}
