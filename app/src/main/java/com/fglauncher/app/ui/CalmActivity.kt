package com.fglauncher.app.ui

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import com.fglauncher.app.Hub
import com.fglauncher.app.theme.FgTheme
import kotlinx.coroutines.delay

/**
 * A proteção de tela do launcher por cima de outro aplicativo, no lugar da que veio na TV. É uma tela comum, e não uma proteção de tela
 * do Android, de propósito: durante uma dessas, a TV desliga pelo relógio dela mesmo com música tocando, e só uma tela comum pode pedir
 * para ficar acesa. Qualquer botão devolve o aplicativo que estava aberto.
 */
class CalmActivity : ComponentActivity() {
    private val hub by lazy { Hub.get(this) }
    private var waking = 0
    private var shownAt = 0L

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) } else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK))
        setContentView(com.fglauncher.app.ui.kit.Firm(this).apply {
            addView(ComposeView(this@CalmActivity).apply {
                setContent {
                    val conf by hub.store.config.collectAsState()
                    LaunchedEffect(Unit) { while (true) { delay(20_000); if (hub.vigil.spent) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } }
                    FgTheme(conf) { CalmScreen(hub, conf.calmStyle) }
                }
            })
        })
    }

    override fun onResume() {
        super.onResume(); now = this
        if (shownAt == 0L) shownAt = SystemClock.elapsedRealtime()
        hub.vigil.resting { window.decorView.hasWindowFocus() }
    }

    override fun onStop() {
        super.onStop(); if (now === this) now = null
        hub.vigil.risen()
        // Outra coisa tomou a tela, ou ela apagou: ao voltar, a pessoa quer o aplicativo dela, e não a proteção. Logo no começo,
        // porém, a proteção da TV ainda está saindo, e esta tela para e recomeça.
        if (shownAt > 0 && SystemClock.elapsedRealtime() - shownAt > 5_000) finish()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (hub.vigil.mine(event)) return true
        hub.vigil.touched()
        if (hub.steers(event)) return true
        // Os botões de volume servem à música que está tocando.
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || event.keyCode == KeyEvent.KEYCODE_VOLUME_MUTE) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN) { if (event.repeatCount == 0) waking = event.keyCode } else if (event.action == KeyEvent.ACTION_UP && waking == event.keyCode) { waking = 0; finish() }
        return true
    }

    override fun finish() { super.finish(); @Suppress("DEPRECATION") overridePendingTransition(0, android.R.anim.fade_out) }

    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (!has) return
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.apply { hide(WindowInsets.Type.systemBars()); systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE }
        } else @Suppress("DEPRECATION") { window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY }
    }

    companion object {
        /** A que está à mostra. */
        @Volatile var now: Activity? = null
            private set
        fun open(context: Context) = runCatching {
            context.startActivity(Intent(context, CalmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION), ActivityOptions.makeCustomAnimation(context, android.R.anim.fade_in, 0).toBundle())
        }
    }
}
