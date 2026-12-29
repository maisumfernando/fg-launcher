package com.fglauncher.app

import android.media.AudioManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import com.fglauncher.app.core.ButtonRule
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Five
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.Keymap
import com.fglauncher.app.core.Press
import com.fglauncher.app.core.RemoteButton
import com.fglauncher.app.core.Side
import com.fglauncher.app.core.Swap
import com.fglauncher.app.data.AppEntry
import com.fglauncher.app.data.AppKind
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.HelperService
import com.fglauncher.app.system.Overs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * Os botões do controle, da 1.4, apertados num controle de verdade para o Android. Dois aplicativos instalados fazem os papéis:
 * o da marca, que o botão abre de fábrica, e o que a pessoa quer no lugar.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class BotoesTelasTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private val ui get() = UiDevice.getInstance(ins)
    private val leitor by lazy { Leitor(ins) }

    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 900) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png"); leitor.confere(name) }
    private fun conf(change: (Config) -> Config) { ins.runOnMainSync { hub.store.edit(change) }; Thread.sleep(250) }
    private fun home() { ins.runOnMainSync { Actions.home(app) }; leitor.espera(10_000) { MainActivity.visible }; Thread.sleep(1_200) }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    private val up = KeyEvent.KEYCODE_DPAD_UP; private val down = KeyEvent.KEYCODE_DPAD_DOWN; private val left = KeyEvent.KEYCODE_DPAD_LEFT; private val right = KeyEvent.KEYCODE_DPAD_RIGHT
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER; private val back = KeyEvent.KEYCODE_BACK

    private val brand = "com.fglauncher.ponte.teste"
    private val mine = "com.fglauncher.app.test"
    private val marca = RemoteButton(0, 743, "Botão da marca")
    private val panel = Five("p1", "Meu painel", up = "app:$mine", right = "volup", down = "screenshot", left = "app:$brand", center = "mute")
    private fun rule(p: Press, action: String, b: RemoteButton = marca) = ButtonRule(b.key, p, action, scan = b.scan)

    private var remote: Controle? = null
    private val c get() = remote ?: Controle(ins).also { remote = it }
    /** Anda na tela com o controle de verdade; numa TV antiga demais para ele, com o comando do Android. */
    private fun key(vararg k: Int, gap: Long = 260) { if (Build.VERSION.SDK_INT >= 31) c.aperta(*k, gap = gap) else k.forEach { sh("input keyevent $it"); Thread.sleep(gap) } }

    @Before fun ready() {
        Configurator.getInstance().setWaitForIdleTimeout(0)
        Configurator.getInstance().uiAutomationFlags = android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        sh("mkdir -p /data/local/tmp/telas")
        val two = listOf(AppEntry(mine, "Minha Música", AppKind.MUSIC, true, false, 1), AppEntry(brand, "TV da Marca", AppKind.VIDEO, true, false, 2))
        ins.runOnMainSync { hub.apps.demo(two + TelasTest.apps, TelasTest.covers, TelasTest.inputs) }
        conf { TelasTest.start }
        ins.runOnMainSync { I18n.load(app, "pt-BR"); Overs.closeAll() }
    }
    @After fun letras() = org.junit.Assert.assertEquals("a letra do item em foco se lê em toda captura", emptyList<String>(), Leitor.acerto().take(12))
    @After fun end() { ins.runOnMainSync { Overs.closeAll() }; remote?.close(); remote = null }

    private fun helper(on: Boolean = true) {
        sh("appops set ${app.packageName} ACCESS_RESTRICTED_SETTINGS allow"); sh("appops set ${app.packageName} SYSTEM_ALERT_WINDOW allow")
        sh("settings put secure enabled_accessibility_services " + if (on) "${app.packageName}/com.fglauncher.app.system.HelperService" else "null"); sh("settings put secure accessibility_enabled " + if (on) "1" else "0")
        leitor.espera(8_000) { (HelperService.instance != null) == on }; Thread.sleep(400)
        ins.runOnMainSync { hub.tv.refresh() }
        if (on) assertNotNull("assistente ligado", HelperService.instance)
    }
    private val front get() = HelperService.instance?.front
    /** A TV abre um aplicativo por conta própria, sem o launcher saber. */
    private fun tvAbre(pkg: String) = sh("am start -W -f 0x10008000 -n " + if (pkg == mine) "$mine/com.fglauncher.app.OutroApp" else "$brand/com.fglauncher.ponte.MainActivity")
    private fun fica(pkg: String, why: String, ms: Long = 6_000) { val t0 = System.currentTimeMillis(); val good = leitor.espera(ms) { front == pkg }; log("$why: na frente $front, em ${System.currentTimeMillis() - t0} ms"); if (!good) shot("falha-${why.take(20).replace(' ', '-')}", 0); assertEquals(why, pkg, front) }
    /** O item em foco no aplicativo de baixo: se ele muda, uma seta vazou. */
    private fun embaixo() = ui.findObjects(By.pkg(mine).focused(true)).joinToString { it.visibleBounds.toShortString() }

    @Test fun b01_quatro_toques() {
        helper()
        conf { it.copy(remotes = listOf(marca), fives = listOf(panel), buttons = listOf(rule(Press.SHORT, "app:$mine"), rule(Press.DOUBLE, "five:p1"), rule(Press.TRIPLE, "strip"), rule(Press.LONG, "screenshot"))) }
        // O controle acabou de ser ligado à TV: numa simulada lenta, ela ainda o está reconhecendo.
        home(); c; Thread.sleep(3_000)
        c.sinal(743); fica(mine, "um toque abre o escolhido")
        c.sinal(743, 2); assertTrue("dois toques abrem o painel", leitor.espera { Overs.fiveOpen }); shot("b01-painel")
        key(back); assertTrue("Voltar fecha o painel", leitor.espera { !Overs.fiveOpen }); assertEquals("e só ele", mine, front)
        c.sinal(743, 3); assertTrue("três toques abrem a barra", leitor.espera { leitor.tem("Segurar OK encerra") }); shot("b01-barra")
        key(back); assertTrue("Voltar fecha a barra", leitor.espera { !leitor.tem("Segurar OK encerra") }); assertEquals("e só ela", mine, front)
        val dir = Actions.shots(app); val before = dir.listFiles().orEmpty().size
        c.sinal(743, hold = 800); assertTrue("segurar captura a tela", leitor.espera(6_000) { dir.listFiles().orEmpty().size > before }); shot("b01-captura", 300)
        val pic = dir.listFiles().orEmpty().maxBy { it.lastModified() }; leitor.espera { pic.length() > 10_000 }; log("captura ${pic.name}, ${pic.length()} bytes"); sh("cp ${pic.path} /data/local/tmp/telas/b01-capturada.png"); assertTrue("com imagem dentro", pic.length() > 10_000)
        // Outro botão sem nome: não pode ser confundido com o primeiro.
        home(); c.sinal(747); Thread.sleep(1_500); assertTrue("o outro botão não faz nada", MainActivity.visible && !Overs.fiveOpen)
    }

    /** Quanto tempo um painel leva para aparecer mesmo na tela, a contar do botão, na primeira vez e nas seguintes. */
    private fun demora(ensaio: Boolean, acao: String, nome: String, lado: Boolean, aberto: () -> Boolean) {
        Overs.warmed = !ensaio; helper(); conf { it.copy(remotes = listOf(marca), fives = listOf(panel), buttons = listOf(rule(Press.SHORT, acao))) }
        home(); tvAbre(mine); c; Thread.sleep(6_000); if (ensaio) { ins.runOnMainSync { Overs.warm(hub) }; Thread.sleep(6_000); assertFalse("o ensaio não fica aberto", Overs.fiveOpen || aberto()); shot("b12-$nome-ensaiado", 0) }
        val tempos = (1..4).map { n ->
            val (antes, w) = leitor.imagem()!!; val h = antes.size / w; val pontos = (-300..300 step 20).map { if (lado) (h / 2 + it) * w + w - 260 else (h / 2) * w + w / 2 + it }
            val t0 = System.nanoTime(); c.sinal(743, hold = 30, gap = 0); var ms = -1L
            while (System.nanoTime() - t0 < 8_000_000_000L) { val quando = System.nanoTime(); val a = leitor.imagem()!!.first; if (pontos.count { a[it] != antes[it] } > pontos.size / 2) { ms = (quando - t0) / 1_000_000; break } }
            if (n == 1) shot("b12-$nome-primeira-$ensaio", 0); key(back); leitor.espera { !aberto() }; Thread.sleep(1_800); ms
        }
        log("$nome visível, ensaio $ensaio: $tempos ms"); assertTrue("ele aparece sempre: $tempos", tempos.none { it < 0 })
        if (ensaio) assertTrue("a primeira vez não demora mais que as outras: $tempos", tempos[0] < 1_200)
    }
    @Test fun b12_painel_frio() = demora(false, "five:p1", "cinco", false) { Overs.fiveOpen }
    @Test fun b12_painel_ensaiado() = demora(true, "five:p1", "cinco", false) { Overs.fiveOpen }
    @Test fun b12_rapido_frio() = demora(false, "panel", "rapido", true) { HelperService.instance?.panelOpen == true }
    @Test fun b12_rapido_ensaiado() = demora(true, "panel", "rapido", true) { HelperService.instance?.panelOpen == true }

    @Test fun b02_painel_de_cinco() {
        helper(); val audio = app.getSystemService(AudioManager::class.java); fun volume() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        conf { it.copy(remotes = listOf(marca), fives = listOf(panel), buttons = listOf(rule(Press.SHORT, "five:p1"))) }
        home(); tvAbre(mine); Thread.sleep(1_500); val foco = embaixo(); log("foco embaixo: $foco")
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
        c; val t0 = System.nanoTime(); c.sinal(743, gap = 0); leitor.espera { Overs.fiveOpen }; log("painel aberto em ${(System.nanoTime() - t0) / 1_000_000} ms"); shot("b02-painel")
        key(right); assertTrue("direita aumenta o volume", leitor.espera { volume() == 4 }); assertTrue("e o painel fecha", leitor.espera { !Overs.fiveOpen })
        assertEquals("a seta não chega ao aplicativo", foco, embaixo())
        // O mesmo botão fecha.
        c.sinal(743); leitor.espera { Overs.fiveOpen }; c.sinal(743); assertTrue("o mesmo botão fecha", leitor.espera { !Overs.fiveOpen })
        // Continuar aberto: várias vezes seguidas, e Voltar fecha.
        conf { it.copy(fives = listOf(panel.copy(stay = true, side = Side.RIGHT))) }
        c.sinal(743); leitor.espera { Overs.fiveOpen }; key(right, right, right); assertTrue("três vezes, três pontos", leitor.espera { volume() == 7 }); assertTrue("continua aberto", Overs.fiveOpen); shot("b02-painel-direita", 400)
        key(back); assertTrue("Voltar fecha", leitor.espera { !Overs.fiveOpen }); assertEquals("a seta não chega ao aplicativo", foco, embaixo())
        // Um lado vazio não fecha nem faz nada; o OK do meio funciona.
        conf { it.copy(fives = listOf(panel.copy(up = ""))) }
        c.sinal(743); leitor.espera { Overs.fiveOpen }; key(up); Thread.sleep(500); assertTrue("lado vazio não fecha", Overs.fiveOpen); shot("b02-painel-vazio", 100)
        key(ok); assertTrue("OK silencia", leitor.espera { audio.isStreamMute(AudioManager.STREAM_MUSIC) || volume() == 0 }); audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
        // Em cima da tela inicial também, e abrindo um aplicativo.
        conf { it.copy(fives = listOf(panel)) }; home(); c.sinal(743); leitor.espera { Overs.fiveOpen }; shot("b02-painel-inicio"); key(up); fica(mine, "cima abre o aplicativo")
        // Esquecido aberto, ele se fecha sozinho.
        c.sinal(743); leitor.espera { Overs.fiveOpen }; assertTrue("fecha sozinho", leitor.espera(15_000) { !Overs.fiveOpen })
        // Fundo claro: os nomes têm de continuar legíveis.
        sh("am start -W -f 0x10008000 -n $mine/com.fglauncher.app.OutroApp --ez claro true"); Thread.sleep(1_200); c.sinal(743); leitor.espera { Overs.fiveOpen }; shot("b02-painel-claro"); key(back)
    }

    @Test fun b03_tela_preta_e_de_fabrica() {
        helper(); val audio = app.getSystemService(AudioManager::class.java); val mute = RemoteButton(KeyEvent.KEYCODE_VOLUME_MUTE)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 5, 0); audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
        conf { it.copy(buttons = listOf(rule(Press.LONG, "black", mute))) }
        home(); key(KeyEvent.KEYCODE_VOLUME_MUTE); assertTrue("um toque ainda silencia", leitor.espera { audio.isStreamMute(AudioManager.STREAM_MUSIC) }); key(KeyEvent.KEYCODE_VOLUME_MUTE); leitor.espera { !audio.isStreamMute(AudioManager.STREAM_MUSIC) }
        c.aperta(KeyEvent.KEYCODE_VOLUME_MUTE, hold = 1_100); if (!leitor.espera { Overs.isDark }) { log("segurar: de novo"); audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0); Thread.sleep(1_500); c.aperta(KeyEvent.KEYCODE_VOLUME_MUTE, hold = 1_100) }; assertTrue("segurar apaga a tela", leitor.espera { Overs.isDark }); shot("b03-preta")
        val foco = leitor.foco()?.texto; key(right); assertTrue("qualquer botão acende", leitor.espera { !Overs.isDark }); assertEquals("e só acende", foco, leitor.foco()?.texto)
        // Pausado e aplicativo sem mudança: o botão volta a ser o de fábrica.
        conf { Keymap.keep(it, mute.copy(paused = true)) }; c.aperta(KeyEvent.KEYCODE_VOLUME_MUTE, hold = 800); Thread.sleep(700); assertFalse("pausado", Overs.isDark)
        conf { it.copy(remotes = emptyList(), plainApps = setOf(mine)) }; tvAbre(mine); Thread.sleep(1_200); c.aperta(KeyEvent.KEYCODE_VOLUME_MUTE, hold = 800); Thread.sleep(700); assertFalse("aplicativo sem mudança", Overs.isDark)
        // Voltar com três funções continua voltando com um toque.
        conf { it.copy(plainApps = emptySet(), buttons = listOf(rule(Press.LONG, "black", RemoteButton(back)), rule(Press.DOUBLE, "strip", RemoteButton(back)))) }
        assertEquals(mine, front); key(back); val foi = leitor.espera { front != mine }; log("depois de Voltar: na frente $front, launcher à vista ${MainActivity.visible}"); if (!foi) shot("falha-voltar", 0); assertTrue("Voltar continua voltando", foi)
    }

    @Test fun b04_botao_que_a_tv_reserva() {
        helper(); conf { it.copy(swaps = listOf(Swap(brand, "app:$mine"))) }
        home(); Thread.sleep(4_200); tvAbre(brand); fica(mine, "entra o escolhido"); shot("b04-trocado", 600)
        Thread.sleep(2_500); assertEquals("e continua nele", mine, front); key(back); assertTrue("Voltar cai na tela inicial", leitor.espera { MainActivity.visible })
        // Um painel no lugar: o aplicativo da marca sai, e volta-se ao que estava aberto.
        conf { it.copy(swaps = listOf(Swap(brand, "five:p1")), fives = listOf(panel)) }
        tvAbre(mine); fica(mine, "o que estava aberto"); Thread.sleep(4_200); tvAbre(brand); assertTrue("abre o painel", leitor.espera(6_000) { Overs.fiveOpen }); shot("b04-painel"); fica(mine, "por cima do que estava aberto"); key(back)
        // Quem abre o aplicativo de propósito fica nele.
        home(); Thread.sleep(4_200); ins.runOnMainSync { Actions.run(hub, "app:$brand") }; fica(brand, "aberto pelo launcher"); Thread.sleep(2_500); assertEquals("fica aberto", brand, front); assertFalse(Overs.fiveOpen)
        home(); key(right); key(ok, gap = 0); tvAbre(brand); Thread.sleep(3_000); assertFalse("aberto com OK, dentro de outro lugar", Overs.fiveOpen)
    }

    @Test fun b05_botao_que_chega_e_abre() {
        helper(); conf { it.copy(remotes = listOf(marca), fives = listOf(panel), buttons = listOf(rule(Press.SHORT, "app:$mine"), rule(Press.LONG, "five:p1"))) }
        home(); Thread.sleep(4_200)
        // O botão chega ao launcher e, mesmo assim, a TV abre o aplicativo da marca por cima.
        c.sinal(743, gap = 300); tvAbre(brand); fica(mine, "o escolhido volta à frente"); Thread.sleep(2_500); assertEquals("e fica", mine, front)
        assertEquals("aprendeu o que o botão abre", brand, hub.store.now.remotes.first().opens)
        // Segurando: o painel fica, e o aplicativo da marca sai.
        c.sinal(743, hold = 700, gap = 200); tvAbre(brand); fica(mine, "sai o da marca"); shot("b05-painel", 300)
        assertTrue("o painel continua", Overs.fiveOpen)
    }

    private fun ajuste(nome: String) { com.fglauncher.app.ui.settings.openAt.value = "controle"; ins.runOnMainSync { hub.pending.value = Place.SETTINGS }; leitor.espera(9_000) { foco().startsWith("Controle e botões") }; Thread.sleep(500); key(right, gap = 500); repeat(12) { key(up, gap = 110) }; desce(nome) }
    /** Desce até o item com este texto. Se o foco parar antes, a tela tem um beco sem saída. */
    private fun desce(nome: String, tecla: Int = down) { for (i in 0 until 40) { if (leitor.foco()?.texto.orEmpty().contains(nome)) return; key(tecla, gap = 170) }
        // Numa TV emulada engasgada, a leitura atrasa e a seta passa do ponto: volta devagar.
        for (i in 0 until 40) { if (leitor.foco()?.texto.orEmpty().contains(nome)) return; key(if (tecla == down) up else if (tecla == up) down else tecla, gap = 420) }
        shot("falha-foco-${nome.take(12).replace(' ', '-')}", 0); throw AssertionError("não cheguei a \"$nome\": parou em \"${leitor.foco()?.texto}\"; à mostra ${leitor.textos()}") }
    /** Aperta uma seta. Falso quando o foco não sai do lugar, já descontado o atraso da leitura. */
    private fun anda(tecla: Int, gap: Long): Boolean { val antes = foco(); key(tecla, gap = gap); return foco() != antes || leitor.espera(900) { foco() != antes } }
    private fun abre() { home(); ajuste("Remapear botões"); key(ok); assertTrue("a janela abre", leitor.espera { leitor.tem("Botões do controle") }); Thread.sleep(700) }
    /** Desce a lista da esquerda inteira, entra em cada página e volta. Devolve o que visitou. */
    private fun percorre(foto: String?): List<String> {
        val seen = ArrayList<String>(); repeat(30) { key(up, gap = 90) }
        for (i in 0 until 30) {
            val f = foco(); if (f.isEmpty()) throw AssertionError("sem foco depois de $seen"); if (f == seen.lastOrNull()) break
            seen += f; if (foto != null) shot("$foto-${i + 10}", 300)
            val x = leitor.foco()!!.caixa.left; key(right, gap = 420); leitor.espera(3_000) { (leitor.foco()?.caixa?.left ?: 0f) > x || "Testar" in f }; val dentro = leitor.foco()
            // A página "Testar o controle" ainda não tem nada para escolher.
            if (dentro == null || dentro.caixa.left <= x) { log("$f: a direita não entra"); if ("Testar" !in f) { shot("falha-direita", 0); key(right, gap = 600); log("de novo: ${leitor.foco()}"); throw AssertionError("a direita não entra na página de \"$f\"; o foco: $dentro") } }
            else {
                // Dentro da página, a seta para baixo chega a tudo o que há nela.
                val alcance = LinkedHashSet<String>(); val visto = LinkedHashSet<String>()
                for (n in 0 until 24) { val antes = foco(); alcance += antes; visto += leitor.pecas().filter { it.botao && it.caixa.left > x + 200 && it.caixa.height > 20 }.map { it.texto }; key(down, gap = 150); if (foco() == antes) break }
                log("$f -> ${dentro.texto}: alcança ${alcance.size} de ${visto.size}, falta ${(visto - alcance).map { it.take(24) }}")
                for (n in 0 until 6) { if (leitor.foco()?.let { it.caixa.left <= x } == true) break; key(left, gap = 320) }
            }
            if (foco() != f) { shot("falha-esquerda", 0); throw AssertionError("a esquerda devia voltar a \"$f\", e foi a \"${foco()}\"") }
            key(down, gap = 220)
        }
        return seen
    }

    private fun ve(texto: String, ms: Long = 7_000) { if (!leitor.espera(ms) { leitor.tem(texto) }) { shot("falha-${texto.take(14).replace(' ', '-')}", 0); throw AssertionError("não apareceu \"$texto\"; na tela: ${leitor.textos().filter { it.isNotBlank() }.take(12)}") } }
    private fun foco() = leitor.foco()?.texto.orEmpty()

    /** Sem o assistente, nada se guarda sem funcionar, e não há beco sem saída: a janela explica, ajuda a ligar e continua. */
    @Test fun b06_ligar_o_assistente() {
        helper(false); abre(); shot("b06-desligado")
        val all = percorre(null); assertTrue("Novo botão ao alcance: $all", all.any { "Novo botão" in it }); assertTrue(all.any { "Aplicativos sem mudança" in it }); assertTrue(all.any { "Assistente do controle | Sem ele" in it })
        if (Build.VERSION.SDK_INT < 31) return
        // Sem licença para ligar daqui: a TV abre a tela dela, a pessoa vira a chave, e o launcher volta sozinho para continuar.
        assertFalse("ainda sem licença", hub.tv.access.value.secure)
        desce("Novo botão", up); key(ok); ve("Falta ligar o assistente do controle"); Thread.sleep(700); shot("b06-explica", 0); assertTrue("o foco começa em ${foco()}", "Ligar agora" in foco()); key(ok)
        assertTrue("a tela da TV abre", leitor.espera(8_000) { !MainActivity.visible }); Thread.sleep(2_000); shot("b06-tela-da-tv", 0); helper()
        assertTrue("o launcher volta sozinho", leitor.espera(12_000) { MainActivity.visible }); ve("Aperte o botão do controle", 12_000); shot("b06-continua", 300)
        c.sinal(743); ve("Botão 743"); assertEquals(1, Keymap.all(hub.store.now).size)
        // Uma ideia pronta também espera: recusar não guarda nada.
        helper(false); abre(); desce("Ideias prontas"); key(right, gap = 500); key(ok); ve("Falta ligar o assistente do controle"); Thread.sleep(700); key(right, ok); Thread.sleep(700); assertTrue("não guarda uma regra que não funciona", hub.store.now.buttons.isEmpty())
        // Com licença, liga na hora e guarda.
        sh("pm grant ${app.packageName} android.permission.WRITE_SECURE_SETTINGS"); ins.runOnMainSync { hub.tv.refresh() }; key(ok); ve("Falta ligar o assistente do controle"); Thread.sleep(700); key(ok)
        assertTrue("liga e guarda", leitor.espera(9_000) { hub.store.now.buttons.size == 1 }); shot("b06-ligado")
    }

    @Test fun b07_criar_um_botao() {
        helper(); abre(); shot("b07-comeco"); desce("Novo botão"); key(ok); assertTrue("espera o botão", leitor.espera { leitor.tem("Aperte o botão do controle") }); shot("b07-esperando")
        c.sinal(743); assertTrue("reconhece", leitor.espera { leitor.tem("Botão 743") && leitor.tem("Um toque") }); shot("b07-botao"); assertTrue("com o foco no primeiro toque: ${leitor.foco()}", leitor.foco()?.texto.orEmpty().contains("Um toque"))
        // A janela de escolha: as cinco abas ao alcance, e em cada uma a seta para baixo passa por tudo.
        val atras = leitor.pecas().map { it.texto to it.caixa }.toSet()
        key(ok); leitor.espera { leitor.tem("Botão 743, ") }; Thread.sleep(700)
        for (aba in listOf("Aplicativos", "Ações", "Painéis", "Meus itens", "Mais opções")) {
            for (n in 0 until 5) { if (foco() == aba) break; key(right, gap = 260) }; assertEquals("aba ao alcance", aba, foco()); Thread.sleep(300); shot("b07-aba-${aba.take(4)}", 0)
            val alcance = LinkedHashSet<String>(); val visto = LinkedHashSet<String>(); val alto = leitor.foco()!!.caixa.bottom
            for (n in 0 until 70) { if (!anda(down, 110)) break; alcance += foco(); visto += leitor.pecas().filter { it.botao && it.caixa.top > alto && it.caixa.height > 20 && (it.texto to it.caixa) !in atras }.map { it.texto } }
            log("aba $aba: alcança ${alcance.size} de ${visto.size}"); assertEquals("fora do alcance em $aba", emptyList<String>(), (visto - alcance).filter { v -> alcance.none { it.substringBefore(" | ") == v.substringBefore(" | ") } })
            for (n in 0 until 70) if (!anda(up, 80)) break
        }
        key(back, gap = 700); assertTrue("fechar volta à linha: ${foco()}", "Um toque" in foco())
        for ((press, wish) in listOf("Um toque" to "Minha Música", "Dois toques" to "TV da Marca", "Três toques" to "Cine Praça")) {
            desce(press); key(ok); leitor.espera { leitor.tem("Botão 743, ") }; if (press == "Um toque") shot("b07-escolher"); desce(wish); key(ok); assertTrue(press, leitor.espera { leitor.pecas().any { it.foco && press in it.texto && wish in it.texto } })
        }
        shot("b07-pronto"); val b = RemoteButton(0, 743)
        assertEquals("app:$mine", Keymap.rule(hub.store.now, b, Press.SHORT)); assertEquals("app:$brand", Keymap.rule(hub.store.now, b, Press.DOUBLE)); assertEquals("app:demo.cine", Keymap.rule(hub.store.now, b, Press.TRIPLE))
        // Segurar OK devolve o toque ao que era.
        desce("Três toques", up); c.aperta(ok, hold = 900); Thread.sleep(500); assertEquals(null, Keymap.rule(hub.store.now, b, Press.TRIPLE))
        // Um botão que a TV guarda para ela: o aplicativo aparece, e a troca é oferecida.
        key(left); repeat(30) { key(up, gap = 90) }; desce("Novo botão"); key(ok); leitor.espera { leitor.tem("Aperte o botão do controle") }; tvAbre(brand)
        assertTrue("oferece a troca", leitor.espera(8_000) { leitor.tem("A TV abre o TV da Marca direto") }); shot("b07-oferece-troca"); key(ok); leitor.espera { leitor.tem("No lugar do") }; desce("Minha Música"); key(ok)
        assertTrue("guardou a troca", leitor.espera { hub.store.now.swaps == listOf(Swap(brand, "app:$mine")) }); shot("b07-troca")
        // E, com tudo guardado, o botão funciona.
        home(); c.sinal(743); fica(mine, "o botão criado abre o escolhido")
    }

    @Test fun b08_criar_um_painel() {
        helper(); abre(); desce("Novo painel"); key(ok); leitor.espera { leitor.tem("Com o que começar?") }; shot("b08-modelos"); key(ok); assertTrue("abre a página do painel", leitor.espera { leitor.tem("Falta escolher o botão") }); shot("b08-painel")
        assertTrue("o foco está na cruz: ${leitor.foco()}", leitor.foco()?.texto.orEmpty().contains("Seta para cima")); key(down); assertTrue("desce para o OK: ${leitor.foco()}", leitor.foco()?.texto.orEmpty().contains("OK")); key(right); assertTrue("vai para a direita: ${leitor.foco()}", leitor.foco()?.texto.orEmpty().contains("Seta para a direita"))
        key(ok); leitor.espera { leitor.tem("Painéis") }; desce("TV da Marca"); key(ok); assertTrue(leitor.espera { hub.store.now.fives.first().right == "app:$brand" }); shot("b08-lado")
        desce("Pôr num botão"); key(ok); leitor.espera { leitor.tem("Aperte o botão do controle") }; c.sinal(747); assertTrue("pergunta o toque", leitor.espera { leitor.tem("Que toque deve acionar?") }); shot("b08-toque"); key(ok)
        assertTrue(leitor.espera { hub.store.now.buttons.any { it.scan == 747 && it.press == Press.LONG && it.action == "five:" + hub.store.now.fives.first().id } }); Thread.sleep(700); assertTrue("volta à linha: ${foco()}", "Pôr num botão" in foco()); repeat(7) { key(up, gap = 150) }; assertTrue("diz com que botão abre: ${leitor.textos()}", leitor.espera { leitor.tem("Abre com:") }); shot("b08-pronto")
        desce("Ver como fica"); key(ok); assertTrue("mostra", leitor.espera { Overs.fiveOpen }); shot("b08-ver"); key(back)
        home(); c.sinal(747, hold = 800); assertTrue("segurar abre o painel", leitor.espera { Overs.fiveOpen }); key(right); fica(brand, "a direita abre o escolhido")
    }

    @Test fun b09_paginas() {
        if (Build.VERSION.SDK_INT >= 31) helper()
        val long = RemoteButton(0, 747, "Botão com um nome bem comprido, para ver como fica")
        conf { it.copy(remotes = listOf(marca.copy(opens = brand), long, RemoteButton(0, 752, "Parado", paused = true)), fives = listOf(panel, Five("p2", "Vazio")), swaps = listOf(Swap("demo.serie", "five:p1")), plainApps = setOf("demo.jogo"),
            buttons = listOf(rule(Press.SHORT, "app:$mine"), rule(Press.DOUBLE, "five:p1"), rule(Press.LONG, "key:${KeyEvent.KEYCODE_MENU}"), ButtonRule(0, Press.SHORT, "play", app = "demo.cine", scan = 743), rule(Press.DOUBLE, "cameras", long), rule(Press.TRIPLE, "strip", long), rule(Press.SHORT, "last", RemoteButton(0, 752)), rule(Press.LONG, "panel", RemoteButton(KeyEvent.KEYCODE_HOME)))) }
        abre(); val all = percorre("b09"); log("páginas: $all"); assertTrue("${all.size} páginas", all.size >= 12)
        if (Build.VERSION.SDK_INT < 31) return
        desce("Testar o controle", up); c.sinal(743, 2); c.sinal(752, hold = 700); Thread.sleep(500); shot("b09-teste"); assertTrue("mostra o que ouviu: ${leitor.textos()}", leitor.tem("Botão da marca") && leitor.textos().any { "Dois toques" in it && "0/743" in it } && leitor.textos().any { "0/752" in it })
        desce("Ideias prontas", up); key(right, ok); shot("b09-ideia"); assertTrue("a ideia liga", hub.store.now.buttons.any { it.key == KeyEvent.KEYCODE_VOLUME_MUTE && it.press == Press.LONG && it.action.startsWith("five:") }); key(ok); Thread.sleep(300); assertFalse("e desliga", hub.store.now.buttons.any { it.key == KeyEvent.KEYCODE_VOLUME_MUTE && it.press == Press.LONG })
        // Remover um botão devolve o foco à lista.
        key(left); desce("Botão com um nome", up); key(right); key(up); assertTrue("chega aos lugares em que o botão muda: ${foco()}", "Em qualquer lugar" in foco()); key(right); assertTrue("anda entre eles: ${foco()}", "Só num aplicativo" in foco()); desce("Remover este botão"); key(ok); leitor.espera { leitor.tem("volta a fazer o que fazia de fábrica") }; shot("b09-remover"); desce("Remover", right); key(ok); Thread.sleep(800); assertTrue("foco depois de remover", leitor.espera(5_000) { leitor.foco() != null }); assertFalse(Keymap.all(hub.store.now).any { it.scan == 747 }); shot("b09-removido", 200)
    }

    /** Uma TV engasgada: a tela só anda aos trancos, e a pessoa aperta sem esperar a janela aparecer. O que ela aperta vale na janela nova. */
    @Test fun b10_tv_engasgada() {
        helper(); conf { it.copy(remotes = listOf(marca), buttons = listOf(rule(Press.SHORT, "app:$mine"))) }; abre(); desce("Botão da marca", up); key(right, gap = 600); assertTrue(foco(), "Um toque" in foco())
        val main = android.os.Handler(android.os.Looper.getMainLooper()); val pesa = java.util.concurrent.atomic.AtomicBoolean(true)
        main.post(object : Runnable { override fun run() { if (pesa.get()) { Thread.sleep(130); main.postDelayed(this, 25) } } })
        try {
            key(ok, down, down, gap = 70); assertTrue("o controle está na janela nova: ${foco()}", leitor.espera(12_000) { leitor.tem("Botão da marca, um toque") && foco().isNotEmpty() && "toque" !in foco() }); log("engasgada: ${foco()}"); shot("b10-engasgada", 0)
            key(back, gap = 1_200); assertTrue("volta ao mesmo item: ${foco()}", leitor.espera(9_000) { "Um toque" in foco() })
        } finally { pesa.set(false) }
    }

    /** As janelas novas em cada idioma: nenhuma letra cortada, nenhum botão pela metade. */
    @Test fun b11_idiomas() {
        helper(); val falhas = ArrayList<String>(); val curtos = LinkedHashMap<String, String>(); var vistas = 0
        fun confere(onde: String, foto: Boolean) {
            Thread.sleep(750); vistas++; if (foto) shot("b11-$onde", 0)
            val ruins = leitor.cortados().filter { Regex("\\p{L}").containsMatchIn(it.substringBeforeLast(" (")) }; if (ruins.isNotEmpty()) falhas += "$onde: $ruins"
            leitor.encurtados().forEach { curtos.putIfAbsent(it, onde) }
        }
        conf { it.copy(remotes = listOf(marca), fives = listOf(panel), swaps = listOf(Swap(brand, "app:$mine")), plainApps = setOf("demo.jogo"), buttons = listOf(rule(Press.SHORT, "screenshot"), rule(Press.DOUBLE, "five:p1"), rule(Press.LONG, "key:${KeyEvent.KEYCODE_MENU}"))) }
        for (l in I18n.available(app).filter { it.base == null }) {
            conf { it.copy(language = l.tag) }; home()
            for ((nome, inicio) in listOf("botao" to "b:0/743", "painel" to "f:p1", "troca" to "s:$brand", "ideias" to "ideas", "teste" to "test", "sem" to "plain", "novo" to "new")) {
                ins.runOnMainSync { hub.events.tryEmit(com.fglauncher.app.UiEvent.Show { close -> androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize(), androidx.compose.ui.Alignment.Center) { com.fglauncher.app.ui.settings.ButtonsWindow(hub, close, inicio) } }) }
                val alvo = when (nome) { "botao" -> "Botão da marca"; "painel" -> "Meu painel"; else -> "" }; if (!leitor.espera(12_000) { leitor.foco()?.texto.orEmpty().contains(alvo) }) falhas += "${l.tag}-$nome: abriu em ${leitor.foco()}"
                confere("${l.tag}-$nome", nome == "botao" || nome == "painel" || nome == "ideias" && l.tag in listOf("de-DE", "ru-RU")); key(back, gap = 350)
            }
        }
        log("telas conferidas em todos os idiomas: $vistas, com letra cortada: ${falhas.size}"); falhas.forEach { log("cortada: $it") }; curtos.forEach { (t, onde) -> log("encurtado em $onde: $t") }
        assertEquals("letra cortada", emptyList<String>(), falhas)
    }
}
