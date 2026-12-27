package com.fglauncher.app

import com.fglauncher.app.slides.Decks
import com.fglauncher.app.slides.HtmlShow
import com.fglauncher.app.slides.Sample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/** A apresentação que vem com o launcher acompanha a versão, fala os idiomas dele e não pede nada de fora. */
class SampleTest {
    private val page = File("src/main/assets/${Sample.ASSET}").readText()

    /** Regra do Fernando: toda versão nova leva a amostra atualizada. Este é o freio de quem esquecer. */
    @Test fun a_amostra_e_desta_versao() = assertTrue("A amostra é de outra versão. Atualize os slides com as novidades e rode python3 tools/amostra/montar.py: o passo a passo está em docs-dev/apresentacao-de-amostra.md", "data-versao=\"${BuildConfig.VERSION_NAME}\"" in page.take(300))

    @Test fun em_todos_os_idiomas_do_launcher() {
        val said = Regex("id=\"textos\">(.*?)</script>", RegexOption.DOT_MATCHES_ALL).find(page)!!.groupValues[1]
        for (f in File("src/main/assets/i18n").listFiles()!!.filter { it.extension == "json" }) assertTrue(f.name, "\"${f.nameWithoutExtension}\":" in said)
    }
    @Test fun sem_nada_de_fora() { val out = Regex("https?://[^\"' )<]+").findAll(page).map { it.value }.filter { "www.w3.org" !in it }.toList(); assertEquals(emptyList<String>(), out) }
    @Test fun tem_cara_de_apresentacao() { assertTrue(Decks.deckLike(page.byteInputStream())); assertTrue(page.split("data-slide=").size > 10) }
    @Test fun o_ajudante_entra_no_lugar() { val b = page.toByteArray().copyOf(64 * 1_024); val h = HtmlShow.read(b, b.size, "<script>1</script>".toByteArray()); assertEquals("utf-8", h.charset); assertEquals(page.indexOf("<head>") + 6, h.cut) }

    @Test fun veste_o_idioma_e_a_tv() {
        fun dress(tag: String, weak: Boolean) = ByteArrayOutputStream().also { Sample.dress(ByteArrayInputStream(page.toByteArray()), it, tag, weak) }.toByteArray().toString(Charsets.UTF_8)
        val a = dress("ja-JP", true); assertTrue(a.take(200), "lang=\"ja-JP\"" in a.take(200) && "data-leve=\"1\"" in a.take(200)); assertEquals("o resto passa como está", page.substringAfter("<head>"), a.substringAfter("<head>"))
        val b = dress("pt-BR", false); assertTrue("data-leve=\"0\"" in b.take(200)); assertFalse("auto" in b.substringBefore("<head>"))
    }
}
