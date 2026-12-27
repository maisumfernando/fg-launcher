package com.fglauncher.app.slides.office

/** O texto de uma caixa do PowerPoint, com tudo o que ele herda do layout, do mestre e do tema. */
class Texts(private val paints: Paints, private val image: (String) -> String?, private val number: Int, private val link: (String) -> String) {
    /**
     * @param styles as listas de estilo por nível, da mais próxima à mais distante.
     * @param bodies os `bodyPr`, na mesma ordem.
     * @param ref a cor que o estilo da forma dá à letra; vale depois do que a própria caixa diz. [near] é quantas listas vêm antes dela.
     */
    fun read(tx: Node, styles: List<Node?>, bodies: List<Node?>, ref: Tone? = null, near: Int = 1, bold: Boolean = false, face: String = ""): Words {
        fun <T> body(f: (Node) -> T?): T? { for (b in bodies) if (b != null) f(b)?.let { return it }; return null }
        val norm = body { b -> b.kids.firstOrNull { it.name == "normAutofit" || it.name == "noAutofit" || it.name == "spAutoFit" } }
        val shrink = if (norm?.name == "normAutofit") (norm.num("fontScale") ?: 100_000.0) / 100_000 else 1.0; val tight = if (norm?.name == "normAutofit") (norm.num("lnSpcReduction") ?: 0.0) / 100_000 else 0.0
        val counters = IntArray(10); val counted = arrayOfNulls<String>(10)
        val paras = tx.all("p").map { p ->
            val pr = p.kid("pPr"); val level = (pr?.int("lvl") ?: 0).coerceIn(0, 8)
            val look = ArrayList<Node>(styles.size * 2); var cut = 0
            styles.forEachIndexed { i, s -> s?.kid("lvl${level + 1}pPr")?.let { look += it }; if (i == near - 1) cut = look.size }
            styles.lastOrNull { it != null }?.kid("defPPr")?.let { look += it }
            fun <T> par(f: (Node) -> T?): T? { pr?.let(f)?.let { return it }; for (l in look) f(l)?.let { return it }; return null }
            fun <T> run(r: Node?, f: (Node) -> T?): T? { r?.let(f)?.let { return it }; for (l in look) l.kid("defRPr")?.let(f)?.let { return it }; return null }
            fun size(r: Node?): Double = ((run(r) { it.num("sz") } ?: 1_800.0) / 100 * shrink * PT).coerceIn(1.0, 2_000.0)
            fun ink(r: Node?): Tone? { r?.let { paints.fill(it)?.main }?.let { return it }; for (i in 0 until cut) paints.fill(look[i].kid("defRPr"))?.main?.let { return it }; ref?.let { return it }; for (i in cut until look.size) paints.fill(look[i].kid("defRPr"))?.main?.let { return it }; return null }
            fun font(r: Node?): String { val f = r?.kid("latin")?.get("typeface") ?: face.ifEmpty { null } ?: run(null) { it.kid("latin")?.get("typeface") } ?: "+mn-lt"; return when { f.startsWith("+mj") -> paints.theme.major; f.startsWith("+mn") -> paints.theme.minor; else -> f } }
            fun bit(text: String, r: Node?): Bit {
                val go = r?.kid("hlinkClick"); val to = go?.rel("id")?.let(link).orEmpty()
                return Bit(text, size(r), font(r), run(r) { it.flag("b") } ?: bold, run(r) { it.flag("i") } == true, run(r) { it["u"] }?.let { it != "none" } == true || go?.rel("id")?.isNotEmpty() == true, run(r) { it["strike"] }?.let { it != "noStrike" } == true,
                    (if (go?.rel("id")?.isNotEmpty() == true && r.kid("solidFill") == null) paints.theme.colors["hlink"] else null) ?: ink(r), r?.kid("highlight")?.let(paints::tone), (run(r) { it.num("spc") } ?: 0.0) / 100 * PT, (run(r) { it.int("baseline") } ?: 0) / 1_000, run(r) { it["cap"] }?.takeIf { it != "none" }.orEmpty(), to)
            }
            val bits = ArrayList<Bit>()
            fun walk(kids: List<Node>) { for (k in kids) when (k.name) {
                "r" -> bits += bit(k.kid("t")?.text.orEmpty(), k.kid("rPr"))
                "fld" -> bits += bit(k.kid("t")?.text.orEmpty().let { t -> if (k["type"] == "slidenum" && (t.isBlank() || '‹' in t || '<' in t)) "$number" else t }, k.kid("rPr"))
                "br" -> bits += bit("\n", k.kid("rPr"))
                "AlternateContent" -> (k.kid("Fallback")?.takeIf { it.kids.isNotEmpty() } ?: k.kid("Choice"))?.let { walk(it.kids) }
                "m" -> math(k).takeIf { it.isNotBlank() }?.let { bits += bit(it, k.deep("rPr")) }
            } }
            walk(p.kids)
            val end = p.kid("endParaRPr"); val sizes = bits.filter { it.text.isNotBlank() }.map { it.size }; val base = sizes.maxOrNull() ?: size(end ?: p.kids.firstOrNull { it.name == "br" }?.kid("rPr"))
            fun room(k: String): Double { val s = par { it.kid(k) } ?: return 0.0; return s.kid("spcPts")?.num("val")?.let { it / 100 * PT * shrink } ?: ((s.kid("spcPct")?.num("val") ?: 0.0) / 100_000 * base * 1.2) }
            val gap = par { it.kid("lnSpc") }; val lines = gap?.kid("spcPts")?.num("val")?.let { -it / 100 * PT * shrink } ?: ((gap?.kid("spcPct")?.num("val") ?: 100_000.0) / 100_000 - tight).coerceAtLeast(0.5)

            // A marca da lista: vale a primeira que alguém disser, de perto para longe. "Nenhuma" também é uma resposta.
            val mark = par { l -> l.kids.firstOrNull { it.name == "buNone" || it.name == "buChar" || it.name == "buAutoNum" || it.name == "buBlip" } }
            val lead = bits.firstOrNull { it.text.isNotBlank() }; var dot: Dot? = null
            for (i in level + 1..9) { counters[i] = 0; counted[i] = null }
            if (lead == null || mark == null || mark.name == "buNone") { if (lead != null) { counters[level] = 0; counted[level] = null } }
            else {
                val tone = par { it.kid("buClr") }?.let(paints::tone) ?: lead.tone; val k = par { l -> l.kid("buSzPct")?.num("val")?.let { it / 100_000 } ?: l.kid("buSzPts")?.num("val")?.let { it / 100 * PT / lead.size } } ?: 1.0; val face2 = par { it.kid("buFont") }?.get("typeface").orEmpty()
                dot = when (mark.name) {
                    "buChar" -> Dot(Marks.of(mark["char"].orEmpty(), face2), tone, lead.size * k)
                    "buBlip" -> Dot("", tone, lead.size * k, picture = mark.kid("blip")?.rel("embed")?.let(image).orEmpty())
                    else -> { val kind = mark["type"].orEmpty(); val from = mark.int("startAt") ?: 1; if (counted[level] != "$kind/$from") { counted[level] = "$kind/$from"; counters[level] = from - 1 }; counters[level]++; Dot(Marks.number(counters[level], kind), tone, lead.size * k, lead.font) }
                }
            }
            val rtl = par { it.flag("rtl") } == true
            Para(bits, when (par { it["algn"] }) { "ctr" -> "center"; "r" -> if (rtl) "left" else "right"; "just", "dist", "justLow", "thaiDist" -> "justify"; else -> if (rtl) "right" else "left" }, (par { it.num("marL") } ?: 0.0) / Forms.EMU, (par { it.num("indent") } ?: 0.0) / Forms.EMU, (par { it.num("marR") } ?: 0.0) / Forms.EMU, room("spcBef"), room("spcAft"), lines, dot, rtl, base)
        }
        fun side(k: String, d: Double) = (body { it.num(k) } ?: d) / Forms.EMU
        val stand = when (body { it["anchor"] }) { "ctr" -> "middle"; "b" -> "bottom"; else -> "top" }
        return Words(paras, doubleArrayOf(side("lIns", 91_440.0), side("tIns", 45_720.0), side("rIns", 91_440.0), side("bIns", 45_720.0)), stand, body { it.flag("anchorCtr") } == true, body { it["wrap"] } != "none", body { it["vert"] }?.takeIf { it != "horz" }.orEmpty(), (body { it.int("numCol") } ?: 1).coerceIn(1, 6), side("spcCol", 0.0), if (norm?.name == "normAutofit") (if (norm["fontScale"] == null) "shrink" else "scaled") else norm?.name.orEmpty())
    }

