package com.fglauncher.app

import com.fglauncher.app.slides.DeckKind
import com.fglauncher.app.slides.Decks
import com.fglauncher.app.slides.HtmlShow
import com.fglauncher.app.slides.OfficeShow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File

/** O que o launcher reconhece como apresentação e como ele prepara uma página HTML sem mexer no que o autor escreveu. */
class DecksTest {
    private fun raw(n: String) = File("src/test/resources/slides/$n")

    // ---- O que é o quê ----

    @Test fun pelo_nome() {
        assertEquals(DeckKind.HTML, Decks.kindOf("Aula 3.HTML")); assertEquals(DeckKind.HTML, Decks.kindOf("a.htm")); assertEquals(DeckKind.PDF, Decks.kindOf("a.pdf")); for (e in listOf("pptx", "PPSX", "potx", "odp")) assertEquals(e, DeckKind.OFFICE, Decks.kindOf("a.$e")); assertEquals(DeckKind.OLD, Decks.kindOf("velha.ppt")); assertNull(Decks.kindOf("a.docx")); assertNull(Decks.kindOf("html"))
    }
    @Test fun pelo_conteudo() {
        fun head(f: File) = f.inputStream().use { val b = ByteArray(4_096); b.copyOf(it.read(b)) }
        assertEquals(DeckKind.OFFICE, Decks.kindOf(head(raw("aula.pptx")), "documento")); assertEquals(DeckKind.OFFICE, Decks.kindOf(head(raw("aula.odp")), "aula.odp")); assertEquals("um zip qualquer não é apresentação", null, Decks.kindOf(head(raw("aula.pptx")), "fotos.html")); assertEquals(DeckKind.HTML, Decks.kindOf(head(raw("aula.html")), "sem nome"))
        val ole = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 1, 2); assertEquals(DeckKind.OLD, Decks.kindOf(ole, "a.ppt")); assertEquals("um .pptx com senha não é um PowerPoint antigo", DeckKind.OFFICE, Decks.kindOf(ole, "a.pptx")); assertEquals(DeckKind.PDF, Decks.kindOf("%PDF-1.7".toByteArray(), "x")); assertNull(Decks.kindOf("uma lista de compras".toByteArray(), "x"))
    }
    @Test fun com_senha() {
        val f = File.createTempFile("trancado", ".pptx").apply { deleteOnExit(); writeBytes(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte()) + ByteArray(600)) }; assertTrue(OfficeShow.locked(f)); for (n in listOf("aula.pptx", "aula.odp")) assertFalse(n, OfficeShow.locked(raw(n)))
    }
    @Test fun pdf_com_cara_de_slides() {
        assertTrue(Decks.slideLike(FloatArray(12) { 16 / 9f })); assertTrue(Decks.slideLike(FloatArray(5) { 4 / 3f })); assertTrue(Decks.slideLike(FloatArray(5) { 1.6f })); assertFalse("folha A4 deitada", Decks.slideLike(FloatArray(5) { 1.4142f })); assertFalse("folha em pé", Decks.slideLike(FloatArray(5) { 0.707f })); assertFalse("uma folha só", Decks.slideLike(FloatArray(1) { 16 / 9f })); assertFalse("formas misturadas", Decks.slideLike(floatArrayOf(16 / 9f, 16 / 9f, 0.707f)))
    }
    @Test fun pagina_salva_nao_entra_na_lista() {
        assertTrue(Decks.deckLike(raw("aula.html"))); assertTrue(Decks.deckLike(raw("video.html"))); assertFalse(Decks.deckLike("<!doctype html><html><body><h1>Receita</h1><section><p>Bata os ovos.</p></section><section><p>Asse.</p></section></body></html>".byteInputStream())); assertFalse(Decks.deckLike(ByteArrayInputStream(ByteArray(200_000) { 'a'.code.toByte() })))
        assertTrue("reveal.js", Decks.deckLike(("<div class=\"reveal\"><div class=\"slides\">" + "<section><h2>x</h2></section>".repeat(3) + "</div></div><script>Reveal.initialize({})</script>").byteInputStream()))
    }

    // ---- A página HTML ----

    private val js = "<script>1</script>".toByteArray()
    private fun page(s: String, set: java.nio.charset.Charset = Charsets.UTF_8) = s.toByteArray(set).let { HtmlShow.read(it, it.size, js) }
    @Test fun o_ajudante_entra_no_comeco_sem_mudar_as_regras_da_pagina() {
        val a = "<!DOCTYPE html><html lang=pt><head data-x=\"1\"><title>é</title>"; assertEquals(a.indexOf("<title"), page(a).cut); val b = "<!-- <head> de mentira --><!doctype html><p>oi"; assertEquals(b.indexOf("<p>"), page(b).cut); assertEquals(0, page("<p>sem nada").cut); val c = "<html><body>oi"; assertEquals(c.indexOf("<body"), page(c).cut); assertFalse("<header> não é <head>", page("<header>a</header>").cut > 0)
    }
    @Test fun a_letra_acentuada_sobrevive() {
        assertEquals("utf-8", page("<html><head><title>Orçamento</title>").charset); assertEquals("windows-1252", page("<html><head><title>Orçamento público</title><p>mais texto", Charsets.ISO_8859_1).charset); assertEquals("iso-8859-1", page("<html><head><meta charset=\"ISO-8859-1\">", Charsets.ISO_8859_1).charset); assertEquals("utf-16le", HtmlShow.read(byteArrayOf(-1, -2, 60, 0), 4, js).charset)
        assertEquals("var a='\\u00e7\\u00e3o'", HtmlShow.plain("var a='ção'"))
    }
    @Test fun a_pagina_nao_fala_com_os_aparelhos_da_casa() {
        for (h in listOf("fonts.googleapis.com", "cdn.jsdelivr.net", "exemplo.com.br")) assertTrue(h, HtmlShow.public(h))
        for (h in listOf("192.168.1.1", "10.0.0.2", "127.0.0.1", "localhost", "roteador", "tv.local", "nas.lan", "2130706433", "0x7f000001", "0x7f.1", "[::1]", "::1", "192.168.0.1.nip.io", "a.localhost", "router.home", "x.invalid", "127.1.")) assertFalse(h, HtmlShow.public(h))
    }
}
