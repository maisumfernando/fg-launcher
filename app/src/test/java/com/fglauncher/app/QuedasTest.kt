package com.fglauncher.app

import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Store
import com.fglauncher.app.system.Falls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** O launcher que cai não perde o que a pessoa arrumou. */
class QuedasTest {
    @get:Rule val pasta = TemporaryFolder()
    private val dir get() = pasta.root
    private val agora = 1_798_500_000_000
    private val dela = Config(onboarded = true, theme = "cafe", favorites = listOf("a.b", "c.d"), bar = listOf("app:a.b", "settings"), names = mapOf("a.b" to "Meu"), cameraLive = true)
    private fun grava(c: Config) = File(dir, "config.json").writeText(Store.json.encodeToString(Config.serializer(), c))
    private fun le() = Store.parse(File(dir, "config.json").readText())!!
    private fun caiu(vararg f: Falls.Fall) = File(dir, "quedas").writeText(f.joinToString("\n"))
    private fun abrindo(antes: Long) = Falls.Fall(agora - antes, 4_000, true)

    @Test fun `quedas numa tela opcional nao mexem em nada`() {
        grava(dela); caiu(*Array(8) { Falls.Fall(agora - it * 1_000L, 4_000, false) })
        assertNull(Falls.before(dir, agora) { error("não se copia nada") }); assertEquals(dela, le()); assertNull(Falls.saved(dir))
    }

    @Test fun `tres quedas ao abrir deixam o launcher leve e guardam o resto`() {
        grava(dela); caiu(abrindo(9_000), abrindo(5_000)); assertNull("duas ainda não", Falls.before(dir, agora) { "x" })
        caiu(abrindo(9_000), abrindo(5_000), abrindo(1_000)); assertEquals(Falls.Mode.LIGHT, Falls.before(dir, agora) { "config-1-1890.json" })
        val c = le(); assertEquals(dela.favorites, c.favorites); assertEquals(dela.bar, c.bar); assertEquals(dela.names, c.names); assertTrue(c.onboarded); assertEquals(AmbientKind.PLAIN, c.ambient); assertFalse(c.cameraLive); assertEquals(0, c.glass)
        assertEquals(Falls.Saved("config-1-1890.json", Falls.Mode.LIGHT), Falls.saved(dir)); assertFalse("a conta recomeça", File(dir, "quedas").exists())
        // Nem leve ele abriu: aí sim, o de fábrica, sem perder a cópia do que a pessoa tinha.
        caiu(abrindo(9_000), abrindo(5_000), abrindo(1_000)); File(dir, "recuperado").setLastModified(agora - 60_000)
        assertEquals(Falls.Mode.FACTORY, Falls.before(dir, agora) { error("a cópia boa é a primeira") }); assertEquals(Falls.Saved("config-1-1890.json", Falls.Mode.FACTORY), Falls.saved(dir)); assertEquals(Config.defaultBar, le().bar); assertTrue(le().onboarded); assertEquals(dela.favorites, le().favorites)
        Falls.settled(dir); assertNull(Falls.saved(dir))
    }

    @Test fun `quedas antigas ou de outra versao nao contam`() {
        grava(dela); caiu(abrindo(400_000), abrindo(390_000), abrindo(1_000)); assertNull(Falls.before(dir, agora) { "x" })
        File(dir, "quedas").writeText("${agora - 3}\n${agora - 2}\n${agora - 1}"); assertNull("as linhas da 1.7 não dizem onde foi", Falls.before(dir, agora) { "x" }); assertEquals(dela, le())
    }

    @Test fun `uma configuracao ilegivel nao prende ninguem`() {
        File(dir, "config.json").writeText("{ torto"); caiu(abrindo(3), abrindo(2), abrindo(1)); assertEquals(Falls.Mode.FACTORY, Falls.before(dir, agora) { null }); assertNotNull(le()); assertNull("sem cópia, nada a oferecer", Falls.saved(dir))
    }

    @Test fun `o que a 1_7 deixou de lado volta a ser oferecido`() {
        File(dir, "config.falhou.json").writeText("{}"); File(dir, "recuperado").writeText("1"); Falls.rescue(dir) { "config-5-1790.json" }
        assertFalse(File(dir, "config.falhou.json").exists()); assertEquals(Falls.Saved("config-5-1790.json", Falls.Mode.FACTORY), Falls.saved(dir))
        File(dir, "recuperado").delete(); File(dir, "config.falhou.json").writeText("{}"); Falls.rescue(dir) { "config-6-1790.json" }; assertNull("sem ter perdido nada, só guarda", Falls.saved(dir))
    }
}
