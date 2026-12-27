package com.fglauncher.app.slides.office

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Os gráficos mais usados (colunas, barras, linhas, áreas, pizza, rosca e pontos), refeitos com os números que o arquivo guarda.
 * Não imitam cada enfeite do original: mostram os mesmos dados, nas mesmas cores, com letra que se lê de longe.
 */
internal class Charts(private val paints: Paints, private val face: String) {
    private data class Row(val name: String, val cats: List<String>, val xs: List<Double?>, val vals: List<Double?>, val tone: Tone, val points: Map<Int, Tone>, val labels: Node?, val width: Double, val dots: Boolean, val smooth: Boolean, val format: String, val far: Map<Int, Double> = emptyMap(), val fat: List<Double?> = emptyList()) {
        /** Um ponto pode ter um rótulo diferente dos outros, ou nenhum. */
        val own: Map<Int, Node> = labels?.all("dLbl").orEmpty().mapNotNull { l -> l.kid("idx")?.int("val")?.let { it to l } }.toMap()
    }
    private class Plot(val kind: String, val rows: List<Row>, val stack: String, val sideways: Boolean, val gap: Double, val overlap: Double, val hole: Double, val labels: Node?, val start: Double, val vary: Boolean)

    private val b = StringBuilder()
    private var ink = Tone(64, 64, 64); private var size = 13.0

    fun draw(root: Node, w: Double, h: Double): String {
        val chart = root.kid("chart") ?: return ""; val area = chart.kid("plotArea") ?: return ""
        root.at("txPr", "p", "pPr", "defRPr")?.let { d -> d.num("sz")?.let { size = it / 100 * Texts.PT }; paints.fill(d)?.main?.let { ink = it } } ?: run { ink = paints.of(Node("schemeClr", mapOf("val" to "tx1"))) ?: ink }
        val plots = area.kids.filter { it.name.endsWith("Chart") }.map(::plot).filter { it.rows.isNotEmpty() }; if (plots.isEmpty()) return ""
        val round = plots[0].kind == "pie"
        b.append("<svg class=\"g\" viewBox=\"0 0 ${n(w)} ${n(h)}\" width=\"${n(w)}\" height=\"${n(h)}\" font-family=\"${esc(Html.family(face))}\">")
        paints.fill(root.kid("spPr"))?.main?.let { b.append("<rect width=\"${n(w)}\" height=\"${n(h)}\" fill=\"${it.css}\"/>") }
        var top = 6.0; var bottom = h - 6; var left = 8.0; var right = w - 8
        val alone = if (plots[0].rows.size == 1 && plots.size == 1) plots[0].rows[0].name else ""
        val said = (chart.kid("title")?.let { t -> t.deep("rich")?.all("p")?.joinToString(" ") { p -> p.every("t").joinToString("") { it.text } } ?: t.deep("strCache")?.deep("v")?.text ?: alone } ?: alone).trim()
        if (said.isNotEmpty() && chart.kid("autoTitleDeleted")?.flag("val") != true) { val d = chart.kid("title")?.deep("defRPr"); val r = chart.kid("title")?.deep("rPr"); val s = ((r?.num("sz") ?: d?.num("sz"))?.let { it / 100 * Texts.PT } ?: (size * 1.4)).coerceAtMost(h * 0.12); word(said, w / 2, top + s, s, paints.fill(r)?.main ?: paints.fill(d)?.main ?: ink, "middle", (r?.flag("b") ?: d?.flag("b")) != false); top += s * 1.6 }
        chart.kid("legend")?.let { l ->
            val pos = l.kid("legendPos")?.get("val") ?: "r"; val names = if (round || plots[0].vary && plots[0].rows.size == 1) plots[0].rows[0].let { r -> r.cats.mapIndexed { i, c -> c to (r.points[i] ?: accent(i)) } } else plots.flatMap { p -> p.rows.map { it.name to it.tone } }
            val each = names.map { it.first.length * size * 0.54 + size * 2.2 }
            if (pos == "t" || pos == "b") { var rows = 1; var x = 0.0; each.forEach { if (x + it > w - 20 && x > 0) { rows++; x = 0.0 }; x += it }; val high = rows * size * 1.6; var y = if (pos == "t") top + size else bottom - high + size * 1.1; if (pos == "t") top += high + 4 else bottom -= high + 4
                var i = 0; while (i < names.size) { var e = i; var sum = 0.0; while (e < names.size && (e == i || sum + each[e] <= w - 20)) sum += each[e++]; x = (w - sum) / 2; for (k in i until e) { key(x, y, names[k]); x += each[k] }; y += size * 1.6; i = e } }
            else { val wide = (each.maxOrNull() ?: 0.0).coerceAtMost(w * 0.38); right -= wide + 6; var y = (top + bottom) / 2 - names.size * size * 0.8 + size; if (pos == "l") { left += wide + 6; right += wide + 6 }; for (k in names) { key(if (pos == "l") 8.0 else right + 10, y, k, wide - size * 1.6); y += size * 1.6 } }
        }
        if (round) pie(plots[0], left, top, right, bottom) else if (plots[0].kind == "radar") radar(plots[0], area, left, top, right, bottom) else axes(plots, area, left, top, right, bottom)
        return b.append("</svg>").toString()
    }

