package com.fglauncher.app

import com.fglauncher.app.slides.office.Deck
import com.fglauncher.app.slides.office.Forms
import com.fglauncher.app.slides.office.Html
import com.fglauncher.app.slides.office.Node
import com.fglauncher.app.slides.office.Odp
import com.fglauncher.app.slides.office.Pack
import com.fglauncher.app.slides.office.Pptx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** O leitor de PowerPoint e de LibreOffice: o que ele tira de um .pptx e de um .odp, e o que faz com um arquivo de má-fé. */
class SlidesTest {
    private val forms = Forms { File("src/main/assets/slides/formas.txt").readText() }
    private fun raw(n: String) = File("src/test/resources/slides/$n")
    private fun open(f: File): Deck = if (f.name.endsWith(".odp")) Odp(f, forms) else Pptx(f, forms)
    private fun <T> deck(n: String, f: (Deck) -> T): T = open(raw(n)).use(f)
    /** O slide como a página o recebe, já sem as barras com que ele viaja. */
    private fun html(d: Deck, i: Int) = Regex("\\\\(u([0-9a-f]{4})|.)").replace(Html(d, i).json()) { m -> if (m.groupValues[2].isNotEmpty()) m.groupValues[2].toInt(16).toChar().toString() else m.groupValues[1] }
    private val aula = listOf("Gestão pública no Tocantins", "O ciclo do orçamento", "Execução por área (R$ milhões)", "Receita e despesa", "Linhas, área e barras", "Antes e depois da LRF")

    @Test fun os_dois_formatos_contam_a_mesma_aula() { for (n in listOf("aula.pptx", "aula.odp")) deck(n) { d ->
        assertEquals(n, 8, d.count); assertEquals(n, 16 / 9.0, d.wide / d.high, 0.01); val t = (0 until d.count).map(d::title); assertTrue("$n: $t", t.containsAll(aula)); assertEquals(n, "Lembrar de explicar a diferença entre PPA e LOA.\nPerguntar quem já leu uma LOA.", d.slide(1).notes)
    } }

    @Test fun cada_slide_vira_uma_pagina_sem_sobras() { for (n in listOf("aula.pptx", "aula.odp", "passos.pptx", "passos.odp")) deck(n) { d -> for (i in 0 until d.count) {
        val h = html(d, i); assertTrue("$n ${i + 1}: ${d.slide(i).items.size}", d.slide(i).items.isNotEmpty()); assertTrue("$n ${i + 1}", h.length > 200)
        // Um cálculo que não fechou apareceria assim, e a peça sumiria da tela.
        for (bad in listOf("NaN", "Infinity", ":null", "=null", "<script", "javascript:", "http://", "https://")) assertFalse("$n ${i + 1} tem $bad", bad in h.replace("http://www.w3.org", ""))
    } } }

    @Test fun tabelas_graficos_e_imagens_chegam_a_pagina() { for (n in listOf("aula.pptx", "aula.odp")) deck(n) { d -> val all = (0 until d.count).joinToString("") { html(d, it) }
        assertTrue(n, "<table" in all); assertTrue(n, "1.820" in all && "4.957" in all); assertTrue("$n: os gráficos são desenhos com texto", "Educa" in all && "<svg" in all); assertTrue(n, "m/" in all)
        val pics = Regex("m/([^\"')]+)").findAll(all).map { java.net.URLDecoder.decode(it.groupValues[1], "UTF-8") }.toSet(); assertTrue(n, pics.isNotEmpty()); for (p in pics) assertNotNull("$n: $p está no arquivo", d.file(p)?.use { it.read() })
    } }

