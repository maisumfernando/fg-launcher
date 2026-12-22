package com.fglauncher.ponte

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

/**
 * Copiar aqui, colar na TV. Vem desligado. Desde o Android 10, um aplicativo só enxerga o que foi copiado enquanto está em
 * foco; por isso há dois níveis: com o FG Ponte aberto, basta ligar; em qualquer aplicativo, precisa também da permissão de
 * acessibilidade, que aqui só avisa que alguém tocou em "Copiar". O texto vai direto para a TV da casa e para mais ninguém.
 */
object Copia {
    private fun prefs(c: Context) = c.getSharedPreferences("ponte", Context.MODE_PRIVATE)
    fun on(c: Context) = prefs(c).getBoolean("copia", false)
    fun set(c: Context, v: Boolean) = prefs(c).edit().putBoolean("copia", v).apply()
    fun everywhere(c: Context) = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().contains(ComponentName(c, Copiou::class.java).flattenToString())

    /** Só o que mudou desde a última vez, e guardado como um resumo: o texto em si não fica neste celular. */
    @Volatile private var last = 0

    /** Lê o que foi copiado e manda. O que outro aplicativo marcou como sigiloso, como uma senha de gerenciador, não sai do celular. */
    fun send(c: Context, force: Boolean = false) {
        if (!force && !on(c)) return
        val clip = runCatching { c.getSystemService(ClipboardManager::class.java).primaryClip }.getOrNull() ?: return
        if (clip.itemCount == 0 || !clip.description.hasMimeType("text/*")) return
        if (Build.VERSION.SDK_INT >= 24 && clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true && !force) return
        val text = clip.getItemAt(0).text?.toString() ?: return
        if (text.isBlank() || !force && text.hashCode() == last) return
        last = text.hashCode()
        post(c, text) { }
    }

    fun post(c: Context, text: String, done: (Boolean) -> Unit) {
        val address = Tv.address(c) ?: return done(false)
        Net.run { val ok = runCatching { Net.send("$address/clip", text.take(20_000)) == 200 }.getOrDefault(false); Handler(Looper.getMainLooper()).post { done(ok) } }
    }
}

/**
 * Percebe que alguém tocou em "Copiar" e, só então, olha a área de transferência por um instante. Não tem acesso ao conteúdo das
 * telas: a configuração do serviço nem pede isso ao Android.
 */
class Copiou : AccessibilityService() {
    private val hand = Handler(Looper.getMainLooper())
    private val words by lazy { setOf(getString(android.R.string.copy), getString(android.R.string.cut)).map { it.lowercase() } }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (!Copia.on(this) || e.packageName == packageName) return
        val said = (e.text.joinToString(" ") + " " + (e.contentDescription ?: "")).trim().lowercase()
        if (said.isEmpty() || said.length > 90) return
        if (words.none { it in said } && ROOTS.none { it in said }) return
        hand.removeCallbacks(look); hand.postDelayed(look, 260)
    }

    /** Uma janela de um ponto, invisível, só para o Android deixar ler. Dura uma fração de segundo. */
    private val look = Runnable {
        val windows = getSystemService(WindowManager::class.java)
        val dot = object : View(this) {
            private var used = false
            fun leave() { if (!used) { used = true; runCatching { windows.removeView(this) } } }
            override fun onWindowFocusChanged(has: Boolean) { if (has && !used) { Copia.send(this@Copiou); post(::leave) } }
        }
        val p = WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM, PixelFormat.TRANSLUCENT)
        if (runCatching { windows.addView(dot, p) }.isSuccess) hand.postDelayed(dot::leave, 700)
    }

    override fun onInterrupt() = Unit

    /** Copiar e parentes, para os aplicativos que têm um botão próprio, como "Copiar link". */
    private companion object { val ROOTS = listOf("copi", "copy", "kopier", "kopyala", "копир", "скопир", "コピー", "复制", "拷贝", "نسخ", "कॉपी", "salin") }
}

/** Duas portas sem permissão nenhuma: "Compartilhar" e o menu que aparece ao selecionar um texto. */
class Envia : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val text = (intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT) ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT))?.toString()
        val app = applicationContext
        if (Tv.address(this) == null) startActivity(Intent(this, MainActivity::class.java))
        else if (!text.isNullOrBlank()) Copia.post(this, text) { ok -> Toast.makeText(app, if (ok) R.string.sent else R.string.away, Toast.LENGTH_SHORT).show() }
        finish()
    }
}