    private fun key(x: Double, y: Double, k: Pair<String, Tone>, room: Double = 0.0) { b.append("<rect x=\"${n(x)}\" y=\"${n(y - size * 0.72)}\" width=\"${n(size * 0.72)}\" height=\"${n(size * 0.72)}\" rx=\"2\" fill=\"${k.second.css}\"/>"); word(if (room > 0) cut(k.first, room) else k.first, x + size * 1.1, y, size, ink) }
    private fun cut(s: String, room: Double, at: Double = size): String { val m = (room / (at * 0.52)).toInt().coerceAtLeast(3); return if (s.length <= m) s else s.take(m - 1).trimEnd() + "…" }
    private fun word(s: String, x: Double, y: Double, at: Double, tone: Tone, anchor: String = "start", bold: Boolean = false, turn: Double = 0.0) { if (s.isNotEmpty()) b.append("<text x=\"${n(x)}\" y=\"${n(y)}\" font-size=\"${n(at)}\" fill=\"${tone.css}\"${if (anchor != "start") " text-anchor=\"$anchor\"" else ""}${if (bold) " font-weight=\"700\"" else ""}${if (turn != 0.0) " transform=\"rotate(${n(turn)} ${n(x)} ${n(y)})\"" else ""}>${esc(s)}</text>") }
    private fun accent(i: Int): Tone = paints.of(Node("schemeClr", mapOf("val" to "accent${i % 6 + 1}")).apply { if (i >= 6) kids += Node("lumMod", mapOf("val" to if (i / 6 % 2 == 1) "60000" else "80000")) }) ?: Tone(68, 114, 196)

    // ---- Ler ----

    private fun cache(n: Node?): Node? = n?.let { it.deep("strCache") ?: it.deep("numCache") ?: it.deep("strLit") ?: it.deep("numLit") ?: it.deep("lvl") }
    private fun strings(n: Node?): List<String> { val c = cache(n) ?: return emptyList(); val pts = c.all("pt"); val count = (c.kid("ptCount")?.int("val") ?: (pts.maxOfOrNull { it.int("idx") ?: 0 } ?: -1) + 1).coerceIn(0, 2_000); val out = arrayOfNulls<String>(count); val f = c.kid("formatCode")?.text.orEmpty(); pts.forEach { p -> val i = p.int("idx") ?: 0; if (i in 0 until count) out[i] = p.kid("v")?.text.orEmpty().let { v -> if (f.isNotEmpty() && f != "General") v.toDoubleOrNull()?.let { say(it, f) } ?: v else v } }; return out.map { it.orEmpty() } }
    private fun numbers(n: Node?): List<Double?> { val c = cache(n) ?: return emptyList(); val pts = c.all("pt"); val count = (c.kid("ptCount")?.int("val") ?: (pts.maxOfOrNull { it.int("idx") ?: 0 } ?: -1) + 1).coerceIn(0, 2_000); val out = arrayOfNulls<Double>(count); pts.forEach { p -> val i = p.int("idx") ?: 0; if (i in 0 until count) out[i] = p.kid("v")?.text?.trim()?.toDoubleOrNull() }; return out.toList() }

    private fun plot(p: Node): Plot {
        val kind = p.name.lowercase().let { when { "bar" in it -> "bar"; "line" in it || "stock" in it -> "line"; "area" in it || "surface" in it -> "area"; "pie" in it || "doughnut" in it -> "pie"; "scatter" in it || "bubble" in it -> "scatter"; "radar" in it -> "radar"; else -> "bar" } }
        val vary = p.kid("varyColors")?.flag("val") ?: (kind == "pie"); val one = p.all("ser").size == 1
        val rows = p.all("ser").mapIndexed { i, s ->
            val at = s.kid("idx")?.int("val") ?: i; val sp = s.kid("spPr"); val line = kind == "line" || kind == "scatter" && p.name != "bubbleChart" || kind == "radar" && p.kid("radarStyle")?.get("val") != "filled"; val ln = sp?.kid("ln"); val tone = (if (line) paints.fill(ln)?.main ?: s.at("marker", "spPr")?.let { paints.fill(it)?.main } else null) ?: paints.fill(sp)?.main ?: accent(at)
            val points = s.all("dPt").mapNotNull { d -> paints.fill(d.kid("spPr"))?.main?.let { (d.kid("idx")?.int("val") ?: 0) to it } }.toMap()
            val cats = strings(s.kid("cat") ?: s.kid("xVal")); val vals = numbers(s.kid("val") ?: s.kid("yVal")); val mark = s.at("marker", "symbol")?.get("val")
            Row(strings(s.kid("tx")).firstOrNull() ?: s.at("tx", "v")?.text ?: "", cats, if (kind == "scatter") numbers(s.kid("xVal")) else emptyList(), vals, tone, if (kind == "pie" || vary && one) List(vals.size) { it to (points[it] ?: accent(it)) }.toMap() else points, s.kid("dLbls"), if (ln?.kid("noFill") != null) 0.0 else (ln?.num("w") ?: 28_575.0) / Forms.EMU, mark != "none" && (kind == "scatter" || mark != null || p.kid("marker")?.flag("val") == true), s.kid("smooth")?.flag("val") == true && p.name != "bubbleChart", cache(s.kid("val") ?: s.kid("yVal"))?.kid("formatCode")?.text.orEmpty(),
                if (kind == "pie") { val all = (s.kid("explosion")?.num("val") ?: 0.0) / 100; val own = s.all("dPt").mapNotNull { d -> d.kid("explosion")?.num("val")?.let { (d.kid("idx")?.int("val") ?: 0) to it / 100 } }.toMap(); vals.indices.associateWith { own[it] ?: all }.filterValues { it > 0 } } else emptyMap(), if (p.name == "bubbleChart") numbers(s.kid("bubbleSize")) else emptyList()
            ).let { r -> if (kind == "scatter" && p.name != "bubbleChart" && ln?.kid("noFill") != null) r.copy(tone = s.at("marker", "spPr")?.let { m -> paints.fill(m)?.main } ?: accent(at), width = 0.0, dots = true, smooth = false) else r }
        }.filter { r -> r.vals.any { it != null } }
        return Plot(kind, rows, p.kid("grouping")?.get("val").orEmpty(), p.kid("barDir")?.get("val") == "bar", (p.kid("gapWidth")?.num("val") ?: 150.0) / 100, (p.kid("overlap")?.num("val") ?: 0.0) / 100, if (p.name == "doughnutChart") (p.kid("holeSize")?.num("val") ?: 50.0) / 100 else 0.0, p.kid("dLbls"), p.kid("firstSliceAng")?.num("val") ?: 0.0, vary)
    }

    /** Um número do jeito que a planilha pedia, no que é comum: casas, milhar, porcentagem, moeda. */
    private fun say(v: Double, f: String): String {
        val one = f.substringBefore(';'); if (dated(one)) day(v, one)?.let { return it }
        val pct = '%' in one; val x = if (pct) v * 100 else v
        val digits = if (one.isEmpty() || one == "General" || one.none { it == '0' || it == '#' }) (if (abs(x - Math.rint(x)) < 1e-9) 0 else if (abs(x) < 1) 2 else 1) else one.substringAfterLast('.', "").takeWhile { it == '0' || it == '#' }.length
        val s = String.format(com.fglauncher.app.slides.office.Html.locale, if (',' in one || abs(x) >= 10_000) "%,.${digits}f" else "%.${digits}f", x); val money = Regex("""\[\$([^\]-]*)""").find(one)?.groupValues?.get(1)?.trim() ?: Regex(""""([^"]*)"""").find(one)?.groupValues?.get(1)?.trim().orEmpty()
        return (if (money.isNotEmpty() && one.indexOf(money) < one.indexOfFirst { it == '0' || it == '#' }.let { if (it < 0) 0 else it }) "$money " else "") + s + if (pct) "%" else ""
    }
    private fun dated(f: String): Boolean { val x = f.replace(Regex(""""[^"]*"|\[[^\]]*]|\\."""), "").lowercase(); return x.none { it == '0' || it == '#' } && x.any { it == 'y' || it == 'd' } }
    /** As datas chegam como a conta de dias da planilha, a partir de 30 de dezembro de 1899. */
    private fun day(v: Double, f: String): String? = runCatching {
        val at = java.time.LocalDate.of(1899, 12, 30).plusDays(floor(v).toLong()); val x = f.replace(Regex(""""\[[^\]]*]"""), "").lowercase()
        if (x.startsWith("m/d/y")) return@runCatching java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.SHORT).withLocale(Html.locale).format(at)
        java.time.format.DateTimeFormatter.ofPattern(x.replace(Regex("[^ymd/. ,-]"), "").replace('m', 'M').replace(Regex("y+")) { if (it.value.length > 2) "yyyy" else "yy" }.replace(Regex("d{3,}"), "EEE").replace(Regex("M{4,}"), "MMMM"), Html.locale).format(at)
    }.getOrNull()
    private fun shows(r: Row, p: Plot, k: String, i: Int): Boolean { val o = r.own[i]; return if (o?.kid("delete")?.flag("val") == true) false else (o?.kid(k) ?: (r.labels ?: p.labels)?.kid(k))?.flag("val") == true }

    // ---- Pizza e rosca ----

    private fun pie(p: Plot, l: Double, t: Double, r: Double, bt: Double) {
        val row = p.rows[0]; val sum = row.vals.sumOf { abs(it ?: 0.0) }.takeIf { it > 0 } ?: return; val cx = (l + r) / 2; val cy = (t + bt) / 2; val far = row.far.values.maxOrNull() ?: 0.0; val rad = minOf(r - l, bt - t) / 2 * 0.94 / (1 + far); val hole = rad * p.hole; var a = (p.start - 90) * PI / 180
        row.vals.forEachIndexed { i, v0 ->
            val v = abs(v0 ?: 0.0); if (v == 0.0) return@forEachIndexed; val e = a + v / sum * 2 * PI; val big = if (e - a > PI) 1 else 0; val c = row.points[i] ?: accent(i); val off = (row.far[i] ?: 0.0) * rad; val ox = cx + off * cos((a + e) / 2); val oy = cy + off * sin((a + e) / 2); fun pt(q: Double, k: Double) = "${n(ox + k * cos(q))} ${n(oy + k * sin(q))}"
            if (v / sum > 0.9999) b.append("<circle cx=\"${n(cx)}\" cy=\"${n(cy)}\" r=\"${n((rad + hole) / 2)}\" fill=\"none\" stroke=\"${c.css}\" stroke-width=\"${n(rad - hole)}\"/>")
            else b.append("<path d=\"M${pt(a, rad)}A${n(rad)} ${n(rad)} 0 $big 1 ${pt(e, rad)}${if (hole > 0) "L${pt(e, hole)}A${n(hole)} ${n(hole)} 0 $big 0 ${pt(a, hole)}Z" else "L${n(ox)} ${n(oy)}Z"}\" fill=\"${c.css}\" stroke=\"#fff\" stroke-width=\"1.5\"/>")
            val said = listOfNotNull(if (shows(row, p, "showCatName", i)) row.cats.getOrNull(i) else null, if (shows(row, p, "showVal", i)) say(v0 ?: 0.0, row.format) else null, if (shows(row, p, "showPercent", i)) "${Math.round(v / sum * 100)}%" else null).joinToString(" · ")
            if (said.isNotEmpty() && v / sum > 0.03) { val m = (a + e) / 2; val k = if (hole > 0) (rad + hole) / 2 else rad * 0.66; word(said, ox + k * cos(m), oy + k * sin(m) + size * 0.35, size, if (c.r * 0.299 + c.g * 0.587 + c.b * 0.114 > 165) Tone(40, 40, 40) else Tone.WHITE, "middle", true) }
            a = e
        }
    }

    // ---- Radar ----

    private fun radar(p: Plot, area: Node, l: Double, t: Double, r: Double, bt: Double) {
        val cats = p.rows.maxByOrNull { it.cats.size }?.cats.orEmpty(); val many = maxOf(cats.size, p.rows.maxOf { it.vals.size }); if (many < 2) return
        val all = p.rows.flatMap { it.vals.filterNotNull() }; val (lo, hi, step) = nice(minOf(0.0, all.min()), all.max(), null, null, null); val small = size * 0.92; val cx = (l + r) / 2; val cy = (t + bt) / 2; val rad = (minOf(r - l, bt - t) / 2 - small * 1.8).coerceAtLeast(20.0)
        fun at(i: Int, v: Double): String { val a = i * 2 * PI / many - PI / 2; val k = (v - lo) / (hi - lo) * rad; return "${n(cx + k * cos(a))} ${n(cy + k * sin(a))}" }
        val soft = Tone(ink.r, ink.g, ink.b, 0.2); var k = lo + step; while (k <= hi + step * 0.001) { b.append("<path d=\"M${(0 until many).joinToString("L") { at(it, k) }}Z\" fill=\"none\" stroke=\"${soft.css}\"/>"); k += step }
        for (i in 0 until many) { b.append("<path d=\"M${n(cx)} ${n(cy)}L${at(i, hi)}\" stroke=\"${soft.css}\"/>"); val a = i * 2 * PI / many - PI / 2; val c = cos(a); word(cut(cats.getOrElse(i) { "" }, (r - l) * 0.3, small), cx + (rad + small * 0.7) * c, cy + (rad + small * 0.9) * sin(a) + small * 0.35, small, ink, if (c > 0.15) "start" else if (c < -0.15) "end" else "middle") }
        k = lo + step; while (k <= hi + step * 0.001) { word(say(k, p.rows[0].format), cx + 4, cy - (k - lo) / (hi - lo) * rad + small * 0.35, small * 0.85, Tone(ink.r, ink.g, ink.b, 0.6)); k += step }
        val full = area.kids.any { it.kid("radarStyle")?.get("val") == "filled" }
        for (row in p.rows) { val d = "M" + (0 until many).joinToString("L") { at(it, row.vals.getOrNull(it) ?: lo) } + "Z"; b.append("<path d=\"$d\" fill=\"${if (full) row.tone.css else "none"}\" fill-opacity=\".55\" stroke=\"${row.tone.css}\" stroke-width=\"3\" stroke-linejoin=\"round\"/>") }
    }

    // ---- Os que têm eixos ----

    private fun nice(lo0: Double, hi0: Double, fixLo: Double?, fixHi: Double?, step0: Double?): Triple<Double, Double, Double> {
        var lo = fixLo ?: if (lo0 > 0 && (hi0 - lo0) > hi0 * 0.18) 0.0 else if (lo0 > 0) lo0 - (hi0 - lo0) * 0.3 else lo0; val hi = fixHi ?: if (hi0 < 0) 0.0 else hi0; if (fixLo == null && lo0 >= 0 && lo < 0) lo = 0.0
        val span = (hi - lo).takeIf { it > 0 } ?: 1.0; val raw = span / 5; val mag = 10.0.pow(floor(log10(raw))); val step = step0?.takeIf { it > 0 && span / it < 40 } ?: (listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * mag >= raw * 0.999 } * mag)
        return Triple(fixLo ?: (floor(lo / step + 1e-9) * step), fixHi ?: (ceil(hi / step - 1e-9) * step).let { if (it - hi < step * 0.04 && fixHi == null && step0 == null) it + step else it }, step)
    }

