package com.fglauncher.app.slides.office

import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Uma apresentação do PowerPoint (.pptx, .ppsx, .potx e as com macros, que aqui são ignoradas). Lê o próprio arquivo, sem
 * internet e sem outro programa. O que tem: textos, imagens, formas, cores, tabelas, gráficos simples, SmartArt, vídeo, as
 * entradas e saídas animadas mais comuns e as anotações do orador.
 */
class Pptx(file: File, private val forms: Forms) : Deck {
    private val pack = Pack(file)
    private val main = pack.ofType("", "officeDocument") ?: "ppt/presentation.xml"
    private val pres = pack.xml(main) ?: throw IllegalStateException("sem apresentação")
    private val size = pres.kid("sldSz")
    override val wide = (size?.num("cx") ?: 12_192_000.0) / Forms.EMU
    override val high = (size?.num("cy") ?: 6_858_000.0) / Forms.EMU
    /** Os slides que a pessoa escondeu no PowerPoint também ficam de fora aqui. */
    private val parts: List<String> = run { val rels = pack.rels(main); val all = pres.kid("sldIdLst")?.all("sldId").orEmpty().mapNotNull { rels[it.rel("id")]?.target }.filter(pack::has); all.filter { !hidden(it) }.ifEmpty { all } }
    private val places = pres.kid("sldIdLst")?.all("sldId").orEmpty().mapNotNull { pack.rels(main)[it.rel("id")]?.target }
    private val first = pres.int("firstSlideNum") ?: 1
    private val usual = pres.kid("defaultTextStyle")
    private val tableLooks by lazy { pack.xml(pack.ofType(main, "tableStyles") ?: "ppt/tableStyles.xml")?.all("tblStyle").orEmpty().associateBy { it["styleId"].orEmpty() } }
    override val count get() = parts.size
    init { check(parts.isNotEmpty()) { "sem slides" } }

