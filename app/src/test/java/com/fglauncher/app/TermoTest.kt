package com.fglauncher.app

import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.Terms
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** O termo de uso do launcher é o da página, palavra por palavra, em todos os idiomas. Quem muda um muda o outro. */
class TermoTest {
    private fun texts(dir: String): Map<String, Map<String, String>> = File(dir).listFiles()!!.filter { it.extension == "json" }.associate { f ->
        f.nameWithoutExtension to (Json.parseToJsonElement(f.readText()) as JsonObject).mapNotNull { (k, v) -> (v as? JsonPrimitive)?.content?.let { k to it } }.toMap()
    }
    private fun Map<String, Map<String, String>>.say(l: I18n.Language, key: String): String = this[l.tag]?.get(key) ?: l.base?.let { this[it]?.get(key) } ?: key
    private val app = texts("src/main/assets/i18n"); private val site = texts("../tools/site/textos")
    private val page = File("../docs/termo.html").readText()

    @Test fun `os itens sao os da pagina`() {
        val items = Regex("<li>(.*?)</li>", RegexOption.DOT_MATCHES_ALL).findAll(page).map { it.groupValues[1].replace(Regex("\\s+"), " ").trim() }.toList()
        assertEquals(items, Terms.clauses); assertEquals(9, items.size)
        assertTrue(Terms.title in page && Terms.translated in page)
    }

    @Test fun `cada idioma diz o mesmo que a pagina`() {
        val on = I18n.languages.filter { it.tag == "pt-BR" || it.tag in app }; assertTrue(on.size >= 19)
        for (l in on) for (k in Terms.clauses + Terms.title + Terms.translated + "Li e aceito") assertEquals("${l.tag}: ${k.take(40)}", site.say(l, k), app.say(l, k))
        // Fora do português, nenhum item ficou sem tradução.
        for (l in on.filter { !it.tag.startsWith("pt") }) for (k in Terms.clauses) assertFalse("${l.tag}: ${k.take(40)}", app.say(l, k) == k)
    }

    @Test fun `todo item tem nome e texto, em todos os idiomas`() {
        for (l in I18n.languages.filter { it.tag == "pt-BR" || it.tag in app }) for (k in Terms.clauses) {
            val (name, words) = Terms.parts(app.say(l, k)); assertTrue("${l.tag}: $name", name.length in 2..60 && words.length > 20 && '<' !in name + words && !name.endsWith(":") && !name.endsWith("："))
        }
        assertEquals("Riscos" to "o usuário…", Terms.parts("<b>Riscos:</b> o usuário…")); assertEquals("リスク" to "使用者は", Terms.parts("<b>リスク：</b>使用者は")); assertEquals("Risques" to "l'utilisateur", Terms.parts("<b>Risques :</b> l'utilisateur"))
    }

    /** Nas provas, o termo só aparece quando pedido. Nada que vá ao público pode ser compilado assim. */
    @Test fun `a versao publica sempre pede o termo`() {
        for (f in listOf("lancar.yml", "assinatura.yml", "publicar.yml")) File("../.github/workflows/$f").takeIf { it.exists() }?.let { assertFalse(f, "emulador" in it.readText().lowercase().lines().filter { l -> "gradlew" in l }.joinToString()) }
        assertTrue("\"BANCADA\", \"false\"" in File("build.gradle.kts").readText())
    }
}
