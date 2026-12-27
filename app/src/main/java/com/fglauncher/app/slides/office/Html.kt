package com.fglauncher.app.slides.office

import java.util.Locale

/** Escreve um slide como uma folha de HTML e SVG, no tamanho que o autor deu a ela. Quem a estica até a TV é a página que a mostra. */
class Html(private val deck: Deck, private val index: Int) {
    private val b = StringBuilder(16_384); private var mark = 0
    private fun fresh(k: String) = "$k${index}_${mark++}"

    /** O slide pronto para a página: o desenho, os passos e a passagem de um para o outro. */
    fun json(): String {
        val s = deck.slide(index); b.append("<div class=\"s\" style=\"width:${n(deck.wide)}px;height:${n(deck.high)}px;background:${css(s.back) ?: "#fff"}\">"); s.items.forEach(::item); b.append("</div>")
        val steps = s.steps.joinToString(",", "[", "]") { l -> l.joinToString(",", "[", "]") { m -> "[${q("i" + m.target)},${if (m.out) 1 else 0},${q(m.fx)},${q(m.way)},${m.wait},${m.time}]" } }
        return "{\"html\":${q(b.toString())},\"steps\":$steps,\"change\":${q(s.change)},\"time\":${s.changeTime},\"title\":${q(s.title)}}"
    }

    // ---- Peças ----

    private fun item(i: Item) {
        val go = if (i.go.isNotEmpty()) " data-go=\"${i.go}\"" else ""
        b.append("<div class=\"i\"${if (i.id.isNotEmpty()) " id=\"i${esc(i.id)}\"" else ""}$go style=\"left:${n(i.x)}px;top:${n(i.y)}px;width:${n(i.w)}px;height:${n(i.h)}px\">")
        val turned = i.turn % 360 != 0.0; if (turned) b.append("<div class=\"r\" style=\"transform:rotate(${n(i.turn)}deg)\">")
        when {
            i.kids != null -> i.kids.forEach(::item)
            i.grid != null -> grid(i.grid, i.w, i.h)
            i.raw != null -> b.append(i.raw)
            i.video.isNotEmpty() -> b.append("<video class=\"m\" src=\"${url(i.video)}\"${(i.fill as? Fill.Photo)?.let { " poster=\"${url(it.src)}\"" }.orEmpty()} preload=\"metadata\" playsinline></video>")
            else -> { form(i); if (i.sound.isNotEmpty()) b.append("<audio class=\"m\" src=\"${url(i.sound)}\" preload=\"metadata\"></audio>") }
        }
        i.words?.let { words(it, i) }
        if (turned) b.append("</div>"); b.append("</div>")
    }

    private fun form(i: Item) {
        val shape = i.shape ?: return; val fill = i.fill; val line = i.line
        if (fill is Fill.None && line == null) return
        // Uma caixa simples não precisa de desenho: um fundo basta, e pesa menos na TV.
        if (shape.box && line == null && i.glow == null) {
            if (fill is Fill.Photo && fill.crop == null && fill.tile == null) { b.append("<img class=\"f\" src=\"${url(fill.src)}\" alt=\"\" style=\"${flip(i)}${if (fill.alpha < 1) "opacity:${n(fill.alpha)}" else ""}\">"); return }
            css(fill)?.let { b.append("<div class=\"f\" style=\"background:$it;${flip(i)}\"></div>") }; return
        }
        // O WebView não pinta um desenho de menos de um ponto de altura, e toda linha reta tem altura zero.
        val w = n(maxOf(i.w, 1.0)); val h = n(maxOf(i.h, 1.0)); val glow = i.glow?.let { g -> "filter:drop-shadow(${n(g.dx)}px ${n(g.dy)}px ${n(g.blur / 2)}px ${g.tone.css});" }.orEmpty()
        b.append("<svg class=\"g\" width=\"$w\" height=\"$h\" viewBox=\"0 0 $w $h\" style=\"$glow${flip(i)}\">")
        val paint = when (fill) { is Fill.None -> "none"; is Fill.Flat -> fill.tone.css; is Fill.Fade -> "url(#${fade(fill, i.w, i.h)})"; is Fill.Weave -> "url(#${weave(fill)})"; is Fill.Photo -> fill.tile?.let { "url(#${tiles(fill, it)})" }.orEmpty() }
        for (s in shape.strokes) {
            if (s.shade != "n" && paint != "none") {
                if (fill is Fill.Photo && fill.tile == null) { val id = fresh("c"); val c = fill.crop ?: ZERO; val fw = i.w / (1 - c[0] - c[2]); val fh = i.h / (1 - c[1] - c[3]); b.append("<clipPath id=\"$id\"><path d=\"${s.d}\"/></clipPath><image clip-path=\"url(#$id)\" href=\"${url(fill.src)}\" x=\"${n(-c[0] * fw)}\" y=\"${n(-c[1] * fh)}\" width=\"${n(fw)}\" height=\"${n(fh)}\" preserveAspectRatio=\"none\"${if (fill.alpha < 1) " opacity=\"${n(fill.alpha)}\"" else ""}/>") }
                else b.append("<path d=\"${s.d}\" fill=\"$paint\"/>")
                when (s.shade) { "l" -> "#fff\" fill-opacity=\".4"; "ll" -> "#fff\" fill-opacity=\".2"; "d" -> "#000\" fill-opacity=\".4"; "dl" -> "#000\" fill-opacity=\".2"; else -> null }?.let { b.append("<path d=\"${s.d}\" fill=\"$it\"/>") }
            }
        }
        if (line != null) for (s in shape.strokes) if (s.line) {
            val a = tip(line.head, line.headSize, line, true); val z = tip(line.tail, line.tailSize, line, false)
            b.append("<path d=\"${s.d}\" fill=\"none\" stroke=\"${line.tone.css}\" stroke-width=\"${n(line.width)}\"${dash(line)}${if (line.cap == "rnd") " stroke-linecap=\"round\"" else ""} stroke-linejoin=\"round\"$a$z/>")
        }
        b.append("</svg>")
    }
    private fun flip(i: Item) = if (i.flipX || i.flipY) "transform:scale(${if (i.flipX) -1 else 1},${if (i.flipY) -1 else 1});" else ""

    private fun dash(l: Line): String {
        val p = when (l.dash) { "" -> return ""; "sysDot" -> "1 1"; "dot" -> "1 3"; "dash" -> "4 3"; "lgDash" -> "8 3"; "dashDot" -> "4 3 1 3"; "lgDashDot" -> "8 3 1 3"; "lgDashDotDot" -> "8 3 1 3 1 3"; "sysDash" -> "3 1"; "sysDashDot" -> "3 1 1 1"; "sysDashDotDot" -> "3 1 1 1 1 1"; else -> l.dash }
        return " stroke-dasharray=\"${p.split(' ').joinToString(" ") { n((it.toDoubleOrNull() ?: 3.0) * l.width) }}\""
    }
    private fun tip(kind: String, size: Double, l: Line, start: Boolean): String {
        if (kind.isEmpty()) return ""
        val id = fresh("p"); val k = size * maxOf(l.width, 2.4) / l.width; val art = when (kind) { "oval" -> "<circle cx=\"5\" cy=\"5\" r=\"5\"/>"; "diamond" -> "<path d=\"M0 5L5 0L10 5L5 10Z\"/>"; "stealth" -> "<path d=\"M0 0L10 5L0 10L3 5Z\"/>"; "arrow" -> "<path d=\"M1 1L9 5L1 9\" fill=\"none\" stroke=\"${l.tone.css}\" stroke-width=\"${n(10 / k)}\"/>"; else -> "<path d=\"M0 0L10 5L0 10Z\"/>" }
        val mid = kind == "oval" || kind == "diamond"
        b.append("<marker id=\"$id\" viewBox=\"0 0 10 10\" refX=\"${if (mid) 5 else 9}\" refY=\"5\" markerWidth=\"${n(k)}\" markerHeight=\"${n(k)}\" orient=\"auto\" overflow=\"visible\"><g fill=\"${l.tone.css}\"${if (start && !mid) " transform=\"rotate(180 5 5) translate(-8 0)\"" else ""}>$art</g></marker>")
        return " marker-${if (start) "start" else "end"}=\"url(#$id)\""
    }

    private fun stops(f: Fill.Fade) = f.stops.joinToString("") { (at, t) -> "<stop offset=\"${n(at)}\" stop-color=\"#%02x%02x%02x\"${if (t.a < 1) " stop-opacity=\"${n(t.a)}\"" else ""}/>".format(t.r, t.g, t.b) }
    private fun fade(f: Fill.Fade, w: Double, h: Double): String {
        val id = fresh("d")
        if (f.angle == null) b.append("<radialGradient id=\"$id\" cx=\"${n(f.cx)}\" cy=\"${n(f.cy)}\" r=\"${n(0.5 + maxOf(Math.abs(f.cx - 0.5), Math.abs(f.cy - 0.5)))}\">${stops(f)}</radialGradient>")
        else { val a = Math.toRadians(f.angle); val k = (Math.abs(w * Math.cos(a)) + Math.abs(h * Math.sin(a))) / 2; val dx = Math.cos(a) * k; val dy = Math.sin(a) * k; b.append("<linearGradient id=\"$id\" gradientUnits=\"userSpaceOnUse\" x1=\"${n(w / 2 - dx)}\" y1=\"${n(h / 2 - dy)}\" x2=\"${n(w / 2 + dx)}\" y2=\"${n(h / 2 + dy)}\">${stops(f)}</linearGradient>") }
        return id
    }
    private fun tiles(f: Fill.Photo, t: DoubleArray): String { val id = fresh("t"); val w = n(t[0]); val h = n(t[1]); b.append("<pattern id=\"$id\" width=\"$w\" height=\"$h\" patternUnits=\"userSpaceOnUse\"><image href=\"${url(f.src)}\" width=\"$w\" height=\"$h\" preserveAspectRatio=\"none\"${if (f.alpha < 1) " opacity=\"${n(f.alpha)}\"" else ""}/></pattern>"); return id }
    private fun weave(f: Fill.Weave): String { val id = fresh("w"); b.append("<pattern id=\"$id\" width=\"8\" height=\"8\" patternUnits=\"userSpaceOnUse\"><rect width=\"8\" height=\"8\" fill=\"${f.paper.css}\"/>${threads(f.kind, f.ink.css)}</pattern>"); return id }
    private fun threads(kind: String, c: String): String { fun p(d: String, w: Double = 1.0) = "<path d=\"$d\" stroke=\"$c\" stroke-width=\"${n(w)}\" fill=\"none\"/>"
        return when { kind.startsWith("pct") -> { val k = (kind.drop(3).toIntOrNull() ?: 20) / 100.0; val r = Math.sqrt(k * 32 / Math.PI); "<circle cx=\"2\" cy=\"2\" r=\"${n(r)}\" fill=\"$c\"/><circle cx=\"6\" cy=\"6\" r=\"${n(r)}\" fill=\"$c\"/>" }
            "Horz" in kind || kind == "horz" -> p("M0 2H8M0 6H8", if (kind.startsWith("dk")) 2.0 else 1.0); "Vert" in kind || kind == "vert" -> p("M2 0V8M6 0V8", if (kind.startsWith("dk")) 2.0 else 1.0); "UpDiag" in kind -> p("M-2 2L2 -2M0 8L8 0M6 10L10 6", if (kind.startsWith("dk") || kind.startsWith("wd")) 2.4 else 1.2); "DnDiag" in kind -> p("M-2 6L2 10M0 0L8 8M6 -2L10 2", if (kind.startsWith("dk") || kind.startsWith("wd")) 2.4 else 1.2)
            "Grid" in kind || kind == "cross" -> p("M0 0H8M0 0V8"); "Check" in kind -> "<path d=\"M0 0h4v4h-4zM4 4h4v4h-4z\" fill=\"$c\"/>"; else -> p("M0 0L8 8M8 0L0 8") } }

    // ---- Texto ----

    private fun words(w: Words, i: Item) {
        val r = i.shape?.text; val x = (r?.get(0) ?: 0.0); val y = (r?.get(1) ?: 0.0); val rw = (r?.let { it[2] - it[0] } ?: i.w).coerceAtLeast(1.0); val rh = (r?.let { it[3] - it[1] } ?: i.h).coerceAtLeast(1.0)
        val away = when (w.turn) { "vert", "eaVert", "mongolianVert", "wordArtVertRtl" -> "writing-mode:vertical-rl;"; "vert270" -> "writing-mode:vertical-rl;transform:rotate(180deg);"; "wordArtVert" -> "writing-mode:vertical-rl;text-orientation:upright;"; else -> if (i.flipY) "transform:rotate(180deg);" else "" }
        // A letra daqui pode ser mais larga que a do autor: a página confere se tudo coube e, só então, encolhe um pouco.
        val own = w.paras.any { p -> p.bits.any { !exact(it.font) } }; val fit = if (w.fit == "shrink") " data-fit=\"60\"" else if (own && w.wrap) " data-fit=\"${if (w.fit == "scaled") 75 else 86}\"" else ""
        b.append("<div class=\"t ${w.stand}${if (!w.wrap) " free" else ""}${if (w.center) " mid" else ""}\"$fit style=\"left:${n(x)}px;top:${n(y)}px;width:${n(rw)}px;height:${n(rh)}px;padding:${n(w.inset[1])}px ${n(w.inset[2])}px ${n(w.inset[3])}px ${n(w.inset[0])}px;$away\">")
        if (w.cols > 1) b.append("<div class=\"c\" style=\"columns:${w.cols};column-gap:${n(w.colGap)}px\">"); paras(w.paras, i.id, !w.wrap); if (w.cols > 1) b.append("</div>")
        b.append("</div>")
    }

    private fun paras(l: List<Para>, id: String, free: Boolean = false) = l.forEachIndexed { k, p ->
        val tall = if (p.lines < 0) "calc(${n(-p.lines)}px*var(--k))" else n(p.lines * lead(p.bits.firstOrNull { it.text.isNotBlank() }?.font.orEmpty())); val small = p.bits.filter { it.text.isNotBlank() }.minOfOrNull { it.size } ?: p.size
        val hang = p.dot != null && p.first < 0
        b.append("<p${if (id.isNotEmpty()) " id=\"i${esc(id)}p$k\"" else ""}${if (p.rtl) " dir=\"rtl\"" else ""} style=\"${letra(small)}line-height:$tall;${if (p.side != "left") if (free) "align-self:${when (p.side) { "center" -> "center"; "right" -> "flex-end"; else -> "auto" }};text-align:${p.side};" else "text-align:${p.side};" else ""}${if (p.left != 0.0) "margin-${if (p.rtl) "right" else "left"}:${n(p.left)}px;" else ""}${if (p.right != 0.0) "margin-${if (p.rtl) "left" else "right"}:${n(p.right)}px;" else ""}${if (p.first != 0.0) "text-indent:${n(p.first)}px;" else ""}${if (k > 0 && p.before != 0.0) "margin-top:calc(${n(p.before)}px*var(--k));" else ""}${if (p.after != 0.0) "margin-bottom:calc(${n(p.after)}px*var(--k));" else ""}\">")
        p.dot?.let { d -> val style = "${if (hang) "min-width:${n(-p.first)}px;" else "margin-right:.4em;"}${letra(d.size)}${d.tone?.let { "color:${it.css};" }.orEmpty()}${if (d.font.isNotEmpty()) "font-family:${family(d.font)};" else ""}"; b.append("<b class=\"b\" style=\"$style\">").append(if (d.picture.isNotEmpty()) "<img src=\"${url(d.picture)}\" alt=\"\">" else esc(d.text)).append("</b>") }
        if (p.bits.none { it.text.isNotEmpty() }) b.append("<br>") else p.bits.forEach(::bit)
        if (p.bits.lastOrNull()?.text?.endsWith("\n") == true) b.append("<br>")
        b.append("</p>")
    }

    /** O tamanho da letra, que a página encolhe pela variável --k quando o texto não coube na caixa. */
    private fun letra(px: Double) = "font-size:calc(${n(px)}px*var(--k));"

    private fun bit(t: Bit) {
        if (t.text == "\n") { b.append("<br>"); return }
        val up = t.raise != 0; b.append("<span style=\"${letra(if (up) t.size * 0.66 else t.size)}${if (t.font.isNotEmpty()) "font-family:${family(t.font)};" else ""}")
        if (t.tone != null) b.append("color:").append(t.tone.css).append(';'); if (t.bold) b.append("font-weight:700;"); if (t.italic) b.append("font-style:italic;")
        if (t.under || t.struck) b.append("text-decoration:").append(listOfNotNull(if (t.under) "underline" else null, if (t.struck) "line-through" else null).joinToString(" ")).append(';')
        if (t.back != null) b.append("background:").append(t.back.css).append(';'); if (t.gap != 0.0) b.append("letter-spacing:").append(n(t.gap)).append("px;"); if (up) b.append("vertical-align:").append(n(t.size * t.raise / 100)).append("px;")
        when (t.caps) { "all" -> b.append("text-transform:uppercase;"); "small" -> b.append("font-variant:small-caps;") }
        b.append('"').append(if (t.go.isNotEmpty()) " data-go=\"${t.go}\"" else "").append('>').append(esc(t.text.replace('\u000B', '\n')).replace("\n", "<br>")).append("</span>")
    }

    // ---- Tabela ----

    private fun grid(g: Grid, w: Double, h: Double) {
        b.append("<table style=\"width:${n(if (g.cols.sum() > 0) g.cols.sum() else w)}px\"><colgroup>"); g.cols.forEach { b.append("<col style=\"width:${n(it)}px\">") }; b.append("</colgroup>")
        g.cells.forEachIndexed { r, row -> b.append("<tr style=\"height:${n(g.rows.getOrElse(r) { h / g.cells.size })}px\">")
            row.forEach { c -> if (!c.hidden) { b.append("<td${if (c.across > 1) " colspan=\"${c.across}\"" else ""}${if (c.down > 1) " rowspan=\"${c.down}\"" else ""} style=\"vertical-align:${c.words?.stand ?: "top"};${css(c.fill)?.let { "background:$it;" }.orEmpty()}${c.words?.inset?.let { "padding:${n(it[1])}px ${n(it[2])}px ${n(it[3])}px ${n(it[0])}px;" }.orEmpty()}")
                listOf("left", "top", "right", "bottom").forEachIndexed { k, side -> c.borders[k]?.let { b.append("border-$side:${n(it.width)}px ${if (it.dash.isEmpty()) "solid" else if ("ot" in it.dash) "dotted" else "dashed"} ${it.tone.css};") } }
                b.append("\">"); c.words?.let { x -> if (x.turn.isNotEmpty()) b.append("<div style=\"writing-mode:vertical-rl;margin:auto;${if (x.turn == "vert270") "transform:rotate(180deg)" else ""}\">"); paras(x.paras, ""); if (x.turn.isNotEmpty()) b.append("</div>") }; b.append("</td>") } }
            b.append("</tr>") }
        b.append("</table>")
    }

    // ---- O que vale para todos ----

    companion object {
        private val ZERO = DoubleArray(4)
        /** O idioma dos números dos gráficos. */
        @Volatile var locale: Locale = Locale.ROOT

        fun q(s: String): String = buildString(s.length + 16) { append('"'); for (c in s) when (c) { '"' -> append("\\\""); '\\' -> append("\\\\"); '\n' -> append("\\n"); '\r' -> append("\\r"); '\t' -> append("\\t"); '<' -> append("\\u003c"); '\u2028' -> append("\\u2028"); '\u2029' -> append("\\u2029"); else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c) }; append('"') }
        fun url(path: String) = "m/" + path.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

        /** Um fundo em CSS, para o que é retangular. */
        fun css(f: Fill): String? = when (f) {
            is Fill.None -> null; is Fill.Flat -> f.tone.css
            is Fill.Fade -> { val s = f.stops.joinToString(",") { (at, t) -> "${t.css} ${n(at * 100)}%" }.let { if (f.stops.size == 1) "$it,$it" else it }; if (f.angle != null) "linear-gradient(${n(f.angle + 90)}deg,$s)" else "radial-gradient(${if (f.round) "circle " else ""}farthest-corner at ${n(f.cx * 100)}% ${n(f.cy * 100)}%,$s)" }
            is Fill.Photo -> { val c = f.crop; if (f.tile != null) "url(${url(f.src)}) 0 0/${n(f.tile[0])}px ${n(f.tile[1])}px repeat" else if (c == null) "url(${url(f.src)}) 0 0/100% 100% no-repeat" else { fun at(a: Double, z: Double) = if (a + z == 0.0) 0.0 else a / (a + z) * 100
            "url(${url(f.src)}) ${n(at(c[0], c[2]))}% ${n(at(c[1], c[3]))}%/${n(100 / (1 - c[0] - c[2]))}% ${n(100 / (1 - c[1] - c[3]))}% no-repeat" } }
            is Fill.Weave -> "repeating-linear-gradient(45deg,${f.ink.css} 0 1.5px,${f.paper.css} 1.5px 5px)"
        }

        private val SERIF = setOf("times", "cambria", "georgia", "garamond", "book antiqua", "palatino", "baskerville", "bodoni", "century schoolbook", "constantia", "playfair", "merriweather", "lora", "noto serif", "pt serif", "libre baskerville", "liberation serif", "dm serif", "rockwell")
        private val MONO = setOf("courier", "consolas", "lucida console", "menlo", "monaco", "roboto mono", "source code", "cascadia", "jetbrains mono", "fira code", "dejavu sans mono", "liberation mono")
        private val THIN = setOf("arial narrow", "impact", "bebas", "oswald", "anton", "roboto condensed", "franklin gothic medium cond", "haettenschweiler", "league gothic")
        private val HAND = setOf("comic sans", "segoe print", "bradley hand", "ink free", "chalkboard")

        /** A letra do autor, se a TV a tiver, e a mais parecida, se não. A do Office (Calibri) e a dos trabalhos (Times) vêm com o launcher. */
        fun family(font: String): String {
            val f = font.replace(Regex("""[^\p{L}\p{N} ._-]"""), "").trim(); if (f.isEmpty()) return "FGSlides,sans-serif"; val k = f.lowercase()
            val near = when { k.startsWith("calibri") || k == "carlito" -> "FGSlides,sans-serif"; SERIF.any(k::startsWith) -> "Tinos,serif"; MONO.any(k::startsWith) -> "monospace"; THIN.any(k::startsWith) -> "'Roboto Condensed',sans-serif-condensed,sans-serif"; HAND.any(k::startsWith) -> "casual,sans-serif"; "script" in k || "cursive" in k || "handwriting" in k || k.startsWith("pacifico") || k.startsWith("dancing") -> "cursive"; else -> "sans-serif" }
            return "'$f',$near"
        }
        private fun exact(font: String): Boolean { val k = font.lowercase(); return k.startsWith("calibri") || k.startsWith("times new roman") || k == "carlito" || k == "liberation serif" || k.startsWith("roboto") }
        /** A altura natural da linha de cada letra. */
        private fun lead(font: String): Double { val k = font.lowercase(); return when { k.startsWith("calibri") || k == "carlito" -> 1.22; k.startsWith("arial") || k.startsWith("times") || k.startsWith("helvetica") || k.startsWith("liberation s") -> 1.15; k.startsWith("segoe") || k.startsWith("open sans") || k.startsWith("montserrat") -> 1.3; k.startsWith("poppins") -> 1.45; else -> 1.2 } }
    }
}
