package com.fglauncher.app

import com.fglauncher.app.core.Morning
import com.fglauncher.app.core.Shut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** O botão Início que se perde: a TV que fecha o launcher, a que desliga o assistente e a que tem mais de uma tela inicial. O resto se vê em tools/inicio_perdido.py. */
class InicioTest {
    private val hoje = 1_798_500_000_000L; private val hora = 3_600_000L
    private fun fim(horas: Long, why: String = "stop com.fglauncher.app due to from pid 2100", asked: Boolean = true) = Shut.End(hoje - horas * hora, asked, why)

    @Test fun `so conta quando outro aplicativo fecha o launcher a forca`() {
        assertTrue(Shut.forced(fim(1)))
        for (x in listOf("stop com.fglauncher.app due to installPackageLI", "remove task", "update pkg", "")) assertFalse(x, Shut.forced(fim(1, x)))
        assertFalse("uma queda ou a falta de memória", Shut.forced(fim(1, asked = false)))
    }

    @Test fun `duas vezes em poucos dias bastam, uma so nao`() {
        assertEquals(1, Shut.times(listOf(fim(2)), hoje, 0)); assertTrue(Shut.times(listOf(fim(2), fim(20)), hoje, 0) >= Shut.OFTEN)
        assertEquals("as antigas não contam", 1, Shut.times(listOf(fim(2), fim(80), fim(200)), hoje, 0)); assertEquals("nem as de antes do último aviso", 1, Shut.times(listOf(fim(2), fim(20)), hoje, hoje - 10 * hora))
        assertEquals("as coladas são uma só", 1, Shut.times(List(4) { Shut.End(hoje - hora + it * 5_000L, true, "stop x due to from pid 9") }, hoje, 0)); assertEquals("nem as do futuro, de um relógio errado", 0, Shut.times(listOf(fim(-5)), hoje, 0))
    }

    @Test fun `o assistente volta sozinho, mas nao briga com a TV`() {
        var t = emptyList<Long>(); for (i in 0L..2L) { t = Shut.again(t, i * 60_000)!! }; assertEquals(3, t.size); assertNull("a quarta, em minutos, não", Shut.again(t, 200_000)); assertNotNull("mais tarde, sim", Shut.again(t, 900_000))
    }

    @Test fun `a tela inicial da TV se reconhece pelo nome`() {
        for (x in listOf("com.google.android.apps.tv.launcherx.home.HomeActivity", "com.google.android.apps.tv.launcherx.home.VanillaModeHomeActivity", "com.tcl.launcher.TvHomeScreen", "a.Home")) assertTrue(x, Morning.homely(x))
        for (x in listOf("com.google.android.apps.tv.launcherx.dashboard.DashboardActivity", "com.google.android.apps.tv.launcherx.home.dashboard.QuickSettings", "a.b.HomePanel", "a.b.ChromeActivity", "com.google.android.tvlauncher.notifications.NotificationsSidePanelActivity", "a.b.SmartHomeControls")) assertFalse(x, Morning.homely(x))
    }
}