    private fun axes(plots: List<Plot>, area: Node, l0: Double, t0: Double, r0: Double, b0: Double) {
        val main = plots[0]; val side = main.sideways; val xy = main.kind == "scatter"; val bars = plots.filter { it.kind == "bar" }
        val vals = area.all("valAx"); val vAxis = if (xy) vals.getOrNull(1) ?: vals.firstOrNull() else vals.firstOrNull(); val cAxis = if (xy) vals.firstOrNull() else area.kid("catAx") ?: area.kid("dateAx")
        val cats = plots.flatMap { it.rows }.maxByOrNull { it.cats.size }?.cats.orEmpty(); val many = maxOf(cats.size, plots.flatMap { it.rows }.maxOf { it.vals.size })
        fun total(p: Plot, i: Int, sign: Int) = p.rows.sumOf { (it.vals.getOrNull(i) ?: 0.0).let { v -> if (v * sign > 0) v else 0.0 } }
        var lo = 0.0; var hi = 0.0; var seen = false; fun see(v: Double) { if (!seen) { lo = v; hi = v; seen = true } else { lo = minOf(lo, v); hi = maxOf(hi, v) } }
        for (p in plots) when (p.stack) { "percentStacked" -> { see(0.0); see(1.0) }; "stacked" -> for (i in 0 until many) { see(total(p, i, 1)); see(total(p, i, -1)) }; else -> p.rows.forEach { r -> r.vals.forEach { v -> v?.let(::see) } } }
        if (bars.isNotEmpty() || plots.any { it.kind == "area" }) see(0.0)
        fun lim(a: Node?, k: String) = a?.kid("scaling")?.kid(k)?.num("val")
             val pct = plots.any { it.stack == "percentStacked" }
        val (vl, vh, vs) = nice(lo, hi, lim(vAxis, "min"), lim(vAxis, "max") ?: if (pct) 1.0 else null, vAxis?.kid("majorUnit")?.num("val")); val form = if (pct) "0%" else vAxis?.kid("numFmt")?.get("formatCode")?.takeIf { it != "General" } ?: main.rows[0].format
        val shown = vAxis?.kid("delete")?.flag("val") != true && vAxis?.kid("tickLblPos")?.get("val") != "none"; val catsShown = cAxis?.kid("delete")?.flag("val") != true && cAxis?.kid("tickLblPos")?.get("val") != "none"; val ticks = generateSequence(vl) { it + vs }.takeWhile { it <= vh + vs * 0.001 }.take(60).toList(); val small = size * 0.92
        var l = l0; var t = t0 + 4; var r = r0; var bt = b0
        fun title(a: Node?): String = a?.kid("title")?.deep("rich")?.every("t").orEmpty().joinToString("") { it.text }.trim()
        val vt = title(vAxis); val ct = title(cAxis); val down = if (side) vt else ct; val up = if (side) ct else vt
        if (down.isNotEmpty()) { word(down, (l + r) / 2, bt - 2, small, ink, "middle"); bt -= small * 1.7 }; if (up.isNotEmpty()) { word(up, l + small, (t + bt) / 2, small, ink, "middle", turn = -90.0); l += small * 1.7 }
        val vWide = if (shown) ticks.maxOf { say(it, form).length } * small * 0.56 + 8 else 0.0
        val cWide = if (catsShown && side) (cats.maxOfOrNull { it.length } ?: 0).coerceAtMost(28) * small * 0.54 + 8 else 0.0
        l += if (side) cWide else vWide; val slotW = (r - l) / many.coerceAtLeast(1); val long = cats.maxOfOrNull { it.length } ?: 0; val lean = !side && !xy && catsShown && long * small * 0.52 > slotW * (if (cats.any { ' ' in it }) 2.0 else 1.05) && many > 1; val rowsOfWords = if (!side && !xy && !lean && long * small * 0.52 > slotW) 2 else 1
        bt -= if (side) (if (shown) small * 1.7 else 0.0) else if (!catsShown) 0.0 else if (lean) minOf(long, 16) * small * 0.38 + small * 1.2 else small * (0.6 + 1.15 * rowsOfWords)
        if (r - l < 20 || bt - t < 20) return
        fun v(x: Double) = ((x - vl) / (vh - vl).let { if (it == 0.0) 1.0 else it }).coerceIn(0.0, 1.0)
             fun vx(x: Double) = l + v(x) * (r - l)
             fun vy(x: Double) = bt - v(x) * (bt - t)
             val soft = Tone(ink.r, ink.g, ink.b, 0.16)
        val skip = if (side) ceil(vWide / ((r - l) / (ticks.size - 1).coerceAtLeast(1))).toInt().coerceAtLeast(1) else 1
        for ((o, k) in ticks.withIndex()) { if (vAxis?.kid("majorGridlines") != null || k == 0.0 || ticks.size < 2) b.append(if (side) "<path d=\"M${n(vx(k))} ${n(t)}V${n(bt)}\" stroke=\"${soft.css}\"/>" else "<path d=\"M${n(l)} ${n(vy(k))}H${n(r)}\" stroke=\"${soft.css}\"/>"); if (shown) if (side) { if (o % skip == 0) word(say(k, form), vx(k), bt + small * 1.25, small, ink, "middle") } else word(say(k, form), l - 6, vy(k) + small * 0.35, small, ink, "end") }

        if (xy) { points(main, l, t, r, bt, ::vy, cAxis, small); return }
        val slot = (if (side) bt - t else r - l) / many.coerceAtLeast(1); fun mid(i: Int) = if (side) bt - (i + 0.5) * slot else l + (i + 0.5) * slot
        // Barras deitadas que contam de cima para baixo.
        val turned = cAxis?.at("scaling", "orientation")?.get("val") == "maxMin"; fun at(i: Int) = if (turned) (if (side) t + (i + 0.5) * slot else r - (i + 0.5) * slot) else mid(i)
        if (catsShown) { val each = ceil(many * small * 1.3 / if (side) bt - t else if (lean) r - l else 1e9).toInt().coerceAtLeast(1); cats.forEachIndexed { i, c -> if (i % each == 0) { if (side) word(cut(c, cWide + 6, small), l - 6, at(i) + small * 0.35, small, ink, "end") else if (lean) word(cut(c, small * 8.5, small), at(i) + small * 0.3, bt + small * 1.1, small, ink, "end", turn = -40.0) else lines(c, slot, small).forEachIndexed { k, s -> word(s, at(i), bt + small * (1.35 + 1.15 * k), small, ink, "middle") } } } }
        val groups = bars.sumOf { if (it.stack == "stacked" || it.stack == "percentStacked") 1 else it.rows.size }; var g = 0
        for (p in plots) {
            val piled = p.stack == "stacked" || p.stack == "percentStacked"; val pos = DoubleArray(many); val neg = DoubleArray(many)
            fun part(i: Int, x: Double): Double = if (p.stack == "percentStacked") x / (p.rows.sumOf { abs(it.vals.getOrNull(i) ?: 0.0) }.takeIf { it > 0 } ?: 1.0) else x
            when (p.kind) {
                "bar" -> { val ov = if (piled) 0.0 else p.overlap.coerceIn(-1.0, 0.9); val thick = slot / (groups - (groups - 1) * ov + p.gap)
                    p.rows.forEachIndexed { s, row -> val lane = if (piled) g else g + s
                        row.vals.forEachIndexed { i, x0 -> val x = part(i, x0 ?: return@forEachIndexed); val from = if (!piled) 0.0 else if (x >= 0) pos[i] else neg[i]; val to = from + x; if (piled) if (x >= 0) pos[i] = to else neg[i] = to; val order = if (side && !turned) groups - 1 - lane else lane; val a = at(i) - (groups * thick - (groups - 1) * ov * thick) / 2 + order * thick * (1 - ov); val c = row.points[i] ?: row.tone
                            if (side) { val x1 = minOf(vx(from), vx(to)); val x2 = maxOf(vx(from), vx(to)); b.append("<rect x=\"${n(x1)}\" y=\"${n(a)}\" width=\"${n(x2 - x1)}\" height=\"${n(thick)}\" fill=\"${c.css}\"/>"); if (shows(row, p, "showVal", i)) if (piled) word(say(x0, row.format), (x1 + x2) / 2, a + thick / 2 + small * 0.35, small, Tone.WHITE, "middle") else word(say(x0, row.format), (if (x >= 0) x2 + 5 else x1 - 5), a + thick / 2 + small * 0.35, small, ink, if (x >= 0) "start" else "end") }
                            else { val y1 = minOf(vy(from), vy(to)); val y2 = maxOf(vy(from), vy(to)); b.append("<rect x=\"${n(a)}\" y=\"${n(y1)}\" width=\"${n(thick)}\" height=\"${n(y2 - y1)}\" fill=\"${c.css}\"/>"); if (shows(row, p, "showVal", i)) if (piled) word(say(x0, row.format), a + thick / 2, (y1 + y2) / 2 + small * 0.35, small, Tone.WHITE, "middle") else word(say(x0, row.format), a + thick / 2, if (x >= 0) y1 - 4 else y2 + small, small, ink, "middle") } } }
                    g += if (piled) 1 else p.rows.size }
                else -> p.rows.forEach { row -> val under = pos.copyOf(); val pts = row.vals.mapIndexedNotNull { i, x0 -> x0?.let { x -> val to = (if (piled) pos[i] else 0.0) + part(i, x); if (piled) pos[i] = to; Triple(at(i), vy(to), i) } }; if (pts.isEmpty()) return@forEach
                    if (p.kind == "area") { val back = pts.asReversed().joinToString("") { "L${n(it.first)} ${n(vy(if (piled) under[it.third] else 0.0))}" }; b.append("<path d=\"M${pts.joinToString("L") { "${n(it.first)} ${n(it.second)}" }}${back}Z\" fill=\"${row.tone.css}\" fill-opacity=\"${if (piled) 1 else 0.75}\"/>") }
                    else trail(pts.map { it.first to it.second }, row)
                    pts.forEach { if (shows(row, p, "showVal", it.third)) word(say(row.vals[it.third]!!, row.format), it.first, it.second - 8, small, ink, "middle") } }
            }
        }
    }

