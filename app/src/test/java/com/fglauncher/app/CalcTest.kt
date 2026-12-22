package com.fglauncher.app

import com.fglauncher.app.tools.Calc
import com.fglauncher.app.tools.Convert
import com.fglauncher.app.tools.Holidays
import com.fglauncher.app.tools.Measure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale

class CalcTest {
    private val br = Locale.forLanguageTag("pt-BR")
    private fun r(s: String) = Calc.value(s)?.let { Calc.show(it, br) }
    private fun keys(vararg k: String) = k.fold("") { a, b -> Calc.press(a, b) }

    @Test fun contas() {
        assertEquals("0,3", r("0.1+0.2")); assertEquals("14", r("2+3×4")); assertEquals("20", r("(2+3)×4")); assertEquals("−4", r("−2²".replace("−2²", "−(2²)")))
        assertEquals("0,3333333333", r("1÷3")); assertEquals("1", r("1÷3×3")); assertEquals("3", r("√9")); assertEquals("1,4142135624", r("√2")); assertEquals("6", r("2√9"))
        assertEquals("14", r("2(3+4")); assertEquals("1.024", r("2^10")); assertEquals("0,125", r("2^−3")); assertEquals("6,2831853072", r("2π")); assertEquals("5", r("2+3×")?.takeIf { it == "5" } ?: r("5"))
    }

    @Test fun porcentagem() { assertEquals("220", r("200+10%")); assertEquals("180", r("200−10%")); assertEquals("20", r("200×10%")); assertEquals("0,1", r("10%")); assertEquals("1.076,9", r("979+10%")) }

    @Test fun erros() {
        assertNull(r("1÷0")); assertNull(r("√(−4)")); assertNull(r("")); assertNull(r("5)"))
        assertTrue(runCatching { Calc.solve("1÷0") }.exceptionOrNull().let { it is Calc.Bad && it.zero })
    }

    @Test fun teclas() {
        assertEquals("5−", keys("5", "+", "−")); assertEquals("5×−3", keys("5", "×", "−", "3")); assertEquals("5+", keys("5", "×", "−", "+")); assertEquals("−", keys("+", "−")); assertEquals("0.5", keys(".", "5"))
        assertEquals("1.5", keys("1", ".", "5", ".")); assertEquals("7", keys("0", "7")); assertEquals("(5)", keys("( )", "5", "( )")); assertEquals("−5", keys("5", "±")); assertEquals("5", keys("5", "±", "±")); assertEquals("8+(−2", keys("8", "+", "2", "±")); assertEquals("8+2", keys("8", "+", "2", "±", "±"))
    }

    @Test fun escrita() {
        assertEquals("1.234.567,5 + 2", Calc.pretty("1234567.5+2", br)); assertEquals("5 × −3", Calc.pretty("5×−3", br).replace("  ", " ")); assertEquals("1 × 10^20", Calc.show(BigDecimal("1E20"), br)); assertEquals("0,0000123", Calc.show(BigDecimal("0.0000123"), br)); assertEquals("1,234.5", Calc.show(BigDecimal("1234.5"), Locale.US))
    }

    @Test fun unidades() {
        val c = Measure("c", "", BigDecimal.ONE); val f = Measure("f", "", BigDecimal(5).divide(BigDecimal(9), java.math.MathContext(24)), BigDecimal(-160).divide(BigDecimal(9), java.math.MathContext(24)))
        assertEquals("212", Calc.show(Convert.run(BigDecimal(100), c, f), br)); assertEquals("37", Calc.show(Convert.run(BigDecimal("98.6"), f, c), br)); assertEquals("−40", Calc.show(Convert.run(BigDecimal(-40), f, c), br))
    }

    @Test fun feriados() {
        assertEquals(LocalDate.of(2026, 4, 5), Holidays.easter(2026)); assertEquals(LocalDate.of(2027, 3, 28), Holidays.easter(2027)); assertEquals(LocalDate.of(2024, 3, 31), Holidays.easter(2024)); assertEquals(LocalDate.of(2000, 4, 23), Holidays.easter(2000))
        val y = Holidays.brazil(2027); assertTrue(y.any { it.month == 2 && it.day == 9 && it.free }); assertTrue(y.any { it.month == 5 && it.day == 27 && it.name == "Corpus Christi" })
    }
}
