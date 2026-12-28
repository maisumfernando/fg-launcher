package com.fglauncher.app

import com.fglauncher.app.core.Patience
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A temperatura parada: a espera entre uma previsão e outra tem de contar o tempo em que a TV dormiu. */
class EsperaTest {
    private var agora = 1_000L
    private val espera = Patience { agora }

    @Test fun quemDormiuANoiteToda() = runBlocking {
        val volta = async { espera.rest(20 * 60_000L) }; delay(80); assertFalse("ainda não passou da hora", volta.isCompleted)
        espera.nudge(); delay(80); assertFalse("um chamado antes da hora não repete a pergunta", volta.isCompleted)
        agora += 8 * 3_600_000L; espera.nudge()
        assertEquals("a TV acordou com a previsão velha: pergunta na hora", true, withTimeoutOrNull(2_000) { volta.await() })
    }

    @Test fun semRedeTentaAoSerChamado() = runBlocking {
        val volta = async { espera.rest(60_000L, eager = true) }; delay(80); espera.nudge(); assertEquals(true, withTimeoutOrNull(2_000) { volta.await() })
    }

    @Test fun aEsperaTerminaSozinha() = runBlocking { val t = System.nanoTime(); val p = Patience { System.nanoTime() / 1_000_000 }; assertFalse(p.rest(120)); assertTrue(System.nanoTime() - t >= 110_000_000) }

    @Test fun cadaVezComMaisCalma() { assertEquals(listOf(1_200_000L, 4_000L, 8_000L, 15_000L, 30_000L, 60_000L, 60_000L), (0..6).map { Patience.wait(it, 20 * 60_000L) }) }
}
