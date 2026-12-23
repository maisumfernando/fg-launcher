package com.fglauncher.app.system

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import java.util.concurrent.ConcurrentHashMap

/**
 * Quais avisos interessam. Uma TV traz dezenas de serviços que ninguém abre, e vários deles avisam o tempo todo: o Ginga, os do
 * fabricante, os do Android. Esses ficam calados, na tela e na lista. O que a pessoa instalou sempre pode avisar, e para cada
 * aplicativo ela pode decidir o contrário.
 */
object Quiet {
    /** O que se sabe de um aplicativo: veio na TV? Dá para abri-lo pela tela inicial? */
    class Sort(val factory: Boolean, val opens: Boolean, val label: String)

    /** Fabricantes de TV e de placas de TV: mesmo os que têm ícone são manutenção, propaganda ou loja deles. */
    private val MAKERS = listOf("com.tcl.", "com.tct.", "com.tcl", "com.ffalcon.", "com.mediatek.", "com.mtk.", "com.realtek.", "com.amlogic.", "com.droidlogic.", "com.hisense.", "com.vidaa.", "com.skyworth.", "com.xiaomi.", "com.mitv.", "com.sony.dtv", "com.philips.", "org.droidtv.", "com.cvte.", "com.toshiba.")
    /** Peças do próprio sistema. A loja e os aplicativos de vídeo do Google não estão aqui. */
    private val SYSTEM = listOf("android", "com.android.systemui", "com.android.settings", "com.android.tv.settings", "com.android.providers.", "com.google.android.gms", "com.google.android.apps.tv.", "com.google.android.tv", "com.google.android.katniss", "com.google.android.apps.mediashell", "com.google.android.tungsten.")

    private fun under(pkg: String, roots: List<String>) = roots.any { if (it.endsWith(".")) pkg.startsWith(it) else pkg == it || pkg.startsWith("$it.") }

    /** Um aplicativo interno da TV, que roda no fundo e não é da conta de ninguém. */
    fun inner(pkg: String, s: Sort): Boolean = when {
        // O Ginga é a interatividade da TV aberta. Cada fabricante o embute com um nome.
        "ginga" in pkg.lowercase() || Regex("\\bginga\\b", RegexOption.IGNORE_CASE).containsMatchIn(s.label) -> true
        // Quem instala um aplicativo instala algo que se abre. O que não se abre é peça, venha de onde vier.
        !s.opens -> true
        !s.factory -> false
        else -> under(pkg, MAKERS) || under(pkg, SYSTEM)
    }

    /** A escolha da pessoa vale mais que a regra. */
    fun speaks(pkg: String, choices: Map<String, Boolean>, s: Sort): Boolean = choices[pkg] ?: !inner(pkg, s)

    private val known = ConcurrentHashMap<String, Sort>()
    fun sort(app: Context, pkg: String, label: String): Sort = known.getOrPut(pkg) {
        val pm = app.packageManager
        val info = runCatching { pm.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS) }.getOrNull()
        Sort(info != null && info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0, pm.getLeanbackLaunchIntentForPackage(pkg) != null || pm.getLaunchIntentForPackage(pkg) != null, label)
    }
    fun forget(pkg: String) { known.remove(pkg) }
}

/** Um retângulo, em pontos da tela. */
data class Patch(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun over(o: Patch): Float = (minOf(right, o.right) - maxOf(left, o.left)).coerceAtLeast(0f) * (minOf(bottom, o.bottom) - maxOf(top, o.top)).coerceAtLeast(0f)
}

/** Onde há botões e letras na tela do launcher. O aviso procura um lugar vago em vez de cair por cima deles. */
object Vacant {
    private val busy = ConcurrentHashMap<String, Patch>()
    fun mark(id: String, p: Patch?) { if (p == null || p.right <= p.left || p.bottom <= p.top) busy.remove(id) else busy[id] = p }
    fun taken(): List<Patch> = busy.values.toList()

    /**
     * O melhor canto para uma janela de [w] por [h] numa tela de [sw] por [sh]: no alto, se couber sem cobrir nada; senão, onde cobrir
     * menos. Empatados, o mais perto do canto direito, onde os avisos costumam ficar.
     */
    fun find(w: Float, h: Float, sw: Float, sh: Float, taken: List<Patch>, edge: Float): Pair<Float, Float> {
        val step = sw / 96f; var best = edge to edge; var least = Float.MAX_VALUE
        for (y in listOf(edge, sh - h - edge)) {
            var x = sw - w - edge
            while (x >= edge) {
                val me = Patch(x - edge * 0.4f, y - edge * 0.3f, x + w + edge * 0.4f, y + h + edge * 0.3f)
                val cost = taken.sumOf { it.over(me).toDouble() }.toFloat() + if (y > edge) w * h * 0.12f else 0f
                if (cost < least - 0.5f) { least = cost; best = x to y }
                x -= step
            }
        }
        return best
    }
}
