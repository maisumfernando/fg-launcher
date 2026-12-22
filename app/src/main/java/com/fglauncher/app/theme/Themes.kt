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
    /** Terceira e quarta cores, para os fundos animados e, nos temas de várias cores, para os ícones. */
    val thirdHue: Double = accentHue + 22,
    val fourthHue: Double = baseHue,
    /** Tema de várias cores: ícones e contorno do foco usam as quatro. */
    val party: Boolean = false,
    /** Força das cores nos fundos animados. */
    val vivid: Double = (accentChroma / 0.150).coerceIn(0.04, 1.0),
)

object Themes {
    val all = listOf(
        ThemeSpec("primavera", "Primavera", k("Azul vivo com coral, amarelo e verde"), 265.0, 0.012, 260.0, 0.200, 27.0, 0.200, accentLight = 0.76, thirdHue = 84.0, fourthHue = 152.0, party = true, vivid = 1.0),
        ThemeSpec("vidro", k("Vidro líquido"), k("Transparente, com reflexos nas bordas"), 250.0, 0.014, 255.0, 0.170, 330.0, 0.170, accentLight = 0.78, thirdHue = 60.0, fourthHue = 185.0, party = true, vivid = 0.95),
        ThemeSpec("arara", "Arara", k("Turquesa, laranja e sol"), 230.0, 0.014, 225.0, 0.150, 42.0, 0.180, accentLight = 0.79, thirdHue = 95.0, fourthHue = 180.0, party = true, vivid = 1.0),
        ThemeSpec("picole", "Picolé", k("Framboesa, menta e uva"), 350.0, 0.014, 352.0, 0.190, 182.0, 0.120, accentLight = 0.76, thirdHue = 70.0, fourthHue = 300.0, party = true, vivid = 0.95),
        ThemeSpec("papel", k("Da foto"), k("Pega as cores da foto que estiver no fundo"), 265.0, 0.016, 260.0, 0.150, 27.0, 0.150, thirdHue = 84.0, fourthHue = 152.0),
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

    /** O tema em uso. O "Da foto" nasce do matiz que predomina na imagem de fundo. */
    fun of(id: String, photoHue: Int): ThemeSpec = byId(id).let { t ->
        if (id != "papel" || photoHue < 0) t
        else { val h = photoHue.toDouble(); t.copy(baseHue = h, accentHue = h, secondHue = h + 65, thirdHue = h + 25, fourthHue = h - 45) }
    }
}

/** Todas as cores que a interface usa, em ARGB. */
data class Palette(
    val dark: Boolean,
    val party: Boolean,
    val base: Int,
    val surface: Int,
    val raised: Int,
    val line: Int,
    val text: Int,
    val muted: Int,
    val accent: Int,
    val onAccent: Int,
    val second: Int,
    val third: Int,
    val fourth: Int,
    val deep: Int,
    val danger: Int,
    /** As quatro tintas dos fundos animados. */
    val inks: List<Int>,
) {
    companion object {
        private fun inks(t: ThemeSpec, dark: Boolean): List<Int> {
            val tones = if (dark) listOf(0.50 to 0.170, 0.56 to 0.170, 0.75 to 0.145, 0.54 to 0.120) else listOf(0.760 to 0.125, 0.780 to 0.135, 0.885 to 0.140, 0.800 to 0.130)
            return listOf(t.accentHue, t.secondHue, t.thirdHue, t.fourthHue).mapIndexed { i, h -> Oklch.argb(tones[i].first - if (dark) t.depth else 0.0, tones[i].second * t.vivid * (if (!t.party && i == 1) 0.8 else 1.0), h) }
        }

        fun of(t: ThemeSpec, dark: Boolean): Palette = if (dark) {
            Palette(
                dark = true, party = t.party,
                base = Oklch.argb(0.195 - t.depth, t.baseChroma, t.baseHue),
                surface = Oklch.argb(0.245 - t.depth, t.baseChroma * 1.10, t.baseHue),
                raised = Oklch.argb(0.310 - t.depth, t.baseChroma * 1.20, t.baseHue),
                line = Oklch.argb(0.400 - t.depth, t.baseChroma * 1.20, t.baseHue),
                text = Oklch.argb(0.960, minOf(t.baseChroma, 0.016), t.baseHue + 15),
                muted = Oklch.argb(0.775, minOf(t.baseChroma * 1.1, 0.030), t.baseHue + 10),
                accent = Oklch.argb(t.accentLight, minOf(t.accentChroma, 0.170), t.accentHue),
                onAccent = Oklch.argb(0.200, minOf(t.accentChroma * 0.35, 0.05), t.accentHue),
                second = Oklch.argb(0.745, minOf(t.secondChroma, 0.160), t.secondHue),
                third = Oklch.argb(0.850, 0.140 * t.vivid, t.thirdHue),
                fourth = Oklch.argb(0.790, 0.140 * t.vivid, t.fourthHue),
                deep = Oklch.argb(0.140 - t.depth, t.baseChroma * 0.9, t.baseHue),
                danger = Oklch.argb(0.720, 0.160, 25.0),
                inks = inks(t, true),
            )
        } else {
            Palette(
                dark = false, party = t.party,
                base = Oklch.argb(0.962, minOf(t.baseChroma * 0.80, 0.018), t.baseHue + 4),
                surface = Oklch.argb(0.994, minOf(t.baseChroma * 0.22, 0.005), t.baseHue + 4),
                raised = Oklch.argb(0.930, minOf(t.baseChroma * 1.35, 0.030), t.baseHue + 4),
                line = Oklch.argb(0.868, minOf(t.baseChroma * 1.35, 0.034), t.baseHue + 4),
                text = Oklch.argb(0.245, minOf(t.baseChroma * 1.3, 0.036), t.baseHue),
                muted = Oklch.argb(0.460, minOf(t.baseChroma * 1.5, 0.040), t.baseHue),
                accent = Oklch.argb(0.530, minOf(t.accentChroma * 1.05, 0.215), t.accentHue - if (t.accentHue in 80.0..110.0) 14 else 0),
                onAccent = Oklch.argb(0.990, 0.006, t.accentHue),
                second = Oklch.argb(0.600, minOf(t.secondChroma * 1.05, 0.210), t.secondHue),
                third = Oklch.argb(0.700, 0.160 * t.vivid, t.thirdHue - if (t.thirdHue in 78.0..100.0) 12 else 0),
                fourth = Oklch.argb(0.590, 0.150 * t.vivid, t.fourthHue),
                deep = Oklch.argb(0.984, minOf(t.baseChroma * 0.5, 0.010), t.baseHue + 4),
                danger = Oklch.argb(0.520, 0.190, 25.0),
                inks = inks(t, false),
            )
        }
    }
}
