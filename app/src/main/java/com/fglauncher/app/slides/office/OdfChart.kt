package com.fglauncher.app.slides.office

/** Um gráfico do LibreOffice reescrito do jeito do Office, para que os dois saiam do mesmo desenho. */
internal class OdfChart(private val root: Node) {
    private val chart = root.deep("chart").let { c -> if (c?.kid("plot-area") != null) c else c?.deep("chart") } ?: Node("chart", emptyMap())
    private val styles = root.kid("automatic-styles")?.all("style").orEmpty().associateBy { it["style:name"].orEmpty() }
    private val sheet: List<List<Node>> = rows(chart.kid("table"))

    private fun rows(t: Node?): List<List<Node>> = t?.kids.orEmpty().flatMap { r -> when (r.name) { "table-row" -> listOf(r.all("table-cell").flatMap { c -> List((c.int("table:number-columns-repeated") ?: 1).coerceIn(1, 500)) { c } }); "table-header-rows", "table-rows" -> rows(r); else -> emptyList() } }
    private fun text(c: Node?): String { val b = StringBuilder(); fun go(n: Node) { n.flow?.forEach { if (it is String) b.append(it) else if (it is Node) go(it) } }; c?.all("p")?.forEach(::go); return b.toString().trim() }
    /** `local-table.$B$2:.$B$5` vira as células dele, de cima para baixo ou da esquerda para a direita. */
    private fun cells(at: String?): List<Node?> {
        val m = Regex("\\$?([A-Z]+)\\$?(\\d+)(?::[^\$A-Z]*\\$?([A-Z]+)\\$?(\\d+))?").find(at.orEmpty().substringAfter('.')) ?: return emptyList(); fun col(s: String) = s.fold(0) { a, c -> a * 26 + (c - 'A' + 1) } - 1
        val c1 = col(m.groupValues[1]); val r1 = m.groupValues[2].toInt() - 1; val c2 = m.groupValues[3].ifEmpty { null }?.let(::col) ?: c1; val r2 = m.groupValues[4].toIntOrNull()?.minus(1) ?: r1
        return (r1..minOf(r2, r1 + 1_000)).flatMap { r -> (c1..minOf(c2, c1 + 1_000)).map { c -> sheet.getOrNull(r)?.getOrNull(c) } }
    }
    private fun props(n: Node?, part: String) = styles[n?.get("chart:style-name").orEmpty()]?.kid(part)

    private fun make(name: String, vararg a: Pair<String, String>, kids: List<Node?> = emptyList(), text: String = "") = Node(name, a.toMap()).also { x -> x.kids += kids.filterNotNull(); x.text = text }
    private fun flag(k: String, v: String) = make(k, "val" to v)
    private fun solid(hex: String?) = hex?.trim()?.removePrefix("#")?.takeIf { it.length == 6 }?.let { make("solidFill", kids = listOf(make("srgbClr", "val" to it))) }
    private fun cache(l: List<Node?>, words: Boolean) = make(if (words) "strCache" else "numCache", kids = listOf(flag("ptCount", "${l.size}")) + l.mapIndexedNotNull { i, c -> (if (words) text(c) else c?.get("office:value")?.takeIf { it != "NaN" })?.let { make("pt", "idx" to "$i", kids = listOf(make("v", text = it))) } })