    private fun lines(s: String, room: Double, at: Double): List<String> { if (s.length * at * 0.52 <= room || ' ' !in s) return listOf(cut(s, room + at, at)); val w = s.split(' '); var a = ""; var i = 0; while (i < w.size && ((a + " " + w[i]).trim().length * at * 0.52 <= room || a.isEmpty())) a = (a + " " + w[i++]).trim(); return listOf(cut(a, room + at, at), cut(w.drop(i).joinToString(" "), room, at)).filter { it.isNotEmpty() } }

    private fun trail(p: List<Pair<Double, Double>>, row: Row) {
        if (row.width > 0 && p.size > 1) { val d = StringBuilder("M${n(p[0].first)} ${n(p[0].second)}"); for (i in 1 until p.size) { val (x, y) = p[i]; if (!row.smooth) d.append("L${n(x)} ${n(y)}") else { val a = p[maxOf(0, i - 2)]; val c = p[i - 1]; val e = p[minOf(p.size - 1, i + 1)]; d.append("C${n(c.first + (x - a.first) / 6)} ${n(c.second + (y - a.second) / 6)} ${n(x - (e.first - c.first) / 6)} ${n(y - (e.second - c.second) / 6)} ${n(x)} ${n(y)}") } }; b.append("<path d=\"$d\" fill=\"none\" stroke=\"${row.tone.css}\" stroke-width=\"${n(row.width.coerceIn(1.5, 9.0))}\" stroke-linejoin=\"round\" stroke-linecap=\"round\"/>") }
        if (row.dots || p.size == 1) p.forEach { b.append("<circle cx=\"${n(it.first)}\" cy=\"${n(it.second)}\" r=\"${n((row.width * 1.3).coerceIn(4.0, 8.0))}\" fill=\"${row.tone.css}\"/>") }
    }

