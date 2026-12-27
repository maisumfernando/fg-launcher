package com.fglauncher.app.slides.office

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Uma apresentação do LibreOffice (.odp e o modelo .otp). Vira os mesmos slides que a do PowerPoint, e a mesma página os mostra. */
class Odp(file: File, private val forms: Forms) : Deck {
    private val pack = Pack(file)
    private val content = pack.xml("content.xml", true) ?: throw IllegalStateException("sem apresentação")
    private val looks = pack.xml("styles.xml", true)
    private val body = content.at("body", "presentation") ?: throw IllegalStateException("sem apresentação")
    private val masters = looks?.kid("master-styles")?.all("master-page").orEmpty().associateBy { it["style:name"].orEmpty() }
    // Os estilos vêm antes dos slides, porque é por eles que se sabe quais estão escondidos.
    private val common by lazy { looks?.kid("styles")?.all("style").orEmpty().associateBy { it["style:family"].orEmpty() + "/" + it["style:name"].orEmpty() } }
    private val commonLists by lazy { looks?.kid("styles")?.all("list-style").orEmpty().associateBy { it["style:name"].orEmpty() } }
    private val usual by lazy { looks?.kid("styles")?.all("default-style").orEmpty().associateBy { it["style:family"].orEmpty() } }
    private val art by lazy { looks?.kid("styles")?.kids.orEmpty().filter { it.name in ART }.associateBy { it.name + "/" + it["draw:name"].orEmpty() } }
    private val faces by lazy { (content.kid("font-face-decls")?.all("font-face").orEmpty() + looks?.kid("font-face-decls")?.all("font-face").orEmpty()).associate { it["style:name"].orEmpty() to it["svg:font-family"].orEmpty().trim('\'', '"', ' ') } }
    private val shelves = ConcurrentHashMap<Int, Shelf>()
    private fun shelf(root: Node?) = shelves.getOrPut(if (root === content) 0 else 1) { Shelf(root) }

    private val pages: List<Node> = run { val all = body.all("page"); all.filter { p -> shelf(content).find("drawing-page", p["draw:style-name"]).firstNotNullOfOrNull { it.kid("drawing-page-properties")?.get("presentation:visibility") } != "hidden" }.ifEmpty { all } }
    private val every = body.all("page")
    private val sheet = run { val m = masters[pages.firstOrNull()?.get("draw:master-page-name").orEmpty()] ?: masters.values.firstOrNull(); (looks?.kid("automatic-styles")?.all("page-layout").orEmpty()).firstOrNull { it["style:name"] == m?.get("style:page-layout-name") }?.kid("page-layout-properties") }
    override val wide = len(sheet?.get("fo:page-width")) ?: 1058.27
    override val high = len(sheet?.get("fo:page-height")) ?: 595.28
    override val count get() = pages.size
    init { check(pages.isNotEmpty()) { "sem slides" } }

    @Volatile override var lost = false; private set
    override fun file(path: String) = pack.open(path)
    override fun size(path: String) = pack.size(path)
    override fun close() = pack.close()

    // ---- Estilos: cada um herda do pai, e o do próprio arquivo vence o comum ----

    private inner class Shelf(root: Node?) {
        private val own = root?.kid("automatic-styles")?.all("style").orEmpty().associateBy { it["style:family"].orEmpty() + "/" + it["style:name"].orEmpty() }
        private val lists = root?.kid("automatic-styles")?.all("list-style").orEmpty().associateBy { it["style:name"].orEmpty() }
        private val chains = ConcurrentHashMap<String, List<Node>>()
        fun find(family: String, name: String?): List<Node> = if (name.isNullOrEmpty()) emptyList() else chains.getOrPut("$family/$name") {
            val out = ArrayList<Node>(); var k: String? = name
            while (k != null && out.size < 24) { val s = (if (out.isEmpty()) own["$family/$k"] else null) ?: common["$family/$k"] ?: own["$family/$k"] ?: break; if (s in out) break; out += s; k = s["style:parent-style-name"] }
            out
        }
        fun list(name: String?): Node? = if (name.isNullOrEmpty()) null else lists[name] ?: commonLists[name]
    }
    /** Uma pilha de estilos, do mais próximo ao mais distante: a resposta é de quem falar primeiro. */
    private class Chain(val list: List<Node>, private val part: String) {
        val props = list.mapNotNull { it.kid(part) }
        operator fun get(k: String): String? { for (p in props) p[k]?.let { return it }; return null }
        fun on(k: String) = get(k) == "true"
    }

    // ---- Slides ----

