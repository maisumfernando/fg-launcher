package com.fglauncher.app

import com.fglauncher.app.camera.Brands
import com.fglauncher.app.camera.Found
import com.fglauncher.app.camera.Guide
import com.fglauncher.app.camera.Guide.Stop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** O caminho do guia de câmera, para todas as marcas. */
class GuiaTest {
    @Test fun todaMarcaChegaAoTeste() = Brands.all.forEach { b ->
        val p = Guide.path(b); val stops = p.map { it.stop }
        assertEquals("${b.id} termina no teste", Stop.TEST, stops.last())
        assertEquals("${b.id} pergunta a senha uma vez", 1, stops.count { it == Stop.PASS })
        assertEquals("${b.id} escolhe a câmera uma vez", 1, stops.count { it == Stop.WHICH })
        assertTrue("${b.id} escolhe a câmera depois do que se faz no aplicativo dela", stops.lastIndexOf(Stop.APP) < stops.indexOf(Stop.WHICH))
        assertTrue("${b.id} aponta passos que existem", (b.todo + b.key).all { it in b.steps.indices } && (b.limit == -1 || b.limit in b.steps.indices))
        assertTrue("${b.id} não manda fazer o que é só um aviso", b.limit !in b.todo && b.todo.distinct() == b.todo)
        assertEquals("${b.id} pergunta o canal só quando há canal", b.channels, Stop.CHANNEL in stops)
        assertEquals("${b.id} pergunta o usuário só quando não há um de fábrica", b.user.isBlank(), Stop.USER in stops)
        assertTrue("${b.id} avisa da bateria antes de tudo", !b.home || stops.first() == Stop.LIMIT)
        assertTrue("${b.id} é curto", p.size <= 8)
    }

    @Test fun quemJaEscolheuNaRedeNaoEscolheDeNovo() = Brands.all.forEach { assertTrue(Guide.path(it, picked = true).none { a -> a.stop == Stop.WHICH }) }

    @Test fun aBuscaNovaNaoApagaAAntiga() {
        fun f(n: Int, name: String = "") = Found("192.168.1.$n", name, null, null, emptySet())
        val all = Guide.join(listOf(f(9), f(20, "antiga")), listOf(f(20, "nova"), f(3)))
        assertEquals(listOf("192.168.1.3", "192.168.1.9", "192.168.1.20"), all.map { it.host }); assertEquals("nova", all.last().name)
    }
}