    /** Uma fórmula, em texto corrido: sem o desenho dela, mas sem sumir com ela. */
    private fun math(n: Node): String = buildString { fun go(x: Node) { when (x.name) { "t" -> append(x.text); "f" -> { append('('); x.kid("num")?.let(::go); append(")/("); x.kid("den")?.let(::go); append(')') }; "sSup" -> { x.kid("e")?.let(::go); append('^'); x.kid("sup")?.let(::go) }; "sSub" -> { x.kid("e")?.let(::go); append('_'); x.kid("sub")?.let(::go) }; "rad" -> { append("√("); x.kid("e")?.let(::go); append(')') }; "nary" -> { append(x.at("naryPr", "chr")?.get("m:val") ?: "∫"); x.kids.forEach { if (it.name != "naryPr") go(it) } }; "rPr", "ctrlPr" -> Unit; else -> x.kids.forEach(::go) } }; go(n) }

    companion object {
        const val PT = 96.0 / 72
        fun plain(w: Words?): String = w?.paras.orEmpty().joinToString("\n") { p -> p.bits.joinToString("") { it.text } }.trim()
    }
}

/** As marcas de lista. As das letras de símbolos (Wingdings e parentes) viram o sinal equivalente, que qualquer TV sabe desenhar. */
internal object Marks {
    private val WING = mapOf('§' to "▪", 'l' to "●", 'n' to "■", 'q' to "❑", 'o' to "□", 'v' to "❖", 'Ø' to "➢", 'ü' to "✓", 'û' to "✗", 'þ' to "☑", 'ý' to "☒", 'à' to "➔", 'è' to "➔", 'u' to "◆", 'w' to "◆", 's' to "◆", 'r' to "❐", 'm' to "❍", '¡' to "○", '¤' to "◉", 'Ÿ' to "•", '¨' to "◻", 'ð' to "⇨", 'J' to "☺", '(' to "☎", '*' to "✉", 'F' to "☞", '«' to "★", '¶' to "✰", 'µ' to "✪", '²' to "✦", 'x' to "☒", '1' to "▶", '4' to "▶", '3' to "✓")
    fun of(c: String, font: String): String {
        val x = c.firstOrNull() ?: return "•"; val k = if (x in '\uF000'..'\uF0FF') (x.code - 0xF000).toChar() else x
        if (font.startsWith("Wingdings", true) || font.startsWith("Webdings", true) || font.startsWith("Monotype Sorts", true)) return WING[k] ?: "•"
        if (font.startsWith("Symbol", true)) return when (k) { '·' -> "•"; '®' -> "→"; '-' -> "−"; else -> if (k.code < 0x80) "$k" else "•" }
        return if (x in '\uE000'..'\uF8FF') "•" else c
    }
    private fun letters(n: Int, a: Char): String { val i = n.coerceAtLeast(1) - 1; return "${a + i % 26}".repeat(i / 26 + 1) }
    private fun roman(n0: Int): String { var n = n0.coerceIn(1, 3_999); val b = StringBuilder(); for ((v, s) in listOf(1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC", 50 to "L", 40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I")) while (n >= v) { b.append(s); n -= v }; return b.toString() }
    fun number(n: Int, kind: String): String {
        val s = when { kind.startsWith("alphaLc") -> letters(n, 'a'); kind.startsWith("alphaUc") -> letters(n, 'A'); kind.startsWith("romanLc") -> roman(n).lowercase(); kind.startsWith("romanUc") -> roman(n); kind.startsWith("circleNum") && n in 1..20 -> return "${'①' + n - 1}"; else -> "$n" }
        return when { kind.endsWith("ParenBoth") -> "($s)"; kind.endsWith("ParenR") -> "$s)"; kind.endsWith("Plain") -> s; else -> "$s." }
    }
}
