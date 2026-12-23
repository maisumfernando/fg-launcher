package com.fglauncher.app

import android.app.Instrumentation
import android.app.UiAutomation
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull

/**
 * Lê as telas do launcher por dentro: os textos à mostra, onde cada um está e qual item tem o foco. A ferramenta comum só
 * enxerga isso com um leitor de tela ligado, e o launcher em teste não pode depender de um.
 */
class Leitor(private val ins: Instrumentation) {
    /** Um texto ou um botão à mostra. */
    class Peca(val texto: String, val caixa: Rect, val botao: Boolean, val foco: Boolean, val clara: Boolean = false, val letras: Rect = caixa) { override fun toString() = "\"$texto\" em ${caixa.left.toInt()},${caixa.top.toInt()} a ${caixa.right.toInt()},${caixa.bottom.toInt()}" }

    /** As janelas abertas. Antes do Android 10 não havia pergunta pronta para isso, mas o campo ainda podia ser lido. */
    @Suppress("PrivateApi", "DiscouragedPrivateApi", "UNCHECKED_CAST")
    private fun janelas(): List<View> = if (android.os.Build.VERSION.SDK_INT >= 29) WindowInspector.getGlobalWindowViews() else {
        val c = Class.forName("android.view.WindowManagerGlobal"); (c.getDeclaredField("mViews").apply { isAccessible = true }.get(c.getMethod("getInstance").invoke(null)) as List<View>).toList()
    }

    private fun roots(v: View): List<RootForTest> = (if (v is RootForTest) listOf(v) else emptyList()) + (if (v is ViewGroup) (0 until v.childCount).flatMap { roots(v.getChildAt(it)) } else emptyList())
    private fun words(n: SemanticsNode): List<String> = (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()) + (n.config.getOrNull(SemanticsProperties.ContentDescription) ?: emptyList()) + n.children.flatMap(::words)

    /** Só o que está mesmo na tela: o que fica pronto nos bastidores não conta. */
    fun pecas(): List<Peca> {
        val out = ArrayList<Peca>()
        ins.runOnMainSync {
            for (w in janelas()) if (w.isShown && w.hasWindowFocus()) for (r in roots(w)) for (n in r.semanticsOwner.getAllSemanticsNodes(false)) {
                if (!n.layoutInfo.isPlaced || n.boundsInRoot.isEmpty) continue
                val own = (n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }).orEmpty()
                val button = n.config.getOrNull(SemanticsActions.OnClick) != null; val focus = n.config.getOrNull(SemanticsProperties.Focused) == true
                val laid = if (own.isEmpty()) null else ArrayList<androidx.compose.ui.text.TextLayoutResult>().also { l -> n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(l) }.firstOrNull()
                val light = laid?.layoutInput?.style?.color?.let { it.luminance() > 0.4f } == true
                if (own.isEmpty() && !button && !focus) continue
                val at = n.positionInRoot
                // Um texto centralizado ocupa só o meio da própria caixa: aqui, onde estão as letras.
                val ink = laid?.takeIf { it.lineCount > 0 }?.let { l -> val x0 = (0 until l.lineCount).minOf { l.getLineLeft(it) }; val x1 = (0 until l.lineCount).maxOf { l.getLineRight(it) }; if (x0 < 0 || x1 > n.size.width + 1) null else Rect(at.x + x0, at.y, at.x + x1, at.y + n.size.height) }
                out += Peca(if (button || focus) words(n).joinToString(" | ") else own, Rect(at.x, at.y, at.x + n.size.width, at.y + n.size.height), button, focus, light, ink ?: Rect(at.x, at.y, at.x + n.size.width, at.y + n.size.height))
            }
        }
        return out
    }
    /** Textos com um pedaço de letra cortado, em cima ou embaixo, por falta de altura. Reticências no fim da linha não contam. */
    fun cortados(): List<String> {
        val out = ArrayList<String>()
        ins.runOnMainSync { for (w in janelas()) if (w.isShown) for (r in roots(w)) for (n in r.semanticsOwner.getAllSemanticsNodes(false)) {
            if (!n.layoutInfo.isPlaced || n.boundsInRoot.isEmpty) continue
            val l = ArrayList<androidx.compose.ui.text.TextLayoutResult>().also { l -> n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(l) }.firstOrNull() ?: continue
            if (l.multiParagraph.height > l.size.height + 1.5f) out += "${l.layoutInput.text.text.take(40)} (${l.multiParagraph.height.toInt()} em ${l.size.height})"
        } }
        return out.distinct()
    }
    /** Textos que não couberam e terminaram em reticências. Num nome de arquivo é normal; num botão, não. */
    fun encurtados(): List<String> {
        val out = ArrayList<String>()
        ins.runOnMainSync { for (w in janelas()) if (w.isShown) for (r in roots(w)) for (n in r.semanticsOwner.getAllSemanticsNodes(false)) {
            if (!n.layoutInfo.isPlaced || n.boundsInRoot.isEmpty) continue
            val l = ArrayList<androidx.compose.ui.text.TextLayoutResult>().also { l -> n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(l) }.firstOrNull() ?: continue
            if (l.lineCount > 0 && l.isLineEllipsized(l.lineCount - 1)) out += l.layoutInput.text.text.take(60)
        } }
        return out.distinct()
    }
    fun textos() = pecas().map { it.texto }
    fun tem(texto: String) = pecas().any { texto in it.texto }
    /** O item em foco, ou nulo se o foco se perdeu. O grupo que envolve a tela também recebe foco, mas não é um item. */
    fun foco(): Peca? = pecas().filter { it.foco && it.botao }.minByOrNull { it.caixa.width * it.caixa.height }
    fun espera(ms: Long = 4_000, ok: () -> Boolean): Boolean { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { if (ok()) return true; Thread.sleep(60) }; return ok() }
}