    private val made = object : LinkedHashMap<Int, Slide>(8, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<Int, Slide>) = size > 5 }
    override fun slide(i: Int): Slide = synchronized(made) { made.getOrPut(i) { build(i) } }
    override fun title(i: Int): String {
        val frames = pages[i].every("frame"); fun text(n: Node?) = n?.kid("text-box")?.let(::plain).orEmpty()
        return text(frames.firstOrNull { it["presentation:class"] == "title" }).ifEmpty { frames.map { text(it) }.firstOrNull { it.length > 2 }.orEmpty() }.ifEmpty { pages[i]["draw:name"].orEmpty().takeIf { !Regex("(page|slide|p[áa]gina)\\s*\\d+", RegexOption.IGNORE_CASE).matches(it) }.orEmpty() }.replace(Regex("\\s+"), " ").trim().take(120)
    }
    private fun plain(n: Node): String { val b = StringBuilder(); fun go(x: Any) { when (x) { is String -> b.append(x.replace(Regex("\\s+"), " ")); is Node -> when (x.name) { "s" -> b.append(" "); "tab" -> b.append(" "); "line-break" -> b.append("\n"); "annotation", "notes" -> Unit; else -> { x.flow?.forEach(::go); if (x.name == "p" || x.name == "h") b.append("\n") } } } }; go(n); return b.toString().trim() }

    private fun build(i: Int): Slide {
        val page = pages[i]; val master = masters[page["draw:master-page-name"].orEmpty()]; val mine = shelf(content); val theirs = shelf(looks)
        val look = Chain(mine.find("drawing-page", page["draw:style-name"]), "drawing-page-properties"); val base = Chain(theirs.find("drawing-page", master?.get("draw:style-name")), "drawing-page-properties")
        val own = look["draw:fill"]?.takeIf { it != "none" }; val back = (if (own != null) paint(look, wide, high) else if (look["presentation:background-visible"] != "false") paint(base, wide, high) else null)?.takeIf { it !is Fill.None } ?: Fill.Flat(Tone.WHITE)
        val items = ArrayList<Item>()
        if (master != null && look["presentation:background-objects-visible"] != "false") Draw(theirs, i, page, look, true, "m").run { master.kids.forEach { k -> one(k)?.let { items += it } } }
        val draw = Draw(mine, i, page, look, false, "o"); page.kids.forEach { k -> draw.one(k)?.let { items += it } }
        val notes = page.kid("notes")?.all("frame").orEmpty().filter { it["presentation:class"] == "notes" }.joinToString("\n") { f -> f.kid("text-box")?.let(::plain).orEmpty() }.trim()
        val (kind, time) = change(look)
        return Slide(back, items, steps(page, draw.ids), kind, time, title(i), notes)
    }

    // ---- Tintas ----

    private fun paint(c: Chain, w: Double, h: Double, usually: String = "none"): Fill {
        val clear = percent(c["draw:opacity"]) ?: 1.0; fun soft(t: Tone) = if (clear < 1) Tone(t.r, t.g, t.b, t.a * clear) else t
        return when (c["draw:fill"] ?: usually) {
            "solid" -> Fill.Flat(soft(Paints.hex(c["draw:fill-color"]) ?: Tone(114, 159, 207)))
            "gradient" -> art["gradient/" + c["draw:fill-gradient-name"].orEmpty()]?.let { g -> fade(g, ::soft) } ?: Fill.Flat(soft(Paints.hex(c["draw:fill-color"]) ?: Tone(114, 159, 207)))
            "bitmap" -> art["fill-image/" + c["draw:fill-image-name"].orEmpty()]?.let { m -> source(m["xlink:href"])?.let { p -> val own = natural(p); fun side(k: String, whole: Double, z: Double?) = c[k]?.let { v -> if (v.endsWith("%")) (percent(v) ?: 1.0) * whole else len(v) }?.takeIf { it > 0 } ?: z ?: whole
             val a = side("draw:fill-image-width", w, own?.first); val b = side("draw:fill-image-height", h, own?.second); Fill.Photo(p, null, clear, if ((c["style:repeat"] ?: "repeat") == "repeat" && a >= 1 && b >= 1 && (a < w * 0.98 || b < h * 0.98)) doubleArrayOf(a, b) else null) } } ?: Fill.None
            "hatch" -> art["hatch/" + c["draw:fill-hatch-name"].orEmpty()]?.let { x -> val turn = (x["draw:rotation"]?.removeSuffix("deg")?.toDoubleOrNull() ?: 0.0).let { if (x["draw:rotation"].orEmpty().endsWith("deg")) it else it / 10 } % 180; val two = x["draw:style"] != "single"; Fill.Weave(if (two) (if (turn % 90 == 0.0) "cross" else "diagCross") else if (turn < 20 || turn > 160) "horz" else if (turn in 70.0..110.0) "vert" else if (turn < 90) "ltUpDiag" else "ltDnDiag", Paints.hex(x["draw:color"]) ?: Tone.BLACK, if (c.on("draw:fill-hatch-solid")) Paints.hex(c["draw:fill-color"]) ?: Tone.WHITE else Tone(255, 255, 255, 0.0)) } ?: Fill.None
            else -> Fill.None
        }
    }
    private fun fade(g: Node, soft: (Tone) -> Tone): Fill {
        val style = g["draw:style"] ?: "linear"; val edge = (percent(g["draw:border"]) ?: 0.0).coerceIn(0.0, 0.99); fun dim(t: Tone, k: String): Tone { val v = percent(g[k]) ?: 1.0; return if (v >= 1) t else Tone((t.r * v).toInt(), (t.g * v).toInt(), (t.b * v).toInt()) }
        var stops = g.all("gradient-stop").mapNotNull { s -> Paints.hex(s["loext:color-value"])?.let { (s.num("svg:offset") ?: 0.0) to it } }
        if (stops.size < 2) stops = listOf(0.0 to dim(Paints.hex(g["draw:start-color"]) ?: Tone.WHITE, "draw:start-intensity"), 1.0 to dim(Paints.hex(g["draw:end-color"]) ?: Tone.BLACK, "draw:end-intensity"))
        val turn = g["draw:angle"].orEmpty().let { a -> val v = a.removeSuffix("deg").removeSuffix("rad").toDoubleOrNull() ?: 0.0; if (a.endsWith("deg")) v else if (a.endsWith("rad")) v * 180 / PI else v / 10 }
        return when (style) {
            // Sem giro, a cor do começo fica em cima.
            "linear" -> Fill.Fade(stops.map { (at, t) -> edge + at * (1 - edge) to soft(t) }, 90 - turn)
            "axial" -> { val half = stops.map { (at, t) -> (1 - at) * (1 - edge) / 2 to soft(t) }.sortedBy { it.first }; Fill.Fade(half + half.map { (at, t) -> 1 - at to t }.sortedBy { it.first }, 90 - turn) }
            // Nas que saem do centro, o começo é a cor da borda.
            else -> Fill.Fade(stops.map { (at, t) -> (1 - at) * (1 - edge) to soft(t) }.sortedBy { it.first }, null, true, percent(g["draw:cx"]) ?: 0.5, percent(g["draw:cy"]) ?: 0.5)
        }
    }
    private fun line(c: Chain, usually: String = "none"): Line? {
        val kind = c["draw:stroke"] ?: usually; if (kind == "none") return null
        val wide = (len(c["svg:stroke-width"]) ?: 0.0).coerceAtLeast(1.0); val t = Paints.hex(c["svg:stroke-color"]) ?: Tone(52, 101, 164); val clear = percent(c["svg:stroke-opacity"]) ?: 1.0
        val dash = if (kind == "dash") art["stroke-dash/" + c["draw:stroke-dash"].orEmpty()]?.let { d -> fun size(k: String, z: Double) = d[k]?.let { v -> if (v.endsWith("%")) (percent(v) ?: z) else (len(v) ?: 0.0) / wide } ?: z
         val gap = size("draw:distance", 1.0).coerceAtLeast(0.4); val out = ArrayList<Double>(); for (k in 1..2) repeat((d.int("draw:dots$k") ?: 0).coerceAtMost(4)) { out += size("draw:dots$k-length", 1.0).coerceAtLeast(0.4); out += gap }; out.joinToString(" ") { n(it) } }?.ifEmpty { null } ?: "dash" else ""
        fun tip(k: String): Pair<String, Double> { val m = c["draw:marker-$k"].orEmpty().lowercase(); val s = (len(c["draw:marker-$k-width"]) ?: (wide * 3)) / wide; return (if (m.isEmpty()) "" else if ("circle" in m || "oval" in m) "oval" else if ("diamond" in m || "square" in m) "diamond" else if ("line" in m || "open" in m) "arrow" else "triangle") to s.coerceIn(1.5, 12.0) }
        val a = tip("start"); val z = tip("end")
        return Line(wide, if (clear < 1) Tone(t.r, t.g, t.b, clear) else t, dash, if (c["svg:stroke-linecap"] == "round") "rnd" else "", a.first, z.first, a.second, z.second)
    }
    private fun glow(c: Chain): Glow? { if (c["draw:shadow"] != "visible") return null; val t = Paints.hex(c["draw:shadow-color"]) ?: Tone(128, 128, 128); return Glow(len(c["draw:shadow-offset-x"]) ?: 11.0, len(c["draw:shadow-offset-y"]) ?: 11.0, len(c["loext:shadow-blur"]) ?: 0.0, Tone(t.r, t.g, t.b, percent(c["draw:shadow-opacity"]) ?: 1.0)) }

    /** O caminho de uma imagem ou de um vídeo dentro do pacote; o que está fora dele não é buscado. */
    private fun source(href: String?): String? { val p = href.orEmpty().removePrefix("./"); return if (p.isEmpty() || ':' in p.substringBefore('/') || !pack.has(p) || p.substringAfterLast('.').lowercase() in setOf("svm", "emf", "wmf", "tif", "tiff")) null else p }
    private val sizes = ConcurrentHashMap<String, Pair<Double, Double>>()
    /** O tamanho de uma imagem em pontos de tela, com a resolução que ela declara: o corte do LibreOffice é medido nele. */
    private fun natural(path: String): Pair<Double, Double>? = sizes[path] ?: runCatching { pack.open(path)?.use { Picture.size(it) } }.getOrNull()?.also { sizes[path] = it }

    // ---- Desenho ----

    private inner class Draw(val shelf: Shelf, val index: Int, val page: Node, val look: Chain, val master: Boolean, val mark: String) {
        val ids = HashMap<String, String>(); private var next = 0
        private fun named(n: Node): String { val id = "$mark${next++}"; for (k in listOf("xml:id", "draw:id")) n[k]?.let { ids[it] = id }; return id }

        fun one(n: Node, dx: Double = 0.0, dy: Double = 0.0): Item? = runCatching { when (n.name) {
            "frame" -> frame(n)
            "custom-shape", "rect", "ellipse", "circle", "path", "polygon", "polyline", "regular-polygon", "caption" -> form(n)
            "line", "connector", "measure" -> stroke(n)
            "g" -> group(n)
            "a" -> n.kids.firstNotNullOfOrNull { one(it) }?.let { x -> goes(n["xlink:href"]).let { if (it.isEmpty()) x else x.copy(go = it) } }
            else -> null
        } }.getOrNull()

        private fun group(n: Node): Item? {
            val id = named(n); val kids = n.kids.mapNotNull { one(it) }; if (kids.isEmpty()) return null
            val x = kids.minOf { it.x }; val y = kids.minOf { it.y }; val w = kids.maxOf { it.x + it.w } - x; val h = kids.maxOf { it.y + it.h } - y
            return Item(id, x, y, w, h, kids = kids.map { it.copy(x = it.x - x, y = it.y - y) }, go = click(n))
        }

        /** Onde fica uma peça. O LibreOffice gira em volta da origem e só depois leva a peça para o lugar. */
        private fun place(n: Node, w: Double, h: Double): DoubleArray {
            val x = len(n["svg:x"]) ?: 0.0; val y = len(n["svg:y"]) ?: 0.0; val t = n["draw:transform"] ?: return doubleArrayOf(x, y, w, h, 0.0)
            var a = 1.0; var b = 0.0; var c = 0.0; var d = 1.0; var e = x; var f = y
            fun then(a2: Double, b2: Double, c2: Double, d2: Double, e2: Double, f2: Double) { val na = a2 * a + c2 * b; val nb = b2 * a + d2 * b; val nc = a2 * c + c2 * d; val nd = b2 * c + d2 * d; val ne = a2 * e + c2 * f + e2; val nf = b2 * e + d2 * f + f2; a = na; b = nb; c = nc; d = nd; e = ne; f = nf }
            for (m in Regex("(\\w+)\\s*\\(([^)]*)\\)").findAll(t)) { val v = m.groupValues[2].trim().split(Regex("[ ,]+")); fun num(i: Int) = v.getOrNull(i)?.toDoubleOrNull() ?: 0.0
                when (m.groupValues[1]) { "rotate" -> { val q = -num(0); then(cos(q), sin(q), -sin(q), cos(q), 0.0, 0.0) }; "translate" -> then(1.0, 0.0, 0.0, 1.0, len(v.getOrNull(0)) ?: 0.0, len(v.getOrNull(1)) ?: 0.0); "scale" -> then(num(0), 0.0, 0.0, v.getOrNull(1)?.toDoubleOrNull() ?: num(0), 0.0, 0.0)
                    "matrix" -> then(num(0), num(1), num(2), num(3), len(v.getOrNull(4)) ?: 0.0, len(v.getOrNull(5)) ?: 0.0) } }
            val sx = sqrt(a * a + b * b); val sy = sqrt(c * c + d * d); val nw = w * sx; val nh = h * sy; val cx = a * w / 2 + c * h / 2 + e; val cy = b * w / 2 + d * h / 2 + f
            return doubleArrayOf(cx - nw / 2, cy - nh / 2, nw, nh, atan2(b, a) * 180 / PI)
        }
        private fun style(n: Node) = n["presentation:style-name"]?.let { shelf.find("presentation", it) } ?: shelf.find("graphic", n["draw:style-name"])
        private fun chain(n: Node) = Chain(style(n) + listOfNotNull(usual["graphic"]), "graphic-properties")

        private fun form(n: Node): Item? {
            val id = named(n); val c = chain(n); val view = n["svg:viewBox"].orEmpty().split(' ').mapNotNull { it.toDoubleOrNull() }
            val w0 = len(n["svg:width"]) ?: len(n["svg:r"])?.times(2) ?: len(n["svg:rx"])?.times(2) ?: return null; val h0 = len(n["svg:height"]) ?: len(n["svg:r"])?.times(2) ?: len(n["svg:ry"])?.times(2) ?: len(c["fo:min-height"]) ?: return null
            val p = place(n, w0, h0); if (n["svg:cx"] != null && n["draw:transform"] == null) { p[0] = (len(n["svg:cx"]) ?: 0.0) - w0 / 2; p[1] = (len(n["svg:cy"]) ?: 0.0) - h0 / 2 }
            val w = p[2]; val h = p[3]; val line = line(c, "solid"); val fill = paint(c, w, h, if (n.name == "polyline") "none" else "solid"); val g = n.kid("enhanced-geometry")
            fun scaled(f: (Double, Double, Double, Double) -> String): Shape { val vw = view.getOrNull(2)?.takeIf { it > 0 } ?: (w / Enhanced.PX); val vh = view.getOrNull(3)?.takeIf { it > 0 } ?: (h / Enhanced.PX); return Shape(listOf(Stroke(f(view.getOrNull(0) ?: 0.0, view.getOrNull(1) ?: 0.0, w / vw, h / vh)))) }
            val shape: Shape = when (n.name) {
                "custom-shape" -> { val type = g?.get("draw:type").orEmpty().removePrefix("ooxml-"); val ready = g != null && g["draw:type"].orEmpty().startsWith("ooxml-") && (type == "rect" || forms.knobs(type) != null)
                    if (g == null) Forms.rect(w * Forms.EMU, h * Forms.EMU) else if (ready) { val v = g["draw:modifiers"].orEmpty().trim().split(' ').filter { it.isNotEmpty() }; forms.preset(type, forms.knobs(type).orEmpty().zip(v).map { (k, x) -> k to "val $x" }, w * Forms.EMU, h * Forms.EMU) } else Enhanced(g, w, h, line != null, fill !is Fill.None).shape() }
                "ellipse", "circle" -> if (n["draw:kind"].let { it == null || it == "full" }) forms.preset("ellipse", emptyList(), w * Forms.EMU, h * Forms.EMU) else slice(n, w, h)
                "path" -> scaled { x, y, kx, ky -> Enhanced.svg(n["svg:d"].orEmpty(), x, y, kx, ky) }.let { s -> if (n["svg:d"].orEmpty().none { it == 'z' || it == 'Z' }) Shape(s.strokes.map { Stroke(it.d, "n") }) else s }
                "polygon", "polyline" -> scaled { x, y, kx, ky -> Enhanced.points(n["draw:points"].orEmpty(), x, y, kx, ky, n.name == "polygon") }
                "regular-polygon" -> { val many = (n.int("draw:corners") ?: 5).coerceIn(3, 60); val star = n["draw:concave"] == "true"; val deep = 1 - (percent(n["draw:sharpness"]) ?: 0.5); val all = if (star) many * 2 else many; Shape(listOf(Stroke("M" + (0 until all).joinToString("L") { i -> val a = -PI / 2 + i * 2 * PI / all; val k = if (star && i % 2 == 1) deep else 1.0; "${n(w / 2 + w / 2 * k * cos(a))} ${n(h / 2 + h / 2 * k * sin(a))}" } + "Z"))) }
                else -> { val r = len(n["draw:corner-radius"]) ?: 0.0; if (r > 0) forms.preset("roundRect", listOf("adj" to "val ${(r / minOf(w, h) * 100_000).coerceIn(0.0, 50_000.0)}"), w * Forms.EMU, h * Forms.EMU) else Forms.rect(w * Forms.EMU, h * Forms.EMU) }
            }
            val words = if (n.kids.any { it.name == "p" || it.name == "list" || it.name == "h" }) words(n, c, style(n), id, "", true) else null
            // Letras de enfeite: o texto toma a cor da forma e o tamanho dela, e a forma em si não aparece.
            if (g?.get("draw:text-path") == "true" && words != null) { val rows = words.paras.count { it.bits.isNotEmpty() }.coerceAtLeast(1); val most = words.paras.maxOf { q -> q.bits.sumOf { it.text.trim().length } }.coerceAtLeast(1); val big = minOf(h / rows * 0.92, w / most * 1.9).coerceIn(6.0, 400.0)
                return Item(id, p[0], p[1], w, h, p[4], words = Words(words.paras.filter { it.bits.isNotEmpty() }.map { q -> Para(q.bits.map { b -> Bit(b.text, big, b.font, b.bold, b.italic, tone = fill.main ?: b.tone) }, "center", lines = 0.9, size = big) }, DoubleArray(4), "middle", center = true, wrap = false), go = click(n)) }
            return Item(id, p[0], p[1], w, h, p[4], g?.get("draw:mirror-horizontal") == "true", g?.get("draw:mirror-vertical") == "true", shape, fill, line, glow(c), words, go = click(n))
        }
        private fun slice(n: Node, w: Double, h: Double): Shape { val s = -(n.num("draw:start-angle") ?: 0.0) * PI / 180; var e = -(n.num("draw:end-angle") ?: 0.0) * PI / 180; while (e >= s) e -= 2 * PI; val p = Path2(1.0, 1.0); p.move(w / 2 + w / 2 * cos(s), h / 2 + h / 2 * sin(s)); p.turn(w / 2, h / 2, w / 2, h / 2, s, e); if (n["draw:kind"] == "section") p.line(w / 2, h / 2); if (n["draw:kind"] != "arc") p.close(); return Shape(listOf(Stroke(p.toString(), if (n["draw:kind"] == "arc") "n" else ""))) }

        private fun stroke(n: Node): Item? {
            val id = named(n); val c = chain(n); val x1 = len(n["svg:x1"]) ?: return null; val y1 = len(n["svg:y1"]) ?: return null; val x2 = len(n["svg:x2"]) ?: return null; val y2 = len(n["svg:y2"]) ?: return null
            val x = minOf(x1, x2); val y = minOf(y1, y2); val w = abs(x2 - x1); val h = abs(y2 - y1); val d = n["svg:d"].orEmpty()
            val path = if (d.isNotEmpty()) Enhanced.svg(d, x / Enhanced.PX, y / Enhanced.PX, Enhanced.PX, Enhanced.PX) else if (n.name == "connector" && n["draw:type"] != "line" && w > 1 && h > 1) "M${n(x1 - x)} ${n(y1 - y)}L${n(w / 2)} ${n(y1 - y)}L${n(w / 2)} ${n(y2 - y)}L${n(x2 - x)} ${n(y2 - y)}" else "M${n(x1 - x)} ${n(y1 - y)}L${n(x2 - x)} ${n(y2 - y)}"
            if (n["draw:transform"] != null) { val p = place(n, w, h); return Item(id, p[0] + x, p[1] + y, w, h, p[4], shape = Shape(listOf(Stroke(path, "n"))), line = line(c, "solid"), glow = glow(c)) }
            return Item(id, x, y, w, h, shape = Shape(listOf(Stroke(path, "n"))), line = line(c, "solid"), glow = glow(c), go = click(n), words = if (plain(n).isNotEmpty()) words(n, c, style(n), id, "", true) else null)
        }

        private fun frame(n: Node): Item? {
            val kind = n["presentation:class"].orEmpty()
            if (master && (kind in setOf("title", "subtitle", "outline", "notes", "graphic", "object", "text") || n["presentation:placeholder"] == "true" && kind !in FEET)) return null
            if (master && kind in FEET && look[when (kind) { "footer" -> "presentation:display-footer"; "page-number" -> "presentation:display-page-number"; "date-time" -> "presentation:display-date-time"; else -> "presentation:display-header" }] != "true") return null
            if (!master && n["presentation:placeholder"] == "true" && plain(n).isEmpty()) return null
            val id = named(n); val c = chain(n); val w0 = len(n["svg:width"]) ?: len(c["fo:min-width"]) ?: return null; val h0 = len(n["svg:height"]) ?: len(c["fo:min-height"]) ?: len(n.kid("text-box")?.get("fo:min-height")) ?: return null
            val p = place(n, w0, h0); val w = p[2]; val h = p[3]; val go = click(n)
            fun base(shape: Shape? = Forms.rect(w * Forms.EMU, h * Forms.EMU), fill: Fill = paint(c, w, h), line: Line? = line(c), words: Words? = null, grid: Grid? = null, raw: String? = null, video: String = "", sound: String = "", glow: Glow? = glow(c)) = Item(id, p[0], p[1], w, h, p[4], c["style:mirror"].orEmpty().contains("horizontal"), c["style:mirror"].orEmpty().contains("vertical"), shape, fill, line, glow, words, grid = grid, raw = raw, video = video, sound = sound, go = go)
            n.kid("table")?.let { t -> return base(null, Fill.None, null, grid = table(t, w, h), glow = null) }
            n.kid("text-box")?.let { t -> return base(words = words(t, c, style(n), id, kind, false)) }
            n.kid("plugin")?.let { m -> val s = source(m["xlink:href"]) ?: return null; val pic = n.all("image").firstNotNullOfOrNull { source(it["xlink:href"]) }?.let { Fill.Photo(it) } ?: Fill.None; val end = s.substringAfterLast('.').lowercase(); return if (end in setOf("mp3", "m4a", "ogg", "wav", "aac", "flac", "opus") || m["draw:mime-type"].orEmpty().startsWith("audio")) base(fill = pic, line = null, sound = s) else base(fill = pic, line = null, video = s) }
            n.kid("object")?.let { o -> val dir = o["xlink:href"].orEmpty().removePrefix("./").trimEnd('/'); val x = o.kid("document") ?: o.kid("math") ?: pack.xml("$dir/content.xml", true)
                val drawn = x?.let { r -> r.deep("chart")?.takeIf { it.name == "chart" && r.name != "math" }?.let { runCatching { Charts(Paints(Theme(null), Paints.MAP) { null }, "Calibri").draw(OdfChart(r).office(), w, h) }.getOrNull() } }
                if (!drawn.isNullOrEmpty()) return base(null, Fill.None, null, raw = drawn, glow = null)
                x?.let { it.takeIf { m -> m.name == "math" } ?: it.deep("math") }?.let { m -> val t = plain(m.kid("semantics")?.kids?.firstOrNull { it.name != "annotation" } ?: m); if (t.isNotEmpty() && n.all("image").all { source(it["xlink:href"]) == null }) return base(line = null, words = Words(listOf(Para(listOf(Bit(t.replace("\n", " "), (h * 0.5).coerceIn(12.0, 40.0), "Cambria", italic = true)), "center")), DoubleArray(4), "middle", fit = "shrink")) }
            }
            val pic = n.all("image").firstNotNullOfOrNull { source(it["xlink:href"]) } ?: return if (n.kid("image") != null) { if (n.all("image").any { pack.has(it["xlink:href"].orEmpty().removePrefix("./")) }) lost = true; null } else base()
            val clip = Regex("rect\\(([^)]*)\\)").find(c["fo:clip"].orEmpty())?.groupValues?.get(1)?.split(Regex("[ ,]+"))?.map { len(it) ?: 0.0 }; val full = if (clip != null && clip.any { it != 0.0 }) natural(pic) else null
            val crop = if (clip != null && clip.size == 4 && full != null) doubleArrayOf(clip[3] / full.first, clip[0] / full.second, clip[1] / full.first, clip[2] / full.second).takeIf { it[0] + it[2] < 0.98 && it[1] + it[3] < 0.98 } else null
            return base(fill = Fill.Photo(pic, crop, percent(c["draw:image-opacity"]) ?: 1.0))
        }

        // ---- Texto ----

        fun words(box: Node, c: Chain, shape: List<Node>, id: String, kind: String, drawn: Boolean): Words {
            val paras = ArrayList<Para>(); val counts = IntArray(12); val foot = usual["graphic"]
            val outline = if (kind == "outline") shape.lastOrNull { Regex("outline\\d$").containsMatchIn(it["style:name"].orEmpty()) || it["style:family"] == "presentation" && it["style:name"].orEmpty().dropLast(1).endsWith("outline") }?.get("style:name")?.dropLast(1) else null
            fun level(n: Int): List<Node> = if (outline != null && n > 1) shape.filter { !it["style:name"].orEmpty().dropLast(1).endsWith("outline") } + shelf.find("presentation", outline + n.coerceAtMost(9)) else shape
            fun walk(l: List<Node>, deep: Int, list: String?, item: Node?, bare: Boolean) {
                var lead = item != null
                for (k in l) when (k.name) {
                    "p", "h" -> { if (paras.size < 2_000) paras += para(k, id, paras.size, deep, list, lead && !bare, item, level(maxOf(1, deep)) + listOfNotNull(foot), counts); lead = false }
                    "list" -> { val name = k["text:style-name"] ?: list; for (i in k.kids) if (i.name == "list-item") walk(i.kids, deep + 1, name, i, false) else if (i.name == "list-header") walk(i.kids, deep + 1, name, i, true) }
                    "section", "text-box" -> walk(k.kids, deep, list, null, false)
                }
            }
            walk(box.kids, 0, null, null, false)
            val pad = doubleArrayOf(len(c["fo:padding-left"] ?: c["fo:padding"]) ?: 9.45, len(c["fo:padding-top"] ?: c["fo:padding"]) ?: 4.72, len(c["fo:padding-right"] ?: c["fo:padding"]) ?: 9.45, len(c["fo:padding-bottom"] ?: c["fo:padding"]) ?: 4.72)
            val wrap = if (drawn) c["fo:wrap-option"] != "no-wrap" && !c.on("draw:auto-grow-width") else !c.on("draw:auto-grow-width"); val cols = c.props.firstNotNullOfOrNull { it.kid("columns") }
            return Words(paras, pad, when (c["draw:textarea-vertical-align"]) { "middle" -> "middle"; "bottom" -> "bottom"; else -> "top" }, !wrap && c["draw:textarea-horizontal-align"] == "center", wrap, if (Chain(shape, "paragraph-properties")["style:writing-mode"].orEmpty().startsWith("tb")) "vert" else "", (cols?.int("fo:column-count") ?: 1).coerceIn(1, 9), len(cols?.get("fo:column-gap")) ?: 0.0, if (c.on("style:shrink-to-fit") || c["draw:fit-to-size"] == "shrink-to-fit") "shrink" else "")
        }

        private fun para(p: Node, id: String, at: Int, deep: Int, list: String?, bullet: Boolean, item: Node?, shape: List<Node>, counts: IntArray): Para {
            val style = shelf.find("paragraph", p["text:style-name"]) + shape; val pp = Chain(style, "paragraph-properties"); val tp = style.mapNotNull { it.kid("text-properties") }
            for (k in listOf("xml:id", "text:id")) p[k]?.let { ids[it] = "${id}p$at" }
            val bits = ArrayList<Bit>(); val own = size(tp); var gap = true
            fun add(s: String, l: List<Node>, go: String) { if (s.isNotEmpty()) bits += bit(s, l, go) }
            fun run(x: Any, l: List<Node>, go: String) { when (x) {
                is String -> { val b = StringBuilder(); for (ch in x) if (ch == ' ' || ch == '\n' || ch == '\t' || ch == '\r') { if (!gap) b.append(' '); gap = true } else { b.append(ch); gap = false }; add(b.toString(), l, go) }
                is Node -> when (x.name) {
                    "span" -> { val s = shelf.find("text", x["text:style-name"]).mapNotNull { it.kid("text-properties") } + l; x.flow?.forEach { run(it, s, go) } }
                    "a" -> { val to = goes(x["xlink:href"]); val s = listOf(LINK) + l; x.flow?.forEach { run(it, s, to) } }
                    "s" -> { add("\u00A0".repeat((x.int("text:c") ?: 1).coerceIn(1, 200) - 1) + " ", l, go); gap = false }
                    "tab" -> { add("\t", l, go); gap = false }
                    "line-break" -> { add("\n", l, go); gap = true }
                    "page-number" -> { add("${every.indexOf(page) + 1}", l, go); gap = false }
                    "page-count" -> { add("$count", l, go); gap = false }
                    "date", "time" -> { add(plain(x), l, go); gap = false }
                    "footer", "header", "date-time" -> { add(foot(x.name), l, go); gap = false }
                    "annotation", "annotation-end", "note", "bookmark", "bookmark-start", "bookmark-end", "soft-page-break" -> Unit
                    else -> x.flow?.forEach { run(it, l, go) }
                }
            } }
            p.flow?.forEach { run(it, tp, "") }
            // Uma linha vazia no fim, que o LibreOffice não mostra.
            while (bits.isNotEmpty() && bits.last().text.isBlank() && bits.last().text != "\n" && bits.last().text != "\t") bits.removeAt(bits.lastIndex)
            val level = if (deep > 0) level(list, deep, style) else null; val lp = level?.kid("list-level-properties"); val label = lp?.kid("list-level-label-alignment")
            var left = len(pp["fo:margin-left"]) ?: 0.0; var first = len(pp["fo:text-indent"]) ?: 0.0
            if (level != null) if (label != null) { left += len(label["fo:margin-left"]) ?: 0.0; first += len(label["fo:text-indent"]) ?: 0.0 } else { val room = len(lp?.get("text:min-label-width")) ?: 0.0; left += (len(lp?.get("text:space-before")) ?: 0.0) + room; first -= room }
            val dot = if (deep == 0) { counts.fill(0); null } else { for (k in deep until counts.size) if (k > deep) counts[k] = 0; if (bullet && level != null && pp["text:enable-numbering"] != "false" && bits.isNotEmpty()) dot(level, deep, item, counts, bits, own) else null }
            val tall = pp["fo:line-height"]; val lines = if (tall == null || tall == "normal") len(pp["style:line-height-at-least"])?.let { if (it > own * 1.2) -it else 1.0 } ?: 1.0 else if (tall.endsWith("%")) percent(tall) ?: 1.0 else -(len(tall) ?: own)
            val side = when (pp["fo:text-align"]) { "center" -> "center"; "end", "right" -> "right"; "justify" -> "justify"; else -> "left" }; val rtl = pp["style:writing-mode"] == "rl-tb"
            return Para(bits, if (rtl && side == "left") "right" else side, left, if (dot == null && level != null && !bullet) maxOf(first, 0.0) else first, len(pp["fo:margin-right"]) ?: 0.0, len(pp["fo:margin-top"]) ?: 0.0, len(pp["fo:margin-bottom"]) ?: 0.0, lines, dot, rtl, own)
        }

        private fun level(name: String?, deep: Int, style: List<Node>): Node? {
            fun of(l: Node?) = l?.kids?.firstOrNull { it.name.startsWith("list-level-style") && it.int("text:level") == deep }
            of(shelf.list(name))?.let { return it }; for (s in style) { of(s["style:list-style-name"]?.let(shelf::list))?.let { return it }; of(s.kid("graphic-properties")?.kid("list-style"))?.let { return it } }; return null
        }
        private fun dot(level: Node, deep: Int, item: Node?, counts: IntArray, bits: List<Bit>, own: Double): Dot? {
            val k = deep.coerceAtMost(counts.lastIndex); val tp = level.kid("text-properties"); val near = bits.firstOrNull { it.text.isNotBlank() } ?: return null; val rate = percent(tp?.get("fo:font-size") ?: level["text:bullet-relative-size"]) ?: 1.0
            val tone = if (tp?.get("style:use-window-font-color") == "true") near.tone else Paints.hex(tp?.get("fo:color")) ?: near.tone; val font = tp?.get("fo:font-family")?.trim('\'', '"') ?: tp?.get("style:font-name")?.let { faces[it] ?: it } ?: ""; val size = (near.size.takeIf { it > 0 } ?: own) * rate
            return when (level.name) {
                "list-level-style-bullet" -> { val c = level["text:bullet-char"].orEmpty(); if (c.isEmpty()) null else Dot(Marks.of(c, font), tone, size, if (font.contains("symbol", true) || font.contains("dings", true)) "" else font) }
                "list-level-style-image" -> source(level["xlink:href"])?.let { Dot("", tone, size, "", it) }
                else -> { val form = level["style:num-format"].orEmpty(); counts[k] = item?.int("text:start-value") ?: if (counts[k] == 0) level.int("text:start-value") ?: 1 else counts[k] + 1; if (form.isEmpty()) return null
                    val from = (deep - (level.int("text:display-levels") ?: 1) + 1).coerceAtLeast(1); val s = (from..k).joinToString(".") { Marks.number(counts[it].coerceAtLeast(1), when (form) { "a" -> "alphaLcPlain"; "A" -> "alphaUcPlain"; "i" -> "romanLcPlain"; "I" -> "romanUcPlain"; else -> "arabicPlain" }) }
                    Dot(level["style:num-prefix"].orEmpty() + s + level["style:num-suffix"].orEmpty(), tone, size, font.ifEmpty { near.font }) }
            }
        }

        private fun size(l: List<Node>): Double { var k = 1.0; for (t in l) { val v = t["fo:font-size"] ?: continue; if (v.endsWith("%")) k *= percent(v) ?: 1.0 else return (len(v) ?: 24.0) * k }; return 24.0 * k }
        private fun bit(s: String, l: List<Node>, go: String): Bit {
            fun q(k: String): String? { for (t in l) t[k]?.let { return it }; return null }
            var tone: Tone? = null; for (t in l) { if (t["style:use-window-font-color"] == "true") break; val c = Paints.hex(t["fo:color"]) ?: continue; val a = percent(t["loext:opacity"]) ?: 1.0; tone = if (a < 1 && a > 0) Tone(c.r, c.g, c.b, a) else c; break }
            val shift = q("style:text-position").orEmpty().trim().split(' '); val up = when (shift[0]) { "", "0%" -> 0; "super" -> 33; "sub" -> -14; else -> ((percent(shift[0]) ?: 0.0) * 100).toInt() }
            val bold = q("fo:font-weight").let { it == "bold" || (it?.toIntOrNull() ?: 400) >= 600 }; val font = q("style:font-name")?.let { faces[it] ?: it }; val named = l.firstNotNullOfOrNull { t -> t["style:font-name"]?.let { faces[it] ?: it } ?: t["fo:font-family"]?.trim('\'', '"') } ?: font.orEmpty()
            return Bit(s, size(l), named.substringBefore(';').trim('\'', '"', ' '), bold, q("fo:font-style").let { it == "italic" || it == "oblique" }, q("style:text-underline-style").let { it != null && it != "none" }, (q("style:text-line-through-style") ?: "none") != "none" || (q("style:text-line-through-type") ?: "none") != "none", tone, Paints.hex(q("fo:background-color")), len(q("fo:letter-spacing")) ?: 0.0, up, if (q("fo:text-transform") == "uppercase") "all" else if (q("fo:font-variant") == "small-caps") "small" else "", go)
        }
        private fun foot(kind: String): String { val use = page["presentation:use-$kind-name"] ?: return ""; return body.kids.firstOrNull { it.name == "$kind-decl" && it["presentation:name"] == use }?.let { d -> if (d["presentation:source"] == "current-date") java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT, Html.locale).format(java.util.Date()) else plain(d) }.orEmpty() }

        // ---- Tabela ----

        private fun table(t: Node, w: Double, h: Double): Grid {
            fun many(n: Node, k: String) = (n.int(k) ?: 1).coerceIn(1, 200)
                 fun rows(n: Node): List<Node> = n.kids.flatMap { if (it.name == "table-row") List(many(it, "table:number-rows-repeated")) { _ -> it } else if (it.name in setOf("table-header-rows", "table-rows", "table-row-group")) rows(it) else emptyList() }
            fun cols(n: Node): List<Node> = n.kids.flatMap { if (it.name == "table-column") List(many(it, "table:number-columns-repeated")) { _ -> it } else if (it.name in setOf("table-header-columns", "table-columns", "table-column-group")) cols(it) else emptyList() }
            val cs = cols(t).take(60); val rs = rows(t).take(200); var wide = DoubleArray(cs.size) { len(Chain(shelf.find("table-column", cs[it]["table:style-name"]), "table-column-properties")["style:column-width"]) ?: 0.0 }
            if (wide.any { it <= 0 } || wide.isEmpty()) wide = DoubleArray(maxOf(1, cs.size)) { w / maxOf(1, cs.size) }; val sum = wide.sum(); if (sum > 0 && abs(sum - w) > w * 0.02) for (i in wide.indices) wide[i] *= w / sum
            val high = DoubleArray(rs.size) { len(Chain(shelf.find("table-row", rs[it]["table:style-name"]), "table-row-properties").let { c -> c["style:row-height"] ?: c["style:min-row-height"] }) ?: (h / rs.size) }
            val model = looks?.kid("styles")?.all("table-template").orEmpty().firstOrNull { it["table:name"] == t["table:template-name"] || it["text:style-name"] == t["table:template-name"] }; fun use(k: String) = t["table:use-$k-styles"] == "true"
            fun role(r: Int, c: Int): String? { if (model == null) return null; val order = listOfNotNull(if (r == 0 && use("first-row")) "first-row" else null, if (r == rs.lastIndex && use("last-row")) "last-row" else null, if (c == 0 && use("first-column")) "first-column" else null, if (c == wide.lastIndex && use("last-column")) "last-column" else null, if (use("banding-rows")) (if (r % 2 == (if (use("first-row")) 1 else 0)) "odd-rows" else "even-rows") else null, if (use("banding-columns")) (if (c % 2 == 0) "odd-columns" else "even-columns") else null, "body"); return order.firstNotNullOfOrNull { k -> model.kid(k)?.let { it["table:style-name"] ?: it["text:style-name"] } } }
            val cells = rs.mapIndexed { r, row -> var c = 0; row.kids.filter { it.name == "table-cell" || it.name == "covered-table-cell" }.flatMap { x -> List(many(x, "table:number-columns-repeated")) { x } }.take(60).map { x ->
                val col = c++; if (x.name == "covered-table-cell") return@map Cell(null, Fill.None, arrayOfNulls(4), hidden = true)
                val chain = shelf.find("table-cell", x["table:style-name"] ?: row["table:default-cell-style-name"] ?: cs.getOrNull(col)?.get("table:default-cell-style-name")) + shelf.find("table-cell", role(r, col)) + listOfNotNull(usual["table-cell"]); val g = Chain(chain, "graphic-properties"); val b = Chain(chain, "paragraph-properties"); val tcp = Chain(chain, "table-cell-properties")
                val back = paint(g, 0.0, 0.0).takeIf { it !is Fill.None } ?: (tcp["fo:background-color"] ?: g["fo:background-color"])?.let(Paints::hex)?.let { Fill.Flat(it) } ?: Fill.None
                val edges = Array(4) { k -> val side = listOf("left", "top", "right", "bottom")[k]; (b["fo:border-$side"] ?: b["fo:border"] ?: tcp["fo:border-$side"] ?: tcp["fo:border"])?.let(::border) }
                Cell(words(x, g, chain, "", "", true), back, edges, many(x, "table:number-columns-spanned"), many(x, "table:number-rows-spanned"))
            } }
            return Grid(wide, high, cells)
        }
        private fun border(s: String): Line? { if (s == "none" || s.isBlank()) return null; val p = s.split(' '); val w = len(p.firstOrNull { it.first().isDigit() || it.first() == '.' }) ?: 1.0; return if ("none" in p || "hidden" in p || w <= 0) null else Line(maxOf(w, 1.0), Paints.hex(p.lastOrNull { it.startsWith("#") }) ?: Tone.BLACK, if ("dashed" in p) "dash" else if ("dotted" in p) "dot" else "") }

        // ---- Ligações entre os slides ----

        private fun goes(href: String?): String { val to = href.orEmpty(); if (!to.startsWith("#")) return ""; val name = java.net.URLDecoder.decode(to.drop(1).replace("+", "%2B"), "UTF-8").removePrefix("Slide ").trim(); val i = pages.indexOfFirst { it["draw:name"] == name || it["xml:id"] == name || it["draw:id"] == name }; return if (i >= 0) "$i" else name.toIntOrNull()?.takeIf { it in 1..count }?.let { "${it - 1}" }.orEmpty() }
        private fun click(n: Node): String { val e = n.kid("event-listeners")?.all("event-listener").orEmpty().firstOrNull { it["script:event-name"].orEmpty().endsWith("click") } ?: return ""; return when (e["presentation:action"]) { "next-page" -> "${(index + 1).coerceAtMost(count - 1)}"; "previous-page" -> "${(index - 1).coerceAtLeast(0)}"; "first-page" -> "0"; "last-page" -> "${count - 1}"; "show" -> goes(e["xlink:href"]); else -> "" } }
    }

    // ---- Animações ----

    /** Os passos do slide. O LibreOffice guarda cada um dentro de caixas que dizem quando ele começa: no clique, junto ou depois do anterior. */
    private fun steps(page: Node, ids: Map<String, String>): List<List<Move>> {
        val root = page.all("par").firstOrNull { it["presentation:node-type"] == "timing-root" } ?: page.kid("par") ?: return emptyList(); val main = root.kids.firstOrNull { it["presentation:node-type"] == "main-sequence" } ?: return emptyList()
        val out = ArrayList<ArrayList<Move>>(); var end = 0
        fun walk(n: Node) {
            val kind = n["presentation:node-type"]
            if (kind == "on-click" || kind == "with-previous" || kind == "after-previous") {
                if (kind == "on-click" || out.isEmpty()) { if (kind != "on-click") out += ArrayList<Move>(); out += ArrayList<Move>(); end = 0 }
                effect(n, ids, if (kind == "after-previous") end else 0)?.let { m -> out.last() += m; end = maxOf(end, m.wait + m.time) }; return
            }
            n.kids.forEach(::walk)
        }
        main.kids.forEach(::walk)
        return if (out.firstOrNull()?.isEmpty() == true) listOf(out[0]) + out.drop(1).filter { it.isNotEmpty() } else out.filter { it.isNotEmpty() }
    }
    private fun effect(n: Node, ids: Map<String, String>, after: Int): Move? {
        val set = n.preset(); val kind = n["presentation:preset-class"]; val all = ArrayList<Node>(); fun dig(x: Node) { x.kids.forEach { all += it; dig(it) } }; dig(n)
        val target = ids[all.firstNotNullOfOrNull { it["smil:targetElement"] } ?: return null] ?: return null; val wait = after + time(n["smil:begin"]); val long = all.maxOfOrNull { time(it["smil:begin"]) + time(it["smil:dur"]) } ?: 0
        if (kind == "media-call") return Move(target, false, "play", "", wait, 0); if (kind != "entrance" && kind != "exit") return null
        val sub = n["presentation:preset-sub-type"].orEmpty(); val way = when { "left" in sub -> "l"; "right" in sub -> "r"; "top" in sub -> "u"; else -> "d" }
        val fx = when { "appear" in set || "disappear" in set -> "cut"; "fly" in set || "crawl" in set || "peek" in set -> "fly"; "wipe" in set || "blinds" in set || "split" in set || "strips" in set -> "wipe"; "zoom" in set || "grow" in set || "expand" in set || "stretch" in set -> "zoom"; "rise" in set || "ascend" in set || "descend" in set || "float" in set || "swish" in set -> "rise"; else -> "fade" }
        return Move(target, kind == "exit", fx, if (fx == "wipe" && way == "d" && sub.isEmpty()) "l" else way, wait, if (fx == "cut") 0 else long.coerceIn(150, 4_000))
    }
    private fun Node.preset() = this["presentation:preset-id"].orEmpty().lowercase()
    private fun time(s: String?): Int { val v = s.orEmpty(); return ((v.removeSuffix("ms").removeSuffix("s").toDoubleOrNull() ?: 0.0) * if (v.endsWith("ms")) 1 else 1_000).toInt().coerceIn(0, 60_000) }

    private fun change(c: Chain): Pair<String, Int> {
        val kind = c["smil:type"].orEmpty(); val old = c["presentation:transition-style"].orEmpty(); if (kind.isEmpty() && (old.isEmpty() || old == "none")) return "" to 0
        val time = c["presentation:transition-duration"]?.let { Regex("([0-9.]+)S").find(it)?.groupValues?.get(1)?.toDoubleOrNull()?.times(1_000)?.toInt() } ?: when (c["presentation:transition-speed"]) { "slow" -> 1_100; "fast" -> 450; else -> 750 }
        val sub = c["smil:subtype"].orEmpty().lowercase(); val back = c["smil:direction"] == "reverse"; val from = when { "left" in sub -> "r"; "right" in sub -> "l"; "top" in sub -> "d"; "bottom" in sub -> "u"; else -> "" }
        fun turned(w: String) = if (!back) w else when (w) { "l" -> "r"; "r" -> "l"; "u" -> "d"; else -> "u" }
        return when { "push" in kind.lowercase() || kind == "slideWipe" -> "push-${from.ifEmpty { "l" }}"; kind == "barWipe" -> "wipe-${turned(if ("top" in sub) "d" else "r")}"; kind == "barnDoorWipe" || kind == "irisWipe" -> "split"; kind == "zoom" || kind == "ellipseWipe" -> "zoom"; "fade" in old.lowercase() || kind == "fade" -> "fade"; else -> "fade" } to time.coerceIn(200, 3_000)
    }

    private companion object {
        val ART = setOf("gradient", "fill-image", "hatch", "stroke-dash", "marker", "opacity")
        val FEET = setOf("footer", "page-number", "date-time", "header")
        val LINK = Node("text-properties", mapOf("style:text-underline-style" to "solid"))
        /** Uma medida com unidade, em pontos de tela. */
        fun len(s: String?): Double? {
            val v = s?.trim() ?: return null; var i = 0; while (i < v.length && (v[i].isDigit() || v[i] == '.' || v[i] == '-' || v[i] == '+')) i++; val x = v.substring(0, i).toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
            return x * when (v.substring(i).trim()) { "cm" -> 96 / 2.54; "mm" -> 96 / 25.4; "in", "inch" -> 96.0; "pt" -> 96 / 72.0; "pc" -> 16.0; "px", "" -> 1.0; else -> return null }
        }
        fun percent(s: String?): Double? = s?.trim()?.takeIf { it.endsWith("%") }?.dropLast(1)?.trim()?.toDoubleOrNull()?.div(100)
    }
}

