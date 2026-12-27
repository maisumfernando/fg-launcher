package com.fglauncher.app.ui

import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.UiEvent
import com.fglauncher.app.core.I18n
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.FgTheme
import com.fglauncher.app.theme.Type
import com.fglauncher.app.system.Sharpness
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Palco
import com.fglauncher.app.ui.kit.Stage
import com.fglauncher.app.ui.kit.Txt
import kotlinx.coroutines.delay

/** Base das telas próprias (câmeras, canais, arquivos, reprodutor): tema, idioma, avisos e tela cheia. */
abstract class ScreenActivity : ComponentActivity() {
    protected val hub by lazy { Hub.get(this) }
    protected open val keepOn = false

    /** Desenha na largura que a placa de vídeo da TV aguenta com folga, como a tela inicial. Não serve a telas com vídeo. */
    protected open val staged = false

    @Composable protected abstract fun Content()

    /** Efeitos que precisam das janelas da tela, mas não desenham nada. */
    @Composable protected open fun Over() {}

    override fun dispatchKeyEvent(event: android.view.KeyEvent) = frame?.reins?.key(event) == true || hub.vigil.touched().let { false } || com.fglauncher.app.system.HelperService.instance?.owns(event) == true || super.dispatchKeyEvent(event)

    /** Como a mesa chama esta tela quando a empresta: ao fechar, é à mesa que se volta. */
    protected open val lent = ""

    /** Quem abriu esta tela estava no launcher, e não num aplicativo por baixo do painel rápido. */
    private var fromHome = true
    private fun came() { fromHome = com.fglauncher.app.system.HelperService.instance?.front.let { it == null || it == packageName || hub.tv.stock(it) } }

    /**
     * Fechar uma tela do launcher leva à tela inicial dele. Deixar o Android escolher o que vem por baixo quase sempre dá certo; quando a
     * tela inicial tinha sido desmontada para poupar memória, o que vinha era a tela de fábrica da TV.
     */
    override fun finish() {
        if (!isFinishing && !hub.backToDesk(lent) && fromHome && this !is com.fglauncher.app.desk.DesktopActivity && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) runCatching { com.fglauncher.app.system.Actions.home(this, reset = false) }
        super.finish()
    }

    override fun onNewIntent(intent: android.content.Intent) { super.onNewIntent(intent); came() }

    /** A moldura desta tela, por onde o mouse passa. */
    private var frame: com.fglauncher.app.ui.kit.Firm? = null

    override fun onCreate(state: Bundle?) {
        came()
        super.onCreate(state)
        if (keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val screen: @Composable () -> Unit = {
            val conf by hub.store.config.collectAsState()
            FgTheme(conf) {
                CompositionLocalProvider(LocalLayoutDirection provides if (I18n.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    var toast by remember { mutableStateOf<String?>(null) }
                    LaunchedEffect(Unit) { hub.events.collect { if (it is UiEvent.Toast) toast = it.text } }
                    LaunchedEffect(toast) { if (toast != null) { delay(3_600); toast = null } }
                    Box(Modifier.fillMaxSize().background(Fg.c.base)) {
                        Stage { Content(); Over(); frame?.let { f -> if (this@ScreenActivity !is com.fglauncher.app.desk.DesktopActivity) MouseMenu(hub, f) } }
                        toast?.let { Glass(Modifier.align(Alignment.BottomCenter).padding(bottom = 34.dp), corner = 40.dp) { Txt(it, Type.label, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp), lines = 2) } }
                    }
                }
            }
        }
        if (!staged) return setContentView(com.fglauncher.app.ui.kit.Firm(this).apply { com.fglauncher.app.mouse.Reins.fit(this@ScreenActivity, this); frame = this; addView(ComposeView(this@ScreenActivity).apply { setContent(screen) }) })
        val palco = Palco(this).also { it.tag = Palco.TAG; frame = it; if (this !is com.fglauncher.app.desk.DesktopActivity) com.fglauncher.app.mouse.Reins.fit(this, it) }
        setContentView(palco)
        palco.content.setContent(screen)
        palco.draw(Sharpness.saved(this))
    }

    override fun onResume() { super.onResume(); com.fglauncher.app.system.Reader.check(this); com.fglauncher.app.remote.Front.enter(this) }
    override fun onPause() { com.fglauncher.app.remote.Front.leave(this); super.onPause() }

    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (!has) return
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.apply { hide(WindowInsets.Type.systemBars()); systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE }
        } else @Suppress("DEPRECATION") { window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY }
    }
}