/**
 * Um controle remoto de verdade para o Android: os botões entram pelo mesmo caminho dos de um controle ligado à TV, e por
 * isso passam pelo assistente do launcher. O comando "input keyevent" pula essa parte.
 */
class Controle(ins: Instrumentation) : AutoCloseable {
    /** Sinais que o Android não conhece, como os dos botões de aplicativo dos controles de TV: chegam sem nome, só com o número. */
    val semNome = listOf(743, 747, 752)
    private val pipes = ins.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommandRw("uinput -")
    private val out = ParcelFileDescriptor.AutoCloseOutputStream(pipes[1])
    private val codes = mapOf(KeyEvent.KEYCODE_HOME to 172, KeyEvent.KEYCODE_BACK to 158, KeyEvent.KEYCODE_DPAD_UP to 103, KeyEvent.KEYCODE_DPAD_DOWN to 108, KeyEvent.KEYCODE_DPAD_LEFT to 105, KeyEvent.KEYCODE_DPAD_RIGHT to 106, KeyEvent.KEYCODE_DPAD_CENTER to 353, KeyEvent.KEYCODE_MENU to 139, KeyEvent.KEYCODE_VOLUME_MUTE to 113, KeyEvent.KEYCODE_VOLUME_UP to 115, KeyEvent.KEYCODE_PROG_RED to 398)
    init { say("""{"id":1,"command":"register","name":"Controle de teste","vid":6353,"pid":11330,"bus":"bluetooth","configuration":[{"type":100,"data":[1]},{"type":101,"data":[${(codes.values + semNome).joinToString(",")}]}]}"""); Thread.sleep(1_500) }
    private fun say(s: String) { out.write((s + "\n").toByteArray()); out.flush() }
    fun aperta(vararg keys: Int, gap: Long = 180, hold: Long = 40) = keys.forEach { k -> val c = codes.getValue(k); say("""{"id":1,"command":"inject","events":[1,$c,1,0,0,0]}"""); Thread.sleep(hold); say("""{"id":1,"command":"inject","events":[1,$c,0,0,0,0]}"""); Thread.sleep(gap) }
    /** O mesmo, pelo número do sinal. */
    fun sinal(code: Int, times: Int = 1, gap: Long = 110, hold: Long = 40) = repeat(times) { say("""{"id":1,"command":"inject","events":[1,$code,1,0,0,0]}"""); Thread.sleep(hold); say("""{"id":1,"command":"inject","events":[1,$code,0,0,0,0]}"""); Thread.sleep(gap) }
    override fun close() { runCatching { out.close() }; runCatching { pipes[0].close() } }
}

/** Quantos decodificadores de vídeo este aplicativo está segurando, segundo o próprio Android. [dump] vem de "dumpsys media.resource_manager". */
fun decodificadores(dump: String): Int {
    val l = dump.lines(); val i = l.indexOfFirst { "Pid: ${android.os.Process.myPid()}" in it }
    return if (i < 0) 0 else l.drop(i + 1).takeWhile { "Pid:" !in it && "Events" !in it }.count { it.trim().startsWith("Client") }
}
