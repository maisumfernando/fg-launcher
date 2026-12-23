package com.fglauncher.app.system

import android.app.Activity
import android.content.Context
import android.util.Log
import com.fglauncher.app.ui.ArtRoom
import com.fglauncher.app.ui.kit.Pulse

/**
 * Nitidez e taxa da interface. Numa TV que dá ao aplicativo uma tela de 4K, escolhe em quantos pontos vale desenhar: o
 * máximo que a placa de vídeo pinta com folga dentro de um quadro. A medida é feita uma vez e guardada.
 */
object Sharpness {
    private fun notes(c: Context) = c.getSharedPreferences("placa", Context.MODE_PRIVATE)
    private fun full(c: Context) = c.resources.displayMetrics.widthPixels

    /** A escolha da última vez, para a primeira imagem já sair certa; 0 quando não há o que economizar. */
    fun saved(c: Context): Int = notes(c).getInt("largura", if (full(c) > 2100) 1920 else 0)

    /** A escolha automática não coube no tempo de um quadro: daqui em diante, a mais leve. Falso quando ela já é a mais leve. */
    fun lighten(c: Context): Boolean { if (full(c) <= 2100 || saved(c) in 1..1920) return false; notes(c).edit().putBoolean("leve", true).apply(); return true }

    suspend fun pick(c: Context, wish: Int): Int {
        val full = full(c)
        // Quem escolhe a nitidez com as próprias mãos zera o que o launcher tinha concluído sozinho.
        if (wish != 0) notes(c).edit().remove("leve").apply()
        val best = when {
            full <= 2100 -> 0
            wish >= full -> 0
            wish > 0 -> wish
            notes(c).getBoolean("leve", false) -> 1920
            else -> {
                val power = notes(c).getFloat("forca", 0f).takeIf { it > 0f } ?: (ArtRoom.strength() ?: 0.5f).also { notes(c).edit().putFloat("forca", it).apply() }
                // Cada ponto da tela é pintado umas três vezes: fundo, cartões e textos. O resto do quadro fica de reserva.
                val room = Pulse.frame / 1e6f * 0.36f
                listOf(full, 2560).firstOrNull { w -> w * (w * 9L / 16) * 3.2f / 1e6f / power <= room }?.let { if (it >= full) 0 else it } ?: 1920
            }
        }
        notes(c).edit().putInt("largura", best).apply()
        Log.i("FG", "interface em ${if (best == 0) full else best} pontos de largura, numa tela de $full")
        return best
    }

    /** As taxas que a tela oferece na resolução atual, da maior para a menor. */
    fun rates(a: Activity): List<Int> {
        @Suppress("DEPRECATION") val d = a.windowManager.defaultDisplay
        val now = d.mode
        return d.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.map { Math.round(it.refreshRate) }.distinct().sortedDescending()
    }

    /** Pede uma taxa ao sistema (0 deixa como está) e acerta o relógio das animações pela que estiver valendo. */
    fun rate(a: Activity, wish: Int) {
        @Suppress("DEPRECATION") val d = a.windowManager.defaultDisplay
        val now = d.mode
        val mode = if (wish == 0) null else d.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.firstOrNull { Math.round(it.refreshRate) == wish }
        val p = a.window.attributes
        if (p.preferredDisplayModeId != (mode?.modeId ?: 0)) { p.preferredDisplayModeId = mode?.modeId ?: 0; a.window.attributes = p }
        Pulse.frame = (1e9 / (mode?.refreshRate ?: d.refreshRate)).toLong().coerceIn(4_000_000L, 42_000_000L)
    }
}
