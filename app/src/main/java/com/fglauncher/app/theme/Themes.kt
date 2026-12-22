package com.fglauncher.app.theme

import com.fglauncher.app.core.k

/** As matrizes de um tema. As cores finais, claras e escuras, saem delas em [Palette.of]. */
data class ThemeSpec(
    val id: String,
    val name: String,
    val note: String,
    val baseHue: Double,
    val baseChroma: Double,
    val accentHue: Double,
    val accentChroma: Double,
    val secondHue: Double,
    val secondChroma: Double,
    /** Luminosidade do destaque no modo escuro; amarelos pedem mais, azuis pedem menos. */
    val accentLight: Double = 0.78,
    /** Quanto escurecer o fundo do modo escuro além do padrão. */
    val depth: Double = 0.0,
)

object Themes {
    val all = listOf(
        ThemeSpec("cafe", "Café", k("Torra escura com crema"), 52.0, 0.026, 68.0, 0.105, 42.0, 0.115),
        ThemeSpec("ipe", "Ipê", k("Amarelo de agosto no cerrado"), 92.0, 0.016, 95.0, 0.155, 145.0, 0.10, accentLight = 0.86),
        ThemeSpec("jalapao", "Jalapão", k("Dunas alaranjadas no fim da tarde"), 38.0, 0.034, 55.0, 0.150, 210.0, 0.09, accentLight = 0.77),
        ThemeSpec("pitanga", "Pitanga", k("Vermelho maduro sobre folha"), 18.0, 0.028, 24.0, 0.180, 140.0, 0.10, accentLight = 0.70),
        ThemeSpec("caju", "Caju", k("Coral com castanha"), 30.0, 0.018, 42.0, 0.150, 95.0, 0.13, accentLight = 0.76),
        ThemeSpec("flamboyant", "Flamboyant", k("Rosa quente de rua florida"), 356.0, 0.026, 4.0, 0.165, 60.0, 0.13, accentLight = 0.73),
        ThemeSpec("acai", "Açaí", k("Roxo profundo com guaraná"), 318.0, 0.040, 322.0, 0.135, 30.0, 0.14, accentLight = 0.76),
        ThemeSpec("jacaranda", "Jacarandá", k("Lilás de copa aberta"), 292.0, 0.030, 294.0, 0.130, 200.0, 0.09, accentLight = 0.77),
        ThemeSpec("azulejo", "Azulejo", k("Cobalto sobre louça"), 262.0, 0.036, 256.0, 0.145, 85.0, 0.12, accentLight = 0.73),
        ThemeSpec("noronha", "Noronha", k("Mar raso, areia clara"), 222.0, 0.036, 205.0, 0.115, 88.0, 0.10, accentLight = 0.80),
        ThemeSpec("garoa", "Garoa", k("Cinza-azulado de manhã fria"), 240.0, 0.014, 235.0, 0.060, 60.0, 0.08, accentLight = 0.80),
        ThemeSpec("igarape", "Igarapé", k("Verde-água em sombra de mata"), 188.0, 0.030, 178.0, 0.115, 110.0, 0.11, accentLight = 0.81),
        ThemeSpec("mata", "Mata Atlântica", k("Folha molhada e luz filtrada"), 152.0, 0.028, 150.0, 0.140, 95.0, 0.12, accentLight = 0.79),
        ThemeSpec("mate", "Chimarrão", k("Erva fresca na cuia"), 122.0, 0.022, 122.0, 0.135, 52.0, 0.09, accentLight = 0.83),
        ThemeSpec("grafite", "Grafite", k("Preto e branco, sem distração"), 270.0, 0.000, 90.0, 0.006, 270.0, 0.004, accentLight = 0.93, depth = 0.07),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id } ?: all.first()
}

/** Todas as cores que a interface usa, em ARGB. */
data class Palette(
    val dark: Boolean,
    val base: Int,
    val surface: Int,
    val raised: Int,
    val line: Int,
    val text: Int,
    val muted: Int,
    val accent: Int,
    val onAccent: Int,
    val second: Int,
    val deep: Int,
    val swirl: Int,
    val danger: Int,
) {
    companion object {
        fun of(t: ThemeSpec, dark: Boolean): Palette = if (dark) {
            Palette(
                dark = true,
                base = Oklch.argb(0.185 - t.depth, t.baseChroma, t.baseHue),
                surface = Oklch.argb(0.235 - t.depth, t.baseChroma * 1.10, t.baseHue),
                raised = Oklch.argb(0.300 - t.depth, t.baseChroma * 1.20, t.baseHue),
                line = Oklch.argb(0.390 - t.depth, t.baseChroma * 1.20, t.baseHue),
                text = Oklch.argb(0.955, minOf(t.baseChroma, 0.018), t.baseHue + 15),
                muted = Oklch.argb(0.765, minOf(t.baseChroma * 1.1, 0.032), t.baseHue + 10),
                accent = Oklch.argb(t.accentLight, t.accentChroma, t.accentHue),
                onAccent = Oklch.argb(0.200, minOf(t.accentChroma * 0.35, 0.05), t.accentHue),
                second = Oklch.argb(0.720, t.secondChroma, t.secondHue),
                deep = Oklch.argb(0.125 - t.depth, t.baseChroma * 0.9, t.baseHue),
                swirl = Oklch.argb(0.430 - t.depth, minOf(t.accentChroma * 0.62, 0.11), (t.accentHue + t.baseHue) / 2 + if (kotlin.math.abs(t.accentHue - t.baseHue) > 180) 180 else 0),
                danger = Oklch.argb(0.720, 0.160, 25.0),
            )
        } else {
            Palette(
                dark = false,
                base = Oklch.argb(0.935, minOf(t.baseChroma * 0.75, 0.026), t.baseHue + 8),
                surface = Oklch.argb(0.972, minOf(t.baseChroma * 0.40, 0.012), t.baseHue + 8),
                raised = Oklch.argb(0.895, minOf(t.baseChroma * 0.95, 0.034), t.baseHue + 6),
                line = Oklch.argb(0.810, minOf(t.baseChroma * 1.05, 0.036), t.baseHue + 4),
                text = Oklch.argb(0.240, t.baseChroma * 1.1, t.baseHue),
                muted = Oklch.argb(0.445, t.baseChroma * 1.25, t.baseHue),
                accent = Oklch.argb(0.500, minOf(t.accentChroma * 0.95, 0.15), t.accentHue - if (t.accentHue in 80.0..110.0) 14 else 0),
                onAccent = Oklch.argb(0.985, 0.008, t.accentHue),
                second = Oklch.argb(0.530, t.secondChroma, t.secondHue),
                deep = Oklch.argb(0.880, minOf(t.baseChroma * 1.1, 0.040), t.baseHue + 6),
                swirl = Oklch.argb(0.840, minOf(t.accentChroma * 0.55, 0.085), t.accentHue),
                danger = Oklch.argb(0.520, 0.180, 25.0),
            )
        }
    }
}
