package com.fglauncher.app

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.BaseInputConnection
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.Motion
import com.fglauncher.app.core.t
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.FgTheme
import com.fglauncher.app.theme.Type
import com.fglauncher.app.theme.isDark
import com.fglauncher.app.ui.AmbientScreen
import com.fglauncher.app.ui.AppsScreen
import com.fglauncher.app.ui.Backdrop
import com.fglauncher.app.ui.CalmScreen
import com.fglauncher.app.ui.CentralPanel
import com.fglauncher.app.ui.HomeScreen
import com.fglauncher.app.ui.Onboarding
import com.fglauncher.app.ui.PhoneSheet
import com.fglauncher.app.ui.SearchScreen
import com.fglauncher.app.ui.SpeedSheet
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.OnBack
import com.fglauncher.app.ui.kit.Stage
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.pin
import com.fglauncher.app.ui.settings.SettingsScreen
import com.fglauncher.app.ui.settings.SupportSheet
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val hub by lazy { Hub.get(this) }
    private var touched by mutableLongStateOf(0L)
    private var calm by mutableStateOf(false)
    private var place by mutableStateOf(Place.HOME)
    private var homeAgain by mutableLongStateOf(0L)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        touched = System.currentTimeMillis()
        setContent {
            val conf by hub.store.config.collectAsState()
            LaunchedEffect(conf.language) { if (conf.language.isNotEmpty() && conf.language != I18n.current.tag) I18n.load(this@MainActivity, conf.language) }
            // No claro automático, a hora decide: confere de minuto em minuto.
            var dark by remember { mutableStateOf(conf.isDark()) }
            LaunchedEffect(conf.light) { while (true) { dark = hub.store.now.isDark(); delay(60_000) } }
            FgTheme(conf, dark) { CompositionLocalProvider(LocalLayoutDirection provides if (I18n.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) { Root() } }
        }
        immersive()
    }

    @Composable
    private fun Root() {
        val conf = Fg.conf
        var glow by remember { mutableStateOf<Color?>(null) }
        var toast by remember { mutableStateOf<String?>(null) }
        val pending by hub.pending.collectAsState()

        LaunchedEffect(touched, conf.calmAfter, conf.onboarded) {
            if (conf.calmAfter > 0 && conf.onboarded) { delay(conf.calmAfter * 60_000L); if (visible) calm = true }
        }
        LaunchedEffect(toast) { if (toast != null) { delay(3_600); toast = null } }

        Box(Modifier.fillMaxSize()) {
            if (!calm) Backdrop(hub, veiled = place != Place.HOME || !conf.onboarded, glow = glow.takeIf { place == Place.HOME && conf.tintFromApp })
            if (!conf.onboarded) Stage { Onboarding(hub) }
            else Stage {
                val modals = LocalModals.current
                fun go(to: Place) {
                    when (to) {
                        Place.CENTRAL -> modals.open { close -> Box(Modifier.fillMaxSize(), Alignment.CenterEnd) { CentralPanel(hub, floating = false, onClose = close, onPlace = { close(); place = it }) } }
                        Place.PHONE -> modals.open { close -> PhoneSheet(hub, close) }
                        Place.SPEED -> modals.open { close -> SpeedSheet(hub, close) }
                        Place.SUPPORT -> modals.open { close -> SupportSheet(hub, close) }
                        Place.SETTINGS -> if (conf.lockSettings && conf.pinHash.isNotEmpty()) modals.pin(t("Código dos ajustes"), conf.pinHash) { place = Place.SETTINGS } else place = Place.SETTINGS
                        else -> { modals.closeAll(); place = to }
                    }
                }
                LaunchedEffect(Unit) {
                    hub.events.collect { e ->
                        when (e) {
                            is UiEvent.Open -> go(e.place)
                            is UiEvent.Toast -> toast = e.text
                            is UiEvent.Calm -> { modals.closeAll(); calm = true }
                            is UiEvent.Text -> Unit
                        }
                    }
                }
                LaunchedEffect(pending) { pending?.let { hub.pending.value = null; calm = false; go(it) } }
                LaunchedEffect(homeAgain) { if (homeAgain > 0) { modals.closeAll(); place = Place.HOME } }
                OnBack(place != Place.HOME && modals.stack.isEmpty()) { place = Place.HOME }
                OnBack(place == Place.HOME && modals.stack.isEmpty()) { homeAgain = System.nanoTime() }
                val f = conf.motion.factor
                AnimatedContent(
                    place, Modifier.fillMaxSize(),
                    transitionSpec = {
                        if (conf.motion == Motion.REDUCED) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        else (fadeIn(tween((320 * f).toInt(), (70 * f).toInt())) + scaleIn(spring(0.86f, 320f), if (targetState == Place.HOME) 1.06f else 0.94f)) togetherWith (fadeOut(tween((170 * f).toInt())) + scaleOut(tween((240 * f).toInt()), if (targetState == Place.HOME) 0.95f else 1.05f))
                    }, label = "lugar",
                ) { where ->
                    when (where) {
                        Place.APPS -> AppsScreen(hub)
                        Place.AMBIENT -> AmbientScreen(hub)
                        Place.SETTINGS -> SettingsScreen(hub)
                        Place.SEARCH -> SearchScreen(hub, ::go)
                        else -> androidx.compose.runtime.CompositionLocalProvider(com.fglauncher.app.ui.kit.LocalShade provides if (conf.ambient == com.fglauncher.app.core.AmbientKind.PHOTO || conf.ambient == com.fglauncher.app.core.AmbientKind.AERIAL) androidx.compose.ui.graphics.Shadow(Fg.c.deep, blurRadius = 14f) else null) { HomeScreen(hub, homeAgain, onGlow = { glow = it }, onOpen = ::go) }
                    }
                }
            }
            AnimatedVisibility(calm, enter = fadeIn(tween(1_200)), exit = fadeOut(tween(260))) { CalmScreen(hub, conf.calmStyle) }
            AnimatedVisibility(toast != null, Modifier.align(Alignment.BottomCenter).padding(bottom = 34.dp), enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
                var last by remember { mutableStateOf("") }
                toast?.let { last = it }
                Glass(corner = 40.dp) { Txt(last, Type.label, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp), lines = 2) }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        touched = System.currentTimeMillis()
        if (calm) {
            // A primeira tecla só acorda; não aciona nada por engano.
            if (event.action == KeyEvent.ACTION_UP) calm = false
            return true
        }
        if (event.action == KeyEvent.ACTION_UP && hub.store.now.onboarded) when (event.keyCode) {
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SETTINGS, KeyEvent.KEYCODE_INFO -> { hub.events.tryEmit(UiEvent.Open(Place.CENTRAL)); return true }
            KeyEvent.KEYCODE_SEARCH -> { hub.events.tryEmit(UiEvent.Open(Place.SEARCH)); return true }
        }
        return super.dispatchKeyEvent(event)
    }

    /** Uma tecla vinda do celular. */
    fun press(code: Int) {
        if (code == KeyEvent.KEYCODE_HOME) { calm = false; homeAgain = System.nanoTime(); return }
        BaseInputConnection(window.decorView, true).apply { sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Apertar Início já estando no launcher volta ao começo; de novo, abre todos os aplicativos.
        if (intent.hasCategory(Intent.CATEGORY_HOME) || intent.action == Intent.ACTION_MAIN) { calm = false; homeAgain = System.nanoTime() }
    }

    override fun onResume() {
        super.onResume()
        hub.tv.keepHelper()
        visible = true
        current = this
        touched = System.currentTimeMillis()
        hub.tv.refresh()
        immersive()
    }

    override fun onPause() { visible = false; super.onPause() }
    override fun onDestroy() { if (current === this) current = null; super.onDestroy() }
    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) immersive() }

    private fun immersive() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.apply { hide(WindowInsets.Type.systemBars()); systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE }
        } else @Suppress("DEPRECATION") {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        }
    }

    companion object {
        @Volatile var visible = false
            private set
        @Volatile var current: MainActivity? = null
            private set
    }
}
