package com.fglauncher.app.slides.office

import kotlin.math.pow
import kotlin.math.roundToInt

/** As cores, as letras e os estilos de um tema do Office. */
class Theme(root: Node?) {
    private val el = root?.kid("themeElements")
    val colors: Map<String, Tone> = el?.kid("clrScheme")?.kids.orEmpty().mapNotNull { c -> c.kids.firstOrNull()?.let { v -> Paints.plain(v)?.let { c.name to it } } }.toMap()
    private val fontRoot = el?.kid("fontScheme")
    val major = fontRoot?.at("majorFont", "latin")?.get("typeface").orEmpty(); val minor = fontRoot?.at("minorFont", "latin")?.get("typeface").orEmpty()
    private val look = el?.kid("fmtScheme")
    fun fill(i: Int): Node? = if (i >= 1001) look?.kid("bgFillStyleLst")?.kids?.getOrNull(i - 1001) else look?.kid("fillStyleLst")?.kids?.getOrNull(i - 1)
    fun line(i: Int): Node? = look?.kid("lnStyleLst")?.kids?.getOrNull(i - 1)
    fun effect(i: Int): Node? = look?.kid("effectStyleLst")?.kids?.getOrNull(i - 1)?.kid("effectLst")
}

/** Traduz cores e preenchimentos. [map] diz que cor do tema cada nome usa neste slide; [own] é a cor que a forma passa ao estilo dela. */
class Paints(val theme: Theme, val map: Map<String, String>, private val own: Tone? = null, private val measure: (String) -> Pair<Double, Double>? = { null }, private val image: (String) -> String?) {
    fun with(t: Tone?) = Paints(theme, map, t, measure, image)

    private fun named(s: String): Tone? = if (s == "phClr") own else theme.colors[map[s] ?: MAP[s] ?: s] ?: theme.colors[s]

    /** A primeira cor dentro deste elemento. */
    fun tone(n: Node?): Tone? { val c = n?.kids?.firstOrNull { it.name in COLORS } ?: return null; return of(c) }
    fun of(c: Node): Tone? { val base = (if (c.name == "schemeClr") named(c["val"].orEmpty()) else raw(c)) ?: return null; return if (c.kids.isEmpty()) base else bend(base, c.kids) }

    /** O preenchimento descrito num elemento de propriedades, ou nulo quando ele não diz nada e vale o herdado. */
    fun fill(p: Node?): Fill? { val f = p?.kids?.firstOrNull { it.name in FILLS } ?: return null; return fillOf(f) }
    fun fillOf(f: Node): Fill? = when (f.name) {
        "noFill" -> Fill.None
        "solidFill" -> tone(f)?.let { Fill.Flat(it) }
        "gradFill" -> {
            val stops = f.kid("gsLst")?.all("gs").orEmpty().mapNotNull { g -> tone(g)?.let { ((g.num("pos") ?: 0.0) / 100_000).coerceIn(0.0, 1.0) to it } }.sortedBy { it.first }
            val path = f.kid("path"); val to = path?.kid("fillToRect")
            if (stops.isEmpty()) null else if (path != null) Fill.Fade(stops, null, path["path"] == "circle", mid(to?.num("l"), to?.num("r")), mid(to?.num("t"), to?.num("b"))) else Fill.Fade(stops, (f.kid("lin")?.num("ang") ?: 0.0) / 60_000)
        }
        "blipFill" -> photo(f)
        "pattFill" -> Fill.Weave(f["prst"].orEmpty(), tone(f.kid("fgClr")) ?: Tone.BLACK, tone(f.kid("bgClr")) ?: Tone.WHITE)
        else -> null
    }
    private fun mid(a: Double?, b: Double?): Double { val l = (a ?: 0.0) / 100_000; val r = 1 - (b ?: 0.0) / 100_000; return ((l + r) / 2).coerceIn(0.0, 1.0) }

    fun photo(f: Node): Fill? {
        val b = f.kid("blip") ?: return null
        val src = b.rel("embed")?.let(image) ?: return null
        val s = f.kid("srcRect"); fun side(k: String) = (s?.num(k) ?: 0.0) / 100_000
        val crop = if (s == null || s.attrs.isEmpty()) null else doubleArrayOf(side("l"), side("t"), side("r"), side("b")).takeIf { c -> c.any { it != 0.0 } && c[0] + c[2] < 0.98 && c[1] + c[3] < 0.98 }
        return Fill.Photo(src, crop, (b.kid("alphaModFix")?.num("amt") ?: 100_000.0) / 100_000, f.kid("tile")?.let { t -> measure(src)?.let { (a, c) -> doubleArrayOf(a * (t.num("sx") ?: 100_000.0) / 100_000, c * (t.num("sy") ?: 100_000.0) / 100_000).takeIf { it[0] >= 1 && it[1] >= 1 } } })
    }

