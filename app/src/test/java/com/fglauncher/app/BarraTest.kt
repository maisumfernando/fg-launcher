package com.fglauncher.app

import com.fglauncher.app.core.Bar
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Store
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A barra do alto: o que cabe, o que se troca e o que fica quando algo sai. */
class BarraTest {
    private val room = 864f

    @Test fun `a barra de fabrica fica do tamanho de sempre`() {
        assertEquals(Bar.Fit(42f, 9f, 8), Bar.fit(8, room, 150f))
        // Com o topo baixo e o relógio ao lado, também.
        assertEquals(42f, Bar.fit(7, 510f, 110f).side)
    }

    @Test fun `o nome mais comprido sempre cabe inteiro`() {
        for (r in listOf(400f, 510f, 700f, room)) for (name in listOf(40f, 130f, 210f, 260f)) for (n in 1..30) {
            val f = Bar.fit(n, r, name)
            assertTrue("$n botões, nome $name em $r: $f", f.seen * f.side + (f.seen - 1) * f.gap + Bar.AIR + name <= r)
            assertTrue(f.seen in 1..n)
            if (Bar.fits(n, r, name)) assertEquals(Bar.Fit(42f, 9f, n), f)
            assertTrue(Bar.left(f.seen, r, f) >= name)
        }
    }

    @Test fun `o limite de botoes`() {
        val most = (1..40).last { Bar.fits(it, room, 150f) }
        assertEquals(13, most)
        assertFalse(Bar.fits(most + 1, room, 150f))
        // Um nome mais comprido diminui o limite.
        assertTrue((1..40).last { Bar.fits(it, room, 260f) } < most)
    }

    @Test fun `entrar, trocar e sair`() {
        val bar = Config.defaultBar
        assertEquals("tool:calc", Bar.plus(bar, "tool:calc").first())
        assertEquals(bar, Bar.plus(bar, "search"))
        assertEquals(listOf("playing", "net", "ambient", "phone", "panel", "settings"), Bar.swap(bar, "search", "net"))
        assertEquals("trocar por um que já está na barra só muda os dois de lugar", listOf("playing", "settings", "ambient", "phone", "panel", "search"), Bar.swap(bar, "search", "settings"))
        assertEquals("ambient", Bar.next(bar, "search"))
        assertEquals("panel", Bar.next(bar, "settings"))
        assertNull(Bar.next(listOf("search"), "search"))
    }

    @Test fun `quem vem da 1_6 recebe a barra de fabrica, e a arrumada volta igual`() {
        assertEquals(Config.defaultBar, Store.parse("""{"onboarded":true,"favorites":["a.b"]}""")!!.bar)
        assertEquals(listOf("net", "settings"), Store.parse("""{"onboarded":true,"bar":["net","settings"]}""")!!.bar)
        assertEquals(emptyList<String>(), Store.parse("""{"onboarded":true,"bar":[]}""")!!.bar)
    }
}
