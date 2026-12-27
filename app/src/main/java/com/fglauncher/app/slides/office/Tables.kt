package com.fglauncher.app.slides.office

/** As tabelas do PowerPoint, com o estilo que elas pedem pelo código. */
internal class Tables(private val paints: Paints, private val texts: Texts, private val theme: Theme, private val looks: Map<String, Node>, private val usual: Node?) {
    fun read(t: Node): Grid {
        val pr = t.kid("tblPr"); fun on(k: String) = pr?.flag(k) == true
        val id = pr?.kid("tableStyleId")?.text?.trim().orEmpty(); val look = looks[id] ?: usualLook(id)
        val cols = t.kid("tblGrid")?.all("gridCol").orEmpty().map { (it.num("w") ?: 0.0) / Forms.EMU }.toDoubleArray(); val trs = t.all("tr"); val rows = trs.map { (it.num("h") ?: 0.0) / Forms.EMU }.toDoubleArray()
        val cells = trs.mapIndexed { r, tr -> tr.all("tc").mapIndexed { c, tc ->
            // Do detalhe para o geral: canto, primeira linha, coluna, faixa, tabela inteira.
            val bands = ArrayList<Node>(); fun add(k: String, yes: Boolean) { if (yes) look?.kid(k)?.let { bands += it } }
            val top = on("firstRow") && r == 0; val foot = on("lastRow") && r == trs.size - 1; val a = on("firstCol") && c == 0; val z = on("lastCol") && c == cols.size - 1
            add("firstRow", top); add("lastRow", foot); add("firstCol", a); add("lastCol", z); if (!top && !foot) { val k = r - if (on("firstRow")) 1 else 0; if (on("bandRow")) add(if (k % 2 == 0) "band1H" else "band2H", true); if (on("bandCol")) add(if ((c - if (on("firstCol")) 1 else 0) % 2 == 0) "band1V" else "band2V", true) }; add("wholeTbl", true)
            val p = tc.kid("tcPr"); val across = (tc.int("gridSpan") ?: 1).coerceIn(1, 100); val down = (tc.int("rowSpan") ?: 1).coerceIn(1, 500)
            val fill = paints.fill(p) ?: bands.firstNotNullOfOrNull { b -> b.kid("tcStyle")?.let { s -> paints.fill(s.kid("fill")) ?: s.kid("fillRef")?.let { f -> theme.fill(f.int("idx") ?: 0)?.let { paints.with(paints.tone(f)).fillOf(it) } } } } ?: Fill.None
            fun edge(own: String, side: String, inside: String, outer: Boolean): Line? {
                p?.kid(own)?.let { l -> if (l.kids.isNotEmpty()) return paints.line(l) }
                for (b in bands) { val bd = b.at("tcStyle", "tcBdr") ?: continue; val whole = b.name == "wholeTbl"; val e = bd.kid(if (whole && !outer) inside else side) ?: continue; e.kid("ln")?.let { return paints.line(it) }; e.kid("lnRef")?.let { f -> return theme.line(f.int("idx") ?: 0)?.let { paints.with(paints.tone(f)).line(it) } } }
                return null
            }
            val borders = arrayOf(edge("lnL", "left", "insideV", c == 0), edge("lnT", "top", "insideH", r == 0), edge("lnR", "right", "insideV", c + across >= cols.size), edge("lnB", "bottom", "insideH", r + down >= trs.size))
            val tint = bands.firstNotNullOfOrNull { b -> b.kid("tcTxStyle")?.let { s -> paints.tone(s) ?: s.kid("fontRef")?.let(paints::tone) } }; val bold = bands.any { it.kid("tcTxStyle")?.get("b") == "on" }
            val body = Node("bodyPr", buildMap { put("lIns", p?.get("marL") ?: "91440"); put("rIns", p?.get("marR") ?: "91440"); put("tIns", p?.get("marT") ?: "45720"); put("bIns", p?.get("marB") ?: "45720"); put("anchor", p?.get("anchor") ?: "t"); p?.get("vert")?.let { put("vert", it) } })
            Cell(tc.kid("txBody")?.let { x -> texts.read(x, listOf(x.kid("lstStyle"), usual), listOf(body), tint, bold = bold) }, fill, borders, across, down, tc.flag("hMerge") == true || tc.flag("vMerge") == true)
        } }
        return Grid(cols, rows, cells)
    }

    /** Os estilos de fábrica que alguns programas citam sem descrever. */
    private fun usualLook(id: String): Node? {
        if (id.isEmpty() || id == "{2D5ABB26-0587-4C30-8999-92F81FD0307C}") return null
        if (id == "{5940675A-B579-460E-94D1-54222C63F5DA}") return grid
        return medium.getOrPut(id) { medium2(when (id) { "{21E4AEA4-8DFA-4A89-87EB-49C32662AFE0}" -> "accent2"; "{F5AB1C69-6EDB-4FF4-983F-18BD219EF322}" -> "accent3"; "{00A15C55-8517-42AA-B614-E9B94910E393}" -> "accent4"; "{7DF18680-E054-41AD-8BC1-D1AEF772440D}" -> "accent5"; "{93296810-A885-4BE3-A3E7-6D5BEEA58F35}" -> "accent6"; "{073A0DAA-6AF3-43AB-8588-CEC1D06C72B9}" -> "dk1"; else -> "accent1" }) }
    }

    private companion object {
        val medium = java.util.concurrent.ConcurrentHashMap<String, Node>()
        fun parse(s: String) = Node.read(s.byteInputStream())
        fun ln(side: String, c: String, w: Int = 12_700) = "<$side><ln w=\"$w\"><solidFill><schemeClr val=\"$c\"/></solidFill></ln></$side>"
        val SIDES = listOf("left", "right", "top", "bottom", "insideH", "insideV")
        val grid by lazy { parse("<tblStyle><wholeTbl><tcTxStyle><schemeClr val=\"tx1\"/></tcTxStyle><tcStyle><tcBdr>${SIDES.joinToString("") { ln(it, "tx1") }}</tcBdr></tcStyle></wholeTbl></tblStyle>") }
        fun medium2(a: String): Node {
            fun tint(v: Int) = "<fill><solidFill><schemeClr val=\"$a\"><tint val=\"$v\"/></schemeClr></solidFill></fill>"
             val full = "<fill><solidFill><schemeClr val=\"$a\"/></solidFill></fill>"; val head = "<tcTxStyle b=\"on\"><schemeClr val=\"lt1\"/></tcTxStyle>"
            return parse("<tblStyle><wholeTbl><tcTxStyle><schemeClr val=\"dk1\"/></tcTxStyle><tcStyle><tcBdr>${SIDES.joinToString("") { ln(it, "lt1") }}</tcBdr>${tint(20_000)}</tcStyle></wholeTbl><band1H><tcStyle><tcBdr/>${tint(40_000)}</tcStyle></band1H><band1V><tcStyle><tcBdr/>${tint(40_000)}</tcStyle></band1V><firstRow>$head<tcStyle><tcBdr>${ln("bottom", "lt1", 38_100)}</tcBdr>$full</tcStyle></firstRow><lastRow>$head<tcStyle><tcBdr>${ln("top", "lt1", 38_100)}</tcBdr>$full</tcStyle></lastRow><firstCol>$head<tcStyle><tcBdr/>$full</tcStyle></firstCol><lastCol>$head<tcStyle><tcBdr/>$full</tcStyle></lastCol></tblStyle>")
        }
    }
}
