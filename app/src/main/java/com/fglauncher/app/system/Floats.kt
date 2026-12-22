package com.fglauncher.app.system

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.provider.Settings
import android.view.Display
import android.view.WindowManager
import androidx.compose.runtime.Composable
import com.fglauncher.app.Hub

/**
 * Janelas por cima do que estiver aberto. Pelo assistente do controle, quando ligado; sem ele, como na edição leve, pela
 * licença "Aparecer sobre outros aplicativos".
 */
object Floats {
    fun can(hub: Hub): Boolean = HelperService.instance != null || Settings.canDrawOverlays(hub.app)

    /**
     * @param focus a janela recebe os botões do controle; sem isto, eles continuam no aplicativo de baixo.
     * @param place tamanho e posição.
     * @return nulo se o Android não deixou.
     */
    fun open(hub: Hub, focus: Boolean = false, awake: Boolean = false, onBack: (() -> Unit)? = null, place: WindowManager.LayoutParams.() -> Unit, content: @Composable () -> Unit): OverlayWindow? {
        val helper = HelperService.instance
        val context = helper ?: if (Settings.canDrawOverlays(hub.app)) free(hub.app) else return null
        // Sem o assistente, o Android deixa meio transparente toda janela que não aceita toques. Numa TV não há toque a preservar.
        val through = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or if (helper != null) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            if (helper != null) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                (if (focus) WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL else through) or
                (if (awake) WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else 0),
            PixelFormat.TRANSLUCENT,
        ).apply(place)
        return OverlayWindow(context, context.getSystemService(WindowManager::class.java), lp, onBack, content).takeIf { it.shown }
    }

    private fun free(app: Context): Context {
        if (Build.VERSION.SDK_INT < 30) return app
        val screen = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY) ?: return app
        return runCatching { app.createDisplayContext(screen).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null) }.getOrDefault(app)
    }
}