/** O tamanho de uma imagem, lido só do começo dela. */
internal object Picture {
    fun size(i: java.io.InputStream): Pair<Double, Double>? {
        val d = java.io.DataInputStream(i.buffered()); val a = d.readUnsignedShort()
        if (a == 0x8950) { d.skipBytes(14); val w = d.readInt(); val h = d.readInt(); d.skipBytes(9); var dpi = 96.0; repeat(12) { val n = d.readInt(); val t = d.readInt(); if (t == 0x70485973) { val x = d.readInt(); d.readInt(); if (d.readByte().toInt() == 1 && x > 0) dpi = x * 0.0254; return w * 96 / dpi to h * 96 / dpi }; if (t == 0x49444154 || n < 0) return w.toDouble() to h.toDouble(); d.skipFully(n + 4) }; return w * 96 / dpi to h * 96 / dpi }
        if (a == 0xFFD8) { var dpi = 96.0; while (true) { var m = d.readUnsignedShort(); while (m == 0xFFFF) m = 0xFF00 or d.readUnsignedByte(); val n = d.readUnsignedShort() - 2; if (m == 0xFFE0 && n >= 12) { d.skipFully(5); d.skipFully(2); val u = d.readUnsignedByte(); val x = d.readUnsignedShort(); d.readUnsignedShort(); if (u == 1 && x > 1) dpi = x.toDouble() else if (u == 2 && x > 1) dpi = x * 2.54; d.skipFully(n - 12) } else if (m in 0xFFC0..0xFFCF && m != 0xFFC4 && m != 0xFFC8 && m != 0xFFCC) { d.readByte(); val h = d.readUnsignedShort(); val w = d.readUnsignedShort(); return w * 96 / dpi to h * 96 / dpi } else if (m == 0xFFDA || m and 0xFF00 != 0xFF00) return null else d.skipFully(n) } }
        return null
    }
    private fun java.io.DataInputStream.skipFully(n: Int) { var k = n; while (k > 0) { val s = skipBytes(k); if (s <= 0) throw java.io.EOFException(); k -= s } }
}
