package com.fglauncher.app.system

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.ViewCompat
import com.fglauncher.app.BuildConfig
import java.lang.reflect.Field

/**
 * Há alguém lendo a tela? Com qualquer serviço de acessibilidade ligado, o Compose refaz, a cada tecla e a cada décimo de
 * segundo de rolagem, a lista de tudo o que há na tela, para contá-la a um leitor. O assistente do controle é um desses
 * serviços, e não lê nada: numa TV isso custava um quadro perdido a cada passo. Aqui se descobre se há mesmo um leitor. Sem
 * ele, a interface não prepara essa lista; com ele, como o TalkBack, tudo é descrito como sempre.
 */
object Reader {
    /** Um serviço de acessibilidade ligado. [fromMaker]: veio com a TV e não é do Google. */
    data class Helper(val pkg: String, val feedback: Int, val events: Int, val seesWindows: Boolean, val fromMaker: Boolean)

    private val asked = mutableStateOf(true)
    /** Verdadeiro quando a tela precisa ser descrita a alguém. */
    val needed: Boolean get() = asked.value

    private var hearing = false

    fun check(context: Context) {
        val app = context.applicationContext
        val am = app.getSystemService(AccessibilityManager::class.java) ?: return
        if (!hearing) {
            hearing = true
            runCatching { am.addAccessibilityStateChangeListener { look(app, am) }; am.addTouchExplorationStateChangeListener { look(app, am) } }
            if (android.os.Build.VERSION.SDK_INT >= 33) runCatching { am.addAccessibilityServicesStateChangeListener { look(app, am) } }
        }
        look(app, am)
    }

    /** Cada vez que um serviço de acessibilidade liga, desliga ou muda: a biblioteca da interface refaz a lista deles, e é preciso dizer de novo. */
    var turn by mutableIntStateOf(0); private set

    /**
     * Diz à biblioteca que desenha a interface se há quem escute. Sem a parte dela que descreve a tela, o resto não muda: o foco, as teclas e o
     * toque são outra coisa. Se um dia ela mudar por dentro e isto não encontrar o lugar, fica tudo como sempre foi, só que mais lento.
     */
    fun tell(view: View) {
        if (BuildConfig.DEBUG) return
        val scribe = ViewCompat.getAccessibilityDelegate(view) ?: return
        val spot = place ?: runCatching { scribe.javaClass.getDeclaredField("_enabledServices").apply { isAccessible = true } }.onFailure { Log.w("FG", "a interface continua sendo descrita", it) }.getOrNull()?.also { place = it } ?: return
        runCatching { if (!needed) spot.set(scribe, emptyList<AccessibilityServiceInfo>()) else if ((spot.get(scribe) as? List<*>)?.isEmpty() == true) spot.set(scribe, null) }
    }
    private var place: Field? = null

    private fun look(app: Context, am: AccessibilityManager) {
        // Os testes de tela encontram tudo por essa mesma lista.
        if (BuildConfig.DEBUG) return
        asked.value = runCatching {
            val on = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).orEmpty().map { s ->
                val info = s.resolveInfo?.serviceInfo; val pkg = info?.packageName.orEmpty()
                Helper(pkg, s.feedbackType, s.eventTypes, s.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT != 0, (info?.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM != 0 && !pkg.startsWith("com.google."))
            }
            needs(on, app.packageName, am.isTouchExplorationEnabled)
        }.getOrDefault(true)
        turn++
    }

    /** Sem serviço nenhum, o Compose já não prepara lista nenhuma: fica como está. Na dúvida, a tela é descrita. */
    internal fun needs(on: List<Helper>, me: String, touch: Boolean): Boolean = on.isEmpty() || touch || on.any { it.pkg != me && reads(it) }

    private const val VOICES = AccessibilityServiceInfo.FEEDBACK_SPOKEN or AccessibilityServiceInfo.FEEDBACK_BRAILLE or AccessibilityServiceInfo.FEEDBACK_AUDIBLE or AccessibilityServiceInfo.FEEDBACK_HAPTIC or AccessibilityServiceInfo.FEEDBACK_VISUAL
    /** O que só um leitor, ou quem comanda a tela pela voz ou por um botão, pede ao Android. */
    private const val STEPS = android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED or android.view.accessibility.AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED

    private fun reads(h: Helper): Boolean = when {
        h.feedback and VOICES != 0 -> true
        h.pkg.startsWith("com.google.android") -> true
        h.fromMaker -> false
        else -> h.seesWindows && h.events and STEPS != 0
    }
}
