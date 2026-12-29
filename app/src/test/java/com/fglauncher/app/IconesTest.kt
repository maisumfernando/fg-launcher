package com.fglauncher.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class IconesTest {
    /**
     * Depois de fechar um traço, o desenho conta o "m" seguinte a partir do começo dele, e o Android, a partir do último ponto. Até a 1.7, pedaços de 54 ícones
     * saíam fora do lugar: o volume com um risco, os vídeos tortos e o celular pintado por dentro.
     */
    @Test fun `nenhum icone depende de onde o traco anterior parou`() {
        val lines = File("src/main/java/com/fglauncher/app/ui/kit/Icons.kt").readLines().map { it.trim() }.filter { it.startsWith("\"M") }
        assertTrue("os ícones estão aí: ${lines.size}", lines.size > 300)
        assertEquals(emptyList<String>(), lines.filter { Regex("[Zz]\\s*m").containsMatchIn(it) }.map { it.take(60) })
    }
}