    /** O contorno. [base] é o do tema, de onde vem o que a forma não diz. */
    fun line(l: Node?, base: Node? = null): Line? {
        if (l == null && base == null) return null
        val f = fill(l) ?: fill(base) ?: return null; val tone = f.main ?: return null
        val w = (l?.num("w") ?: base?.num("w") ?: 9_525.0) / Forms.EMU
        fun end(k: String) = l?.kid(k) ?: base?.kid(k)
             fun kind(e: Node?) = e?.get("type")?.takeIf { it != "none" }.orEmpty()
             fun size(e: Node?) = when (e?.get("w")) { "sm" -> 2.0; "lg" -> 5.0; else -> 3.0 }
        val h = end("headEnd"); val t = end("tailEnd")
        return Line(w.coerceIn(0.4, 200.0), tone, (l?.kid("prstDash") ?: base?.kid("prstDash"))?.get("val")?.takeIf { it != "solid" }.orEmpty(), l?.get("cap").orEmpty(), kind(h), kind(t), size(h), size(t))
    }

    fun glow(e: Node?): Glow? {
        e?.kid("outerShdw")?.let { s -> val d = (s.num("dist") ?: 0.0) / Forms.EMU; val a = Math.toRadians((s.num("dir") ?: 0.0) / 60_000); return Glow(d * Math.cos(a), d * Math.sin(a), (s.num("blurRad") ?: 0.0) / Forms.EMU, tone(s) ?: return null) }
        e?.kid("glow")?.let { s -> return Glow(0.0, 0.0, (s.num("rad") ?: 0.0) / Forms.EMU, tone(s) ?: return null) }
        return null
    }

    companion object {
        val COLORS = setOf("srgbClr", "schemeClr", "sysClr", "prstClr", "scrgbClr", "hslClr"); val FILLS = setOf("noFill", "solidFill", "gradFill", "blipFill", "pattFill", "grpFill")
        val MAP = mapOf("bg1" to "lt1", "tx1" to "dk1", "bg2" to "lt2", "tx2" to "dk2")
        private val NAMES = mapOf("black" to 0x000000, "white" to 0xFFFFFF, "red" to 0xFF0000, "green" to 0x008000, "blue" to 0x0000FF, "yellow" to 0xFFFF00, "orange" to 0xFFA500, "purple" to 0x800080, "gray" to 0x808080, "grey" to 0x808080, "silver" to 0xC0C0C0, "navy" to 0x000080, "teal" to 0x008080, "maroon" to 0x800000, "lime" to 0x00FF00, "aqua" to 0x00FFFF, "cyan" to 0x00FFFF, "magenta" to 0xFF00FF, "fuchsia" to 0xFF00FF, "olive" to 0x808000, "brown" to 0xA52A2A, "pink" to 0xFFC0CB, "gold" to 0xFFD700, "ltGray" to 0xD3D3D3, "lightGray" to 0xD3D3D3, "dkGray" to 0xA9A9A9, "darkGray" to 0xA9A9A9, "darkBlue" to 0x00008B, "dkBlue" to 0x00008B, "darkRed" to 0x8B0000, "dkRed" to 0x8B0000, "darkGreen" to 0x006400, "dkGreen" to 0x006400, "cornflowerBlue" to 0x6495ED, "steelBlue" to 0x4682B4, "tomato" to 0xFF6347, "coral" to 0xFF7F50, "crimson" to 0xDC143C)

        fun hex(s: String?): Tone? { val v = s?.trim()?.removePrefix("#")?.takeIf { it.length == 6 }?.toIntOrNull(16) ?: return null; return Tone(v shr 16 and 255, v shr 8 and 255, v and 255) }

        /** Uma cor escrita por extenso, sem depender do tema. */
        fun plain(c: Node): Tone? = raw(c)?.let { if (c.kids.isEmpty()) it else bend(it, c.kids) }
        private fun raw(c: Node): Tone? = when (c.name) {
            "srgbClr" -> hex(c["val"])
            "sysClr" -> hex(c["lastClr"]) ?: if (c["val"] == "window") Tone.WHITE else Tone.BLACK
            "prstClr" -> NAMES[c["val"]]?.let { Tone(it shr 16, it shr 8 and 255, it and 255) } ?: Tone.BLACK
            "scrgbClr" -> { fun v(k: String) = (gamma(((c.num(k) ?: 0.0) / 100_000).coerceIn(0.0, 1.0)) * 255).roundToInt()
            Tone(v("r"), v("g"), v("b")) }
            "hslClr" -> ofHsl((c.num("hue") ?: 0.0) / 21_600_000, (c.num("sat") ?: 0.0) / 100_000, (c.num("lum") ?: 0.0) / 100_000, 1.0)
            else -> null
        }

        private fun gamma(l: Double) = if (l <= 0.0031308) l * 12.92 else 1.055 * l.pow(1 / 2.4) - 0.055
        private fun linear(s: Double) = if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)