    private fun points(p: Plot, l: Double, t: Double, r: Double, bt: Double, vy: (Double) -> Double, axis: Node?, small: Double) {
        val xs = p.rows.flatMap { it.xs.filterNotNull() }.ifEmpty { p.rows.flatMap { row -> row.vals.indices.map { it + 1.0 } } }; val (xl, xh, step) = nice(xs.min(), xs.max(), axis?.at("scaling", "min")?.num("val"), axis?.at("scaling", "max")?.num("val"), axis?.kid("majorUnit")?.num("val")); fun x(v: Double) = l + (v - xl) / (xh - xl).let { if (it == 0.0) 1.0 else it } * (r - l)
        if (axis?.kid("delete")?.flag("val") != true) generateSequence(xl) { it + step }.takeWhile { it <= xh + step * 0.001 }.take(40).forEach { word(say(it, axis?.kid("numFmt")?.get("formatCode").orEmpty()), x(it), bt + small * 1.35, small, ink, "middle") }
        val fat = p.rows.flatMap { it.fat.filterNotNull() }.maxOrNull() ?: 0.0
        if (fat > 0) { val most = minOf(r - l, bt - t) * 0.125; p.rows.forEach { row -> row.vals.forEachIndexed { i, v -> val q = row.fat.getOrNull(i); if (v != null && q != null && q > 0) b.append("<circle cx=\"${n(x(row.xs.getOrNull(i) ?: (i + 1.0)))}\" cy=\"${n(vy(v))}\" r=\"${n(most * sqrt(q / fat))}\" fill=\"${(row.points[i] ?: row.tone).css}\" fill-opacity=\".85\"/>") } }; return }
        p.rows.forEach { row -> trail(row.vals.mapIndexedNotNull { i, v -> v?.let { x(row.xs.getOrNull(i) ?: (i + 1.0)) to vy(it) } }, row) }
    }
}