    fun office(): Node {
        val area = chart.kid("plot-area"); val pp = props(area, "chart-properties"); val main = chart["chart:class"].orEmpty().substringAfter(':')
        val axes = area?.all("axis").orEmpty(); val side = pp?.get("chart:vertical") == "true"; val stack = if (pp?.get("chart:percentage") == "true") "percentStacked" else if (pp?.get("chart:stacked") == "true") "stacked" else "clustered"
        val cats = axes.firstOrNull { it["chart:dimension"] == "x" }?.kid("categories")?.get("table:cell-range-address")?.let(::cells).orEmpty()
        val groups = area?.all("series").orEmpty().groupBy { (it["chart:class"] ?: "chart:$main").substringAfter(':') }
        val plots = groups.map { (kind0, list) ->
            val kind = if (main == "ring" || main == "circle") main else kind0; val name = when (kind) { "line", "stock" -> "lineChart"; "area" -> "areaChart"; "circle" -> "pieChart"; "ring" -> "doughnutChart"; "scatter" -> "scatterChart"; "bubble" -> "bubbleChart"; "radar", "filled-radar" -> "radarChart"; else -> "barChart" }
            val lined = name == "lineChart" || name == "scatterChart" || name == "radarChart" && kind != "filled-radar"
            val rows = list.mapIndexed { i, s ->
                val g = props(s, "graphic-properties"); val c = props(s, "chart-properties"); val vals = cells(s["chart:values-cell-range-address"]); val domains = s.all("domain").map { cells(it["table:cell-range-address"]) }; val color = if (lined) g?.get("svg:stroke-color") else g?.get("draw:fill-color")
                var at = 0; val points = s.all("data-point").flatMap { d -> val from = at; val many = (d.int("chart:repeated") ?: 1).coerceIn(1, 1_000); at += many; val own = props(d, "graphic-properties"); val far = props(d, "chart-properties")?.get("chart:pie-offset"); if (many > 50 || own == null && far == null) emptyList() else (from until at).map { k -> make("dPt", kids = listOf(flag("idx", "$k"), solid(own?.get("draw:fill-color") ?: own?.get("svg:stroke-color"))?.let { make("spPr", kids = listOf(it)) }, far?.let { flag("explosion", it) })) } }
                val num = c?.get("chart:data-label-number") ?: "none"; val xs = domains.lastOrNull() ?: domains.firstOrNull()
                make("ser", kids = listOf(flag("idx", "$i"), make("tx", kids = listOf(cache(cells(s["chart:label-cell-address"]), true))), make("spPr", kids = listOf(if (lined) make("ln", "w" to "${((Regex("[0-9.]+").find(g?.get("svg:stroke-width").orEmpty())?.value?.toDoubleOrNull() ?: 0.08) * 360_000).toInt()}", kids = listOf(if (g?.get("draw:stroke") == "none") make("noFill") else solid(color))) else solid(color))),
                    if (c?.get("chart:symbol-type").let { it == null || it == "none" }) make("marker", kids = listOf(flag("symbol", "none"))) else make("marker", kids = listOf(flag("symbol", "circle"), solid(color)?.let { make("spPr", kids = listOf(it)) })), flag("smooth", if ((pp?.get("chart:interpolation") ?: "none") == "none") "0" else "1"),
                    make("dLbls", kids = listOf(flag("showVal", if ("value" in num) "1" else "0"), flag("showPercent", if ("percentage" in num) "1" else "0"), flag("showCatName", if (c?.get("chart:data-label-text") == "true") "1" else "0"))), c?.get("chart:pie-offset")?.let { flag("explosion", it) }) + points +
                    if (name == "scatterChart" || name == "bubbleChart") listOf(xs?.let { make("xVal", kids = listOf(cache(it, false))) }, make("yVal", kids = listOf(cache(if (name == "bubbleChart" && domains.size > 1) domains[0] else vals, false))), if (name == "bubbleChart") make("bubbleSize", kids = listOf(cache(vals, false))) else null) else listOf(make("cat", kids = listOf(cache(cats, true))), make("val", kids = listOf(cache(vals, false)))))
            }
            val gap = props(axes.firstOrNull { it["chart:dimension"] == "y" }, "chart-properties")
            make(name, kids = listOf(flag("barDir", if (side) "bar" else "col"), flag("grouping", stack), flag("gapWidth", gap?.get("chart:gap-width") ?: "100"), flag("overlap", gap?.get("chart:overlap") ?: "0"), flag("varyColors", if (name == "pieChart" || name == "doughnutChart") "1" else "0"), flag("firstSliceAng", "${(90 - (pp?.get("chart:angle-offset")?.toDoubleOrNull() ?: 90.0)).mod(360.0)}"), if (kind == "filled-radar") flag("radarStyle", "filled") else null) + rows)
        }
        fun axis(d: String, name: String): Node { val a = axes.firstOrNull { it["chart:dimension"] == d }; val c = props(a, "chart-properties"); return make(name, kids = listOf(make("scaling", kids = listOf(c?.get("chart:minimum")?.let { flag("min", it) }, c?.get("chart:maximum")?.let { flag("max", it) }, if (c?.get("chart:reverse-direction") == "true") flag("orientation", "maxMin") else null)), flag("delete", if (a == null || c?.get("chart:visible") == "false") "1" else "0"), if (c?.get("chart:display-label") == "false") flag("tickLblPos", "none") else null, if (a?.all("grid")?.any { it["chart:class"] != "minor" } == true) make("majorGridlines") else null, c?.get("chart:interval-major")?.let { flag("majorUnit", it) }, a?.kid("title")?.let(::title))) }
        val words = props(chart.kid("legend"), "text-properties") ?: props(axes.firstOrNull(), "text-properties"); val size = Regex("[0-9.]+").find(words?.get("fo:font-size").orEmpty())?.value?.toDoubleOrNull() ?: 10.0; val back = props(chart, "graphic-properties")
        return make("chartSpace", kids = listOf(make("chart", kids = listOf(chart.kid("title")?.let(::title), if (chart.kid("title") == null) flag("autoTitleDeleted", "1") else null, make("plotArea", kids = plots + if (main == "scatter" || main == "bubble") listOf(axis("x", "valAx"), axis("y", "valAx")) else listOf(axis("x", "catAx"), axis("y", "valAx"))), chart.kid("legend")?.let { l -> make("legend", kids = listOf(flag("legendPos", when (l["chart:legend-position"]) { "bottom" -> "b"; "top" -> "t"; "start" -> "l"; else -> "r" }))) })),
            if (back?.get("draw:fill") == "solid") solid(back["draw:fill-color"])?.let { make("spPr", kids = listOf(it)) } else null, make("txPr", kids = listOf(make("p", kids = listOf(make("pPr", kids = listOf(make("defRPr", "sz" to "${(size * 100).toInt()}", kids = listOf(solid(words?.get("fo:color")))))))))))) 
    }
    private fun title(t: Node): Node { val p = props(t, "text-properties"); return make("title", kids = listOf(make("tx", kids = listOf(make("rich", kids = listOf(make("p", kids = listOf(make("r", kids = listOf(make("rPr", "sz" to "${((Regex("[0-9.]+").find(p?.get("fo:font-size").orEmpty())?.value?.toDoubleOrNull() ?: 13.0) * 100).toInt()}", "b" to if (p?.get("fo:font-weight") == "bold") "1" else "0", kids = listOf(solid(p?.get("fo:color")))), make("t", text = text(t)))))))))))) }
}