    @Test fun os_passos_animados_vem_na_ordem_do_autor() { for (n in listOf("passos.pptx", "passos.odp")) deck(n) { d ->
        val a = d.slide(0).steps; assertEquals("$n: um item por clique", listOf(1, 1, 1), a.map { it.size }); assertEquals(n, 3, a.flatten().map { it.target }.toSet().size); assertTrue(n, a.flatten().none { it.out })
        val b = d.slide(1).steps; assertEquals("$n: o primeiro grupo entra sozinho", 0, b[0].size); assertEquals(n, listOf(0, 1, 2, 1), b.map { it.size }); assertEquals("$n: a estrela vem depois do quadrado", listOf(0, 500), b[2].map { it.wait }); assertTrue("$n: o último sai", b[3].single().out)
        assertTrue("$n: ${d.slide(1).change}", d.slide(1).change.startsWith("push")); assertTrue(n, d.slide(2).change.startsWith("wipe")); assertEquals(n, "fade", d.slide(3).change); assertEquals(n, "Agradecer à turma e abrir para perguntas.", d.slide(3).notes)
    } }

    // ---- Arquivos de má-fé ou quebrados ----

    /** O mesmo arquivo com uma parte trocada. */
    private fun mended(from: String, part: String, extra: Map<String, String> = emptyMap(), change: (String) -> String): File {
        val f = File.createTempFile("slides", raw(from).name.substringAfterLast('.').let { ".$it" }).apply { deleteOnExit() }
        ZipFile(raw(from)).use { z -> ZipOutputStream(f.outputStream()).use { o -> for (e in z.entries()) { o.putNextEntry(ZipEntry(e.name)); val b = z.getInputStream(e).readBytes(); o.write(if (e.name == part) change(String(b)).toByteArray() else b); o.closeEntry() }; for ((k, v) in extra) { o.putNextEntry(ZipEntry(k)); o.write(v.toByteArray()); o.closeEntry() } } }; return f
    }
    @Test fun codigo_escrito_num_slide_continua_sendo_texto() {
        open(mended("passos.pptx", "ppt/slides/slide1.xml") { it.replace("Primeiro ponto", "&lt;img src=x onerror=alert(1)&gt;&quot;&apos;") }).use { d -> val h = html(d, 0); assertFalse(h, "<img src=x" in h); assertTrue("&lt;img src=x" in h) }
        open(mended("passos.odp", "content.xml") { it.replace("Primeiro ponto", "&lt;script&gt;alert(1)&lt;/script&gt;") }).use { d -> val h = html(d, 0); assertFalse("<script" in h); assertTrue("&lt;script&gt;" in h) }
        // Nem pelos nomes de letra, de cor e de peça, que vão parar no estilo da página.
        open(mended("passos.pptx", "ppt/slides/slide1.xml") { it.replace("<a:rPr", "<a:rPr lang=\"pt-BR\"").replace("lang=\"pt-BR\" lang", "lang").replace("</a:rPr>", "<a:latin typeface=\"x&quot;;}&lt;/style&gt;&lt;svg onload=alert(1)&gt;\"/></a:rPr>") }).use { d -> val h = html(d, 0); assertFalse(h, "<svg onload" in h || "</style>" in h) }
    }
    @Test fun smartart_sem_desenho_guardado_vira_lista() {
        val ns = "xmlns:dgm=\"http://schemas.openxmlformats.org/drawingml/2006/diagram\" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\""; fun point(id: Int, s: String) = "<dgm:pt modelId=\"$id\"><dgm:t><a:bodyPr/><a:p><a:r><a:t>$s</a:t></a:r></a:p></dgm:t></dgm:pt>"
        val data = mapOf("ppt/diagrams/data1.xml" to "<dgm:dataModel $ns><dgm:ptLst><dgm:pt modelId=\"0\" type=\"doc\"/>${point(1, "Planejar")}${point(2, "Executar")}<dgm:pt modelId=\"9\" type=\"sibTrans\"><dgm:t><a:p><a:r><a:t>seta</a:t></a:r></a:p></dgm:t></dgm:pt></dgm:ptLst></dgm:dataModel>")
        val f = mended("passos.pptx", "ppt/slides/slide1.xml", data) { it.replace("</p:spTree>", "<p:graphicFrame><p:nvGraphicFramePr><p:cNvPr id=\"77\" name=\"D\"/><p:cNvGraphicFramePr/><p:nvPr/></p:nvGraphicFramePr><p:xfrm><a:off x=\"900000\" y=\"900000\"/><a:ext cx=\"5000000\" cy=\"3000000\"/></p:xfrm><a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/diagram\"><dgm:relIds $ns r:dm=\"rId77\"/></a:graphicData></a:graphic></p:graphicFrame></p:spTree>") }
        val g = File.createTempFile("smart", ".pptx").apply { deleteOnExit() }; ZipFile(f).use { z -> ZipOutputStream(g.outputStream()).use { o -> for (e in z.entries()) { o.putNextEntry(ZipEntry(e.name)); val b = z.getInputStream(e).readBytes(); o.write(if (e.name == "ppt/slides/_rels/slide1.xml.rels") String(b).replace("</Relationships>", "<Relationship Id=\"rId77\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/diagramData\" Target=\"../diagrams/data1.xml\"/></Relationships>").toByteArray() else b); o.closeEntry() } } }
        open(g).use { d -> val h = html(d, 0); assertTrue(h, "Planejar" in h && "Executar" in h); assertFalse("seta" in h) }
    }
    @Test fun nada_fora_do_arquivo_e_pedido() {
        open(mended("aula.pptx", "ppt/slides/_rels/slide4.xml.rels") { it.replace(Regex("Target=\"\\.\\./media/[^\"]+\""), "Target=\"http://192.168.0.1/ligar\" TargetMode=\"External\"") }).use { d -> assertFalse("192.168" in html(d, 3)) }
        // Uma figura de um tipo que a TV não desenha não some calada: o leitor sabe que ela existe e avisa.
        open(mended("aula.pptx", "ppt/slides/_rels/slide4.xml.rels", mapOf("ppt/media/figura.emf" to "x")) { it.replace(Regex("Target=\"\\.\\./media/[^\"]+\""), "Target=\"../media/figura.emf\"") }).use { d -> html(d, 1); assertFalse(d.lost); html(d, 3); assertTrue(d.lost) }
        assertEquals("ppt/media/a.png", Pack.join("ppt/slides", "../media/a.png")); assertEquals("etc/passwd", Pack.join("ppt/slides", "../../../../etc/passwd")); deck("aula.pptx") { assertNull(it.file("../../etc/passwd")); assertNull(it.file("/etc/passwd")) }
    }
    @Test fun bomba_de_texto_nao_estoura_a_memoria() {
        val b = "<!DOCTYPE a [<!ENTITY x \"${"lol".repeat(100)}\">${(1..8).joinToString("") { "<!ENTITY x$it \"${"&x${if (it == 1) "" else it - 1};".repeat(10)}\">" }}]><a>&x8;</a>"; assertTrue(runCatching { Node.read(b.byteInputStream()) }.isFailure)
        assertTrue("fundo demais", runCatching { Node.read("<a>".repeat(5_000).byteInputStream()) }.isFailure)
    }
    @Test fun arquivo_cortado_ou_trocado_da_erro_e_nao_trava() {
        val whole = raw("aula.pptx").readBytes(); for (part in listOf(0.2, 0.6, 0.95)) { val f = File.createTempFile("cortado", ".pptx").apply { deleteOnExit(); writeBytes(whole.copyOf((whole.size * part).toInt())) }; assertTrue(runCatching { open(f).use { it.slide(0) } }.isFailure) }
        val zip = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> z.putNextEntry(ZipEntry("foto.jpg")); z.write(1); z.closeEntry() } }.toByteArray(); for (e in listOf(".pptx", ".odp")) { val f = File.createTempFile("zip", e).apply { deleteOnExit(); writeBytes(zip) }; assertTrue(runCatching { open(f).use { it.slide(0) } }.isFailure) }
        // Um slide estragado não derruba os outros.
        open(mended("aula.pptx", "ppt/slides/slide3.xml") { it.take(900) }).use { d -> assertEquals(8, d.count); html(d, 2); assertTrue(html(d, 3).length > 500) }
    }
}