    private fun hidden(part: String): Boolean { val head = pack.open(part)?.use { i -> val b = ByteArray(4_096); var n = 0; while (n < b.size) { val r = i.read(b, n, b.size - n); if (r < 0) break; n += r }; String(b, 0, n) }.orEmpty(); val at = head.indexOf(":sld ").takeIf { it >= 0 } ?: return false; return Regex("""\bshow="(0|false)"""").containsMatchIn(head.substring(at, (head.indexOf('>', at).takeIf { it > 0 } ?: head.length))) }

    override val fonts: List<Face> by lazy {
        val rels = pack.rels(main)
        pres.kid("embeddedFontLst")?.all("embeddedFont").orEmpty().flatMap { f -> val name = f.kid("font")?.get("typeface").orEmpty(); listOf("regular", "bold", "italic", "boldItalic").mapNotNull { k -> f.kid(k)?.rel("id")?.let { rels[it]?.target }?.takeIf(pack::has)?.let { Face(name, it, k.startsWith("bold"), k.endsWith("talic")) } } }.filter { it.name.isNotEmpty() }
    }

    override fun file(path: String) = pack.open(path)
    override fun size(path: String) = pack.size(path)
    override fun close() = pack.close()

    // ---- Mestres, layouts e temas: lidos uma vez ----

    private class Sheet(val part: String, val root: Node?) { val tree = root?.at("cSld", "spTree"); fun holders() = tree?.every("ph").orEmpty() }
    private val sheets = ConcurrentHashMap<String, Sheet>(); private val themes = ConcurrentHashMap<String, Theme>()
    private fun sheet(part: String?) = part?.let { sheets.getOrPut(it) { Sheet(it, pack.xml(it)) } }
    private fun theme(part: String?) = themes.getOrPut(part.orEmpty()) { Theme(part?.let { pack.xml(it) }) }

    private val sizes = ConcurrentHashMap<String, Pair<Double, Double>>()
    private fun measure(path: String): Pair<Double, Double>? = sizes[path] ?: runCatching { pack.open(path)?.use { Picture.size(it) } }.getOrNull()?.also { sizes[path] = it }
    private fun image(part: String): (String) -> String? = { id -> pack.rels(part)[id]?.takeIf { !it.outside }?.target?.takeIf { t -> drawable(t).also { if (!it) lost = true } } }
    @Volatile override var lost = false; private set
    /** O Android não desenha os formatos de imagem do Windows antigo. */
    private fun drawable(t: String) = t.substringAfterLast('.').lowercase() !in setOf("emf", "wmf", "tif", "tiff", "wdp", "pict") && pack.has(t)

    private fun mapping(master: Node?, over: Node?): Map<String, String> { val base = Paints.MAP + master?.kid("clrMap")?.attrs.orEmpty(); return base + over?.at("clrMapOvr", "overrideClrMapping")?.attrs.orEmpty() }

    /** Tudo o que uma folha precisa saber para desenhar o que está nela. */
    private inner class Page(val part: String, val index: Int, val layout: Sheet?, val master: Sheet?, val theme: Theme, val map: Map<String, String>, /** A que se está desenhando: o slide, o layout ou o mestre. */ val here: String) {
        val paints = Paints(theme, map, null, ::measure, image(here)); val texts = Texts(paints, image(here), first + places.indexOf(part).coerceAtLeast(0), ::goes)
        fun at(p: String) = Page(part, index, layout, master, theme, map, p)
        /** Uma ligação para outro slide desta mesma apresentação. As de fora não abrem no meio de uma apresentação. */
        fun goes(id: String): String { val r = pack.rels(here)[id] ?: return ""; return if (r.outside) "" else parts.indexOf(r.target).takeIf { it >= 0 }?.toString().orEmpty() }
    }

    private val made = object : LinkedHashMap<Int, Slide>(8, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<Int, Slide>) = size > 5 }
    override fun slide(i: Int): Slide = synchronized(made) { made.getOrPut(i) { build(i) } }

    private val names = ConcurrentHashMap<Int, String>()
    override fun title(i: Int): String = names.getOrPut(i) { synchronized(made) { made[i] }?.title ?: pack.xml(parts[i])?.let(::name).orEmpty() }
    private fun name(root: Node): String {
        val shapes = root.at("cSld", "spTree")?.every("sp").orEmpty(); fun text(s: Node?) = s?.kid("txBody")?.all("p").orEmpty().joinToString(" ") { p -> p.every("t").joinToString("") { it.text } }.trim()
        return (text(shapes.firstOrNull { it.deep("ph")?.get("type") in setOf("title", "ctrTitle") }).ifEmpty { shapes.map { text(it) }.firstOrNull { it.length > 2 }.orEmpty() }).replace(Regex("\\s+"), " ").take(120)
    }

    private fun build(i: Int): Slide {
        val part = parts[i]; val root = pack.xml(part) ?: return Slide(Fill.Flat(Tone.WHITE), emptyList(), emptyList(), "", 0, "", "")
        val layout = sheet(pack.ofType(part, "slideLayout")); val master = sheet(layout?.let { pack.ofType(it.part, "slideMaster") }); val theme = theme(master?.let { pack.ofType(it.part, "theme") })
        val over = if (root.at("clrMapOvr", "overrideClrMapping") != null) root else layout?.root; val page = Page(part, i, layout, master, theme, mapping(master?.root, over), part)
        val back = listOf(root to part, layout?.root to layout?.part, master?.root to master?.part).firstNotNullOfOrNull { (r, p) -> r?.at("cSld", "bg")?.let { background(it, page.at(p!!)) } } ?: Fill.Flat(page.paints.of(Node("schemeClr", mapOf("val" to "bg1"))) ?: Tone.WHITE)
        val items = ArrayList<Item>(); val own = root.flag("showMasterSp") != false
        if (own && layout?.root?.flag("showMasterSp") != false) master?.let { m -> items += sheetItems(m, page.at(m.part)) }
        if (own) layout?.let { l -> items += sheetItems(l, page.at(l.part)) }
        root.at("cSld", "spTree")?.let { items += draw(it.kids, page, null) }
        val (kind, time) = change(root)
        return Slide(back, items, steps(root), kind, time, name(root).also { names[i] = it }, notes(part), (back.main ?: Tone.WHITE).let { it.r * 0.299 + it.g * 0.587 + it.b * 0.114 < 110 })
    }

    private fun sheetItems(s: Sheet, page: Page) = draw(s.tree?.kids.orEmpty().filter { it.deep("ph") == null || it.name == "grpSp" }, page, null)

    private fun background(bg: Node, page: Page): Fill? {
        bg.kid("bgPr")?.let { return page.paints.fill(it) ?: Fill.None }
        val r = bg.kid("bgRef") ?: return null; val p = page.paints.with(page.paints.tone(r)); val f = page.theme.fill(r.int("idx") ?: 0) ?: return p.tone(r)?.let { Fill.Flat(it) }
        return inTheme(page, p).fillOf(f)
    }
    /** As imagens de um estilo do tema moram ao lado do tema, e não do slide. */
    private fun inTheme(page: Page, p: Paints): Paints { val t = page.master?.let { pack.ofType(it.part, "theme") } ?: return p; return Paints(p.theme, p.map, p.tone(OWN), ::measure, image(t)) }

    private fun notes(part: String): String = pack.ofType(part, "notesSlide")?.let { pack.xml(it) }?.at("cSld", "spTree")?.every("sp").orEmpty().firstOrNull { it.deep("ph")?.get("type") == "body" }?.kid("txBody")?.all("p").orEmpty().joinToString("\n") { p -> p.kids.joinToString("") { k -> if (k.name == "br") "\n" else if (k.name == "r" || k.name == "fld") k.kid("t")?.text.orEmpty() else "" } }.trim().take(8_000)

    // ---- As peças ----

    /** De onde se está para o lugar no slide: um grupo pode esticar e deslocar o que tem dentro. */
    private class Frame(val ox: Double, val oy: Double, val kx: Double, val ky: Double, val dx: Double, val dy: Double, val fill: Fill?, val mirror: Boolean = false, val wide: Double = 0.0)
    private class Box(val x: Double, val y: Double, val w: Double, val h: Double, val turn: Double, val flipX: Boolean, val flipY: Boolean) { val ew get() = w * Forms.EMU; val eh get() = h * Forms.EMU }

    private fun box(x: Node?, f: Frame?): Box? {
        val off = x?.kid("off") ?: return null; val ext = x.kid("ext") ?: return null; val turn = (x.num("rot") ?: 0.0) / 60_000
        var l = off.num("x") ?: 0.0; var t = off.num("y") ?: 0.0; var w = ext.num("cx") ?: 0.0; var h = ext.num("cy") ?: 0.0; var flip = x.flag("flipH") == true; var a = turn
        if (f != null) {
            // De lado, a largura da peça segue a altura do grupo.
            val side = ((turn % 180 + 180) % 180) in 45.0..135.0; val cx = f.dx + (l + w / 2 - f.ox) * f.kx; val cy = f.dy + (t + h / 2 - f.oy) * f.ky; w *= if (side) f.ky else f.kx; h *= if (side) f.kx else f.ky; l = cx - w / 2; t = cy - h / 2
            if (f.mirror) { l = f.wide - l - w; flip = !flip; a = -a }
        }
        return Box(l / Forms.EMU, t / Forms.EMU, w / Forms.EMU, h / Forms.EMU, a, flip, x.flag("flipV") == true)
    }

    private fun draw(kids: List<Node>, page: Page, frame: Frame?): List<Item> = kids.mapNotNull { k -> runCatching { when (k.name) {
        "sp", "cxnSp" -> shape(k, page, frame)
        "pic" -> picture(k, page, frame)
        "grpSp" -> group(k, page, frame)
        "graphicFrame" -> framed(k, page, frame)
        // Duas versões da mesma peça: a que só o PowerPoint novo entende e a que qualquer programa entende.
        "AlternateContent" -> (k.kid("Fallback")?.takeIf { it.kids.isNotEmpty() } ?: k.kid("Choice"))?.let { a -> val l = draw(a.kids, page, frame); if (l.size == 1) l[0] else if (l.isEmpty()) null else Item("", 0.0, 0.0, wide, high, kids = l) }
        else -> null
    } }.getOrNull() }

    private fun Node.known() = kids.firstOrNull { it.name.startsWith("nv") }
    private fun Node.id() = known()?.kid("cNvPr")?.get("id").orEmpty()
    private fun Node.unseen() = known()?.kid("cNvPr")?.flag("hidden") == true

    private fun group(g: Node, page: Page, f: Frame?): Item? {
        if (g.unseen()) return null
        val x = g.at("grpSpPr", "xfrm"); val fill = page.paints.fill(g.kid("grpSpPr")).let { if (it == null && g.at("grpSpPr", "grpFill") != null) f?.fill else it } ?: f?.fill
        val b = box(x, f) ?: return Item(g.id(), 0.0, 0.0, wide, high, kids = draw(g.kids, page, f)); val co = x?.kid("chOff"); val ce = x?.kid("chExt")
        val cw = (ce?.num("cx") ?: b.ew).let { if (it == 0.0) 1.0 else it }; val ch = (ce?.num("cy") ?: b.eh).let { if (it == 0.0) 1.0 else it }
        return Item(g.id(), b.x, b.y, b.w, b.h, b.turn, kids = draw(g.kids, page, Frame(co?.num("x") ?: 0.0, co?.num("y") ?: 0.0, b.ew / cw, b.eh / ch, 0.0, 0.0, fill, b.flipX, b.ew)))
    }

    private fun holder(n: Node?, type: String, idx: String?, sheet: Sheet?, byType: Boolean): Node? {
        if (n == null || sheet == null) return null
        val all = sheet.tree?.kids.orEmpty().filter { it.name == "sp" || it.name == "pic" }.mapNotNull { s -> s.deep("ph")?.let { s to it } }
        if (!byType && idx != null) all.firstOrNull { it.second["idx"] == idx }?.let { return it.first }
        val kinds = when (type) { "ctrTitle", "title" -> listOf("title", "ctrTitle"); "subTitle" -> listOf("subTitle", "body"); "dt", "ftr", "sldNum" -> listOf(type); else -> if (byType) listOf(type, "body", "obj") else listOf(type) }
        for (t in kinds) all.firstOrNull { (it.second["type"] ?: "obj") == t }?.let { return it.first }
        return null
    }

    private fun shape(s: Node, page: Page, frame: Frame?): Item? {
        if (s.unseen()) return null
        val ph = s.known()?.deep("ph"); val type = ph?.get("type") ?: "obj"
        val l = if (ph != null && page.here == page.part) holder(ph, type, ph["idx"], page.layout, false) else null
        val m = if (ph != null) holder(ph, (l?.deep("ph")?.get("type") ?: type).let { if (it == "obj" && type != "obj") type else it }, null, page.master, true) else null
        val chain = listOf(s, l, m); val pr = s.kid("spPr"); val b = chain.firstNotNullOfOrNull { box(it?.at("spPr", "xfrm"), frame) } ?: return null
        val style = s.kid("style"); val paints = page.paints
        fun ref(k: String) = style?.kid(k)
             fun tinted(k: String) = ref(k)?.let { r -> inTheme(page, paints.with(paints.tone(r))) }
        var fill = chain.firstNotNullOfOrNull { paints.fill(it?.kid("spPr")) }
        if (fill == null && pr?.kid("grpFill") != null) fill = frame?.fill
        if (fill == null) ref("fillRef")?.int("idx")?.takeIf { it > 0 }?.let { i -> page.theme.fill(i)?.let { fill = tinted("fillRef")?.fillOf(it) } }
        val base = ref("lnRef")?.int("idx")?.takeIf { it > 0 }?.let(page.theme::line); val lined = chain.firstNotNullOfOrNull { it?.at("spPr", "ln") }
        val line = if (lined != null || base != null) (if (base != null) (tinted("lnRef") ?: paints) else paints).line(lined, base) else null
        val effect = pr?.kid("effectLst") ?: ref("effectRef")?.int("idx")?.takeIf { it > 0 }?.let(page.theme::effect)
        val geo = chain.firstNotNullOfOrNull { c -> c?.kid("spPr")?.kids?.firstOrNull { it.name == "prstGeom" || it.name == "custGeom" } }
        val form = geometry(geo, b)
        val tx = s.kid("txBody"); val words = tx?.takeIf { it.kids.any { p -> p.name == "p" && p.kids.any { r -> r.name in TEXTUAL } } }?.let { words(it, chain, page, type, ph != null, ref("fontRef")?.let { r -> paints.tone(r) }) }
        val go = s.known()?.kid("cNvPr")?.kid("hlinkClick")?.rel("id")?.let(page::goes).orEmpty()
        // Uma caixa vazia do layout ("Clique para adicionar") não aparece numa apresentação.
        if (ph != null && words == null && (fill == null || fill is Fill.None) && line == null) return null
        return Item(s.id(), b.x, b.y, b.w, b.h, b.turn, b.flipX, b.flipY, form, fill ?: Fill.None, line, (tinted("effectRef") ?: paints).glow(effect), words, go = go)
    }

    private fun words(tx: Node, chain: List<Node?>, page: Page, type: String, held: Boolean, ref: Tone?): Words {
        val styles = page.master?.root?.kid("txStyles"); val general = if (!held) null else when (type) { "title", "ctrTitle" -> styles?.kid("titleStyle"); "dt", "ftr", "sldNum" -> styles?.kid("otherStyle"); else -> styles?.kid("bodyStyle") }
        val lists = listOf(tx.kid("lstStyle")) + chain.drop(1).map { it?.at("txBody", "lstStyle") } + general + if (held) emptyList() else listOf(usual, styles?.kid("otherStyle"))
        return page.texts.read(tx, lists, listOf(tx.kid("bodyPr")) + chain.drop(1).map { it?.at("txBody", "bodyPr") }, ref)
    }

    private fun geometry(g: Node?, b: Box): Shape = when (g?.name) {
        "custGeom" -> forms.custom(g, b.ew, b.eh)
        "prstGeom" -> forms.preset(g["prst"] ?: "rect", g.kid("avLst")?.all("gd").orEmpty().map { it["name"].orEmpty() to it["fmla"].orEmpty() }, b.ew, b.eh)
        else -> Forms.rect(b.ew, b.eh)
    }

    private fun picture(p: Node, page: Page, frame: Frame?): Item? {
        if (p.unseen()) return null
        val ph = p.known()?.deep("ph"); val l = ph?.let { holder(it, it["type"] ?: "pic", it["idx"], page.layout, false) }; val pr = p.kid("spPr"); val b = box(pr?.kid("xfrm"), frame) ?: box(l?.at("spPr", "xfrm"), frame) ?: return null
        val rels = pack.rels(page.here); val nv = p.known()?.kid("nvPr"); val media = nv?.deep("media")?.rel("embed")?.let { rels[it] } ?: nv?.kids?.firstOrNull { it.name == "videoFile" || it.name == "audioFile" }?.rel("link")?.let { rels[it] }
        val clip = media?.takeIf { !it.outside && pack.has(it.target) }?.target.orEmpty(); val heard = nv?.kid("audioFile") != null
        val photo = p.kid("blipFill")?.let(page.paints::photo) ?: Fill.None
        return Item(p.id(), b.x, b.y, b.w, b.h, b.turn, b.flipX, b.flipY, geometry(pr?.kids?.firstOrNull { it.name == "prstGeom" || it.name == "custGeom" }, b), photo, page.paints.line(pr?.kid("ln")), page.paints.glow(pr?.kid("effectLst")), video = if (heard) "" else clip, sound = if (heard) clip else "", go = p.known()?.kid("cNvPr")?.kid("hlinkClick")?.rel("id")?.let(page::goes).orEmpty())
    }

    private fun framed(g: Node, page: Page, frame: Frame?): Item? {
        if (g.unseen()) return null
        val ph = g.known()?.deep("ph"); val b = box(g.kid("xfrm"), frame) ?: ph?.let { box(holder(it, it["type"] ?: "obj", it["idx"], page.layout, false)?.at("spPr", "xfrm"), frame) } ?: return null; val data = g.at("graphic", "graphicData") ?: return null
        data.kid("tbl")?.let { t -> return Item(g.id(), b.x, b.y, b.w, b.h, grid = Tables(page.paints, page.texts, page.theme, tableLooks, usual).read(t)) }
        data.kid("chart")?.rel("id")?.let { id -> val part = pack.rels(page.here)[id]?.target ?: return null; val c = pack.xml(part) ?: return null; val own = pack.ofType(part, "themeOverride")?.let { Theme(it.let { p -> pack.xml(p) }?.let { o -> Node("theme", emptyMap()).apply { kids += Node("themeElements", emptyMap()).apply { kids += o.kids } } }) }?.takeIf { it.colors.isNotEmpty() }
            return Item(g.id(), b.x, b.y, b.w, b.h, raw = Charts(if (own != null) Paints(own, page.map) { null } else page.paints, page.theme.minor).draw(c, b.w, b.h)) }
        data.kid("relIds")?.rel("dm")?.let { dm -> val rels = pack.rels(page.here); val d = rels[dm]?.target?.let { pack.xml(it) }; val drawn = (d?.deep("dataModelExt")?.get("relId")?.let { rels[it] } ?: rels.values.singleOrNull { it.type == "diagramDrawing" })?.target; val tree = drawn?.let { pack.xml(it) }?.kid("spTree") ?: return listed(d, g, b, page)
            return Item(g.id(), b.x, b.y, b.w, b.h, kids = draw(tree.kids, page.at(drawn), Frame(0.0, 0.0, 1.0, 1.0, 0.0, 0.0, null))) }
        // Uma planilha ou uma equação de outro programa: o que se mostra é a foto que o PowerPoint guardou dela.
        return data.deep("pic")?.let { p -> picture(p, page, null)?.let { Item(g.id(), b.x, b.y, b.w, b.h, shape = Forms.rect(b.ew, b.eh), fill = it.fill) } }.also { if (it == null) lost = true }
    }

    /** Um SmartArt de um programa que não guardou o desenho: em vez de um buraco no slide, o texto dele em lista. */
    private fun listed(d: Node?, g: Node, b: Box, page: Page): Item? {
        val body = Node("txBody", emptyMap()); body.kids += Node("bodyPr", emptyMap()).apply { kids += Node("normAutofit", mapOf("fontScale" to "40000")) }
        for (pt in d?.kid("ptLst")?.all("pt").orEmpty()) if ((pt["type"] ?: "node") == "node" && body.kids.size < 80) body.kids += pt.kid("t")?.all("p").orEmpty().filter { p -> p.every("t").any { it.text.isNotBlank() } }
        return if (body.kids.size < 2) null else Item(g.id(), b.x, b.y, b.w, b.h, shape = Forms.rect(b.ew, b.eh), words = words(body, listOf(null), page, "body", true, null))
    }

    // ---- Transições e animações ----

    private fun change(root: Node): Pair<String, Int> {
        val t = root.kid("transition") ?: root.all("AlternateContent").firstNotNullOfOrNull { a -> a.kid("Choice")?.kid("transition") ?: a.kid("Fallback")?.kid("transition") } ?: return "" to 0
        val k = t.kids.firstOrNull { it.name !in setOf("extLst", "sndAc") } ?: return "" to 0; val ms = t.attrs.entries.firstOrNull { it.key.endsWith(":dur") }?.value?.toIntOrNull() ?: when (t["spd"]) { "slow" -> 900; "med" -> 650; else -> 450 }
        val way = when (k["dir"]) { "r" -> "r"; "u" -> "u"; "d" -> "d"; else -> "l" }
        return when (k.name) { "cut" -> ""; "push", "pan", "ferris", "gallery", "conveyor", "reveal", "pull", "cover" -> "push-$way"; "wipe", "strips", "comb", "blinds", "randomBar", "checker" -> "wipe-$way"; "zoom", "warp", "flythrough", "circle", "newsflash" -> "zoom"; "split", "doors", "window" -> "split"; "flip", "prism", "switch", "vortex" -> "flip-$way"; else -> "fade" } to ms.coerceIn(150, 2_000)
    }

    private fun steps(root: Node): List<List<Move>> {
        val main = root.kid("timing")?.every("cTn")?.firstOrNull { it["nodeType"] == "mainSeq" } ?: return emptyList(); val out = ArrayList<List<Move>>()
        fun wait(c: Node?) = c?.at("stCondLst")?.all("cond").orEmpty().firstNotNullOfOrNull { it["delay"]?.toIntOrNull() } ?: 0
        for (click in main.kid("childTnLst")?.all("par").orEmpty()) {
            val top = click.kid("cTn") ?: continue; val alone = top.kid("stCondLst")?.all("cond").orEmpty().any { it["evt"] == "onBegin" }; val moves = ArrayList<Move>()
            for (group in top.kid("childTnLst")?.all("par").orEmpty()) { val at = wait(group.kid("cTn")); for (e in group.at("cTn", "childTnLst")?.all("par").orEmpty()) {
                val c = e.kid("cTn") ?: continue; val kind = c["presetClass"]; val tgt = c.deep("spTgt") ?: continue; val id = tgt["spid"].orEmpty()
                if (kind == "mediacall") { if (c.deep("cmd")?.get("cmd").orEmpty().startsWith("play")) moves += Move(id, false, "play", "", at + wait(c), 0); continue }
                if (kind != "entr" && kind != "exit") continue
                val r = tgt.at("txEl", "pRg"); val from = r?.int("st"); val to = r?.int("end") ?: from; val ids = if (from != null && to != null) (from..minOf(to, from + 60)).map { "${id}p$it" } else listOf(id)
                val time = c.every("cTn").mapNotNull { it["dur"]?.toIntOrNull() }.filter { it > 1 }.maxOrNull() ?: 0; val sub = c.int("presetSubtype") ?: 0; val way = when { sub and 1 != 0 -> "u"; sub and 4 != 0 -> "d"; sub and 2 != 0 -> "r"; else -> "l" }
                val fx = when (c.int("presetID")) { 1 -> "cut"; 2, 7, 12, 24 -> "fly"; 22, 3, 5, 14, 16, 18, 21, 6, 8, 4 -> "wipe"; 23, 53, 31, 17, 50, 55, 49 -> "zoom"; 37, 42, 47, 26, 28 -> "rise"; else -> "fade" }
                for (x in ids) moves += Move(x, kind == "exit", fx, way, (at + wait(c)).coerceIn(0, 20_000), time.coerceIn(0, 5_000))
            } }
            if (moves.isEmpty()) continue
            // O que começa sozinho ao abrir o slide vem antes de todos os toques, marcado com um passo vazio na frente.
            if (alone && out.isEmpty()) out.add(emptyList())
            out.add(moves)
        }
        return out
    }

    private companion object { val TEXTUAL = setOf("r", "fld", "AlternateContent", "m"); val OWN = Node("own", emptyMap()).apply { kids += Node("schemeClr", mapOf("val" to "phClr")) } }
}