        private fun hsl(t: Tone): DoubleArray { val r = t.r / 255.0; val g = t.g / 255.0; val b = t.b / 255.0; val hi = maxOf(r, g, b); val lo = minOf(r, g, b); val l = (hi + lo) / 2; val d = hi - lo; if (d == 0.0) return doubleArrayOf(0.0, 0.0, l); val s = if (l > 0.5) d / (2 - hi - lo) else d / (hi + lo); val h = when (hi) { r -> (g - b) / d + if (g < b) 6 else 0; g -> (b - r) / d + 2; else -> (r - g) / d + 4 } / 6; return doubleArrayOf(h, s, l) }
        fun ofHsl(h0: Double, s0: Double, l0: Double, a: Double): Tone {
            val h = ((h0 % 1) + 1) % 1; val s = s0.coerceIn(0.0, 1.0); val l = l0.coerceIn(0.0, 1.0); val q = if (l < 0.5) l * (1 + s) else l + s - l * s; val p = 2 * l - q
            fun v(t0: Double): Int { val t = ((t0 % 1) + 1) % 1; return ((if (t < 1.0 / 6) p + (q - p) * 6 * t else if (t < 0.5) q else if (t < 2.0 / 3) p + (q - p) * (2.0 / 3 - t) * 6 else p) * 255).roundToInt().coerceIn(0, 255) }
            return Tone(v(h + 1.0 / 3), v(h), v(h - 1.0 / 3), a)
        }

        /** Mais clara, mais escura, transparente: os ajustes que o Office pendura numa cor, um depois do outro. */
        fun bend(t0: Tone, how: List<Node>): Tone {
            var t = t0
            fun each(f: (Double) -> Double) { fun v(x: Int) = (gamma(f(linear(x / 255.0)).coerceIn(0.0, 1.0)) * 255).roundToInt().coerceIn(0, 255)
                t = Tone(v(t.r), v(t.g), v(t.b), t.a) }
            fun turn(f: (DoubleArray) -> Unit) { val x = hsl(t); f(x); t = ofHsl(x[0], x[1], x[2], t.a) }
            for (m in how) { val v = (m.num("val") ?: 0.0) / 100_000; when (m.name) {
                "alpha" -> t = Tone(t.r, t.g, t.b, v.coerceIn(0.0, 1.0)); "alphaMod" -> t = Tone(t.r, t.g, t.b, (t.a * v).coerceIn(0.0, 1.0)); "alphaOff" -> t = Tone(t.r, t.g, t.b, (t.a + v).coerceIn(0.0, 1.0))
                "lumMod" -> turn { it[2] = (it[2] * v).coerceIn(0.0, 1.0) }; "lumOff" -> turn { it[2] = (it[2] + v).coerceIn(0.0, 1.0) }; "lum" -> turn { it[2] = v }
                "satMod" -> turn { it[1] = (it[1] * v).coerceIn(0.0, 1.0) }; "satOff" -> turn { it[1] = (it[1] + v).coerceIn(0.0, 1.0) }; "sat" -> turn { it[1] = v }
                "hueMod" -> turn { it[0] *= v }; "hueOff" -> turn { it[0] += (m.num("val") ?: 0.0) / 21_600_000 }; "hue" -> turn { it[0] = (m.num("val") ?: 0.0) / 21_600_000 }
                "shade" -> each { it * v }; "tint" -> each { it * v + 1 - v }
                "comp" -> turn { it[0] += 0.5 }; "inv" -> t = Tone(255 - t.r, 255 - t.g, 255 - t.b, t.a); "gray" -> { val y = (t.r * 0.299 + t.g * 0.587 + t.b * 0.114).roundToInt(); t = Tone(y, y, y, t.a) }
            } }
            return t
        }
    }
}
