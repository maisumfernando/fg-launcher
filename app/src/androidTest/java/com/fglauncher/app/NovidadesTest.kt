package com.fglauncher.app

import android.content.Intent
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.fglauncher.app.camera.Setup
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Camera
import com.fglauncher.app.core.ClockStyle
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.HeroSize
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.LightMode
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.Clip
import com.fglauncher.app.system.Clicker
import com.fglauncher.app.system.HelperService
import com.fglauncher.app.ui.CameraActivity
import com.fglauncher.app.ui.ClockSheet
import com.fglauncher.app.ui.kit.Ask
import com.fglauncher.app.ui.kit.confirm
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.kit.typeForTest
import com.fglauncher.app.ui.settings.withTheme
import com.fglauncher.app.ui.tools.ToolsActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.net.HttpURLConnection
import java.net.URL

/** O que mudou na 1.2, conferido com teclas de controle, com um celular de mentira e com câmeras cheias de manias. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class NovidadesTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private val ui get() = UiDevice.getInstance(ins)

    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 900) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png"); leitor.cortados().ifEmpty { null }?.let { log("LETRA CORTADA em $name: $it") }; leitor.confere(name) }
    private fun key(vararg codes: Int, gap: Long = 260) = codes.forEach { sh("input keyevent $it"); Thread.sleep(gap) }
    private fun conf(change: (Config) -> Config) { ins.runOnMainSync { hub.store.edit(change) }; Thread.sleep(200) }
    private fun home() { ins.runOnMainSync { Actions.home(app) }; repeat(40) { if (!MainActivity.visible) Thread.sleep(250) }; Thread.sleep(1_500) }
    private fun open(p: Place) { ins.runOnMainSync { hub.pending.value = p }; Thread.sleep(1_300) }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    private val up = KeyEvent.KEYCODE_DPAD_UP; private val down = KeyEvent.KEYCODE_DPAD_DOWN; private val left = KeyEvent.KEYCODE_DPAD_LEFT; private val right = KeyEvent.KEYCODE_DPAD_RIGHT
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER; private val back = KeyEvent.KEYCODE_BACK

    @After fun letras() = assertEquals("a letra do item em foco se lê em toda captura", emptyList<String>(), Leitor.acerto().take(12))

    @Before fun ready() {
        Configurator.getInstance().setWaitForIdleTimeout(0)
        // Sem isto, a ferramenta de teste desligaria o assistente do launcher.
        Configurator.getInstance().uiAutomationFlags = android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        sh("mkdir -p /data/local/tmp/telas")
        ins.runOnMainSync { hub.apps.demo(TelasTest.apps, TelasTest.covers, TelasTest.inputs) }
        conf { TelasTest.start }
        ins.runOnMainSync { I18n.load(app, "pt-BR") }
    }

    /** Um pedido como o que a página do celular faz. */
    private fun phone(path: String, body: String? = null): String {
        val a = runBlocking { withTimeoutOrNull(8_000) { ins.runOnMainSync { hub.phone.key; hub.phone.start() }; hub.phone.address.first { it != null } } }!!
        val key = a.substringAfterLast('/'); val port = a.substringAfterLast(':').substringBefore('/')
        return (URL("http://127.0.0.1:$port/$key/$path").openConnection() as HttpURLConnection).run {
            connectTimeout = 4_000; readTimeout = 30_000
            if (body != null) { requestMethod = "POST"; doOutput = true; outputStream.use { it.write(body.toByteArray()) } }
            inputStream.bufferedReader().readText()
        }
    }
    private fun field(j: String, name: String) = Regex("\"$name\":\"([^\"]*)\"").find(j)?.groupValues?.get(1).orEmpty()

    private fun helper() {
        sh("appops set ${app.packageName} ACCESS_RESTRICTED_SETTINGS allow"); sh("pm grant ${app.packageName} android.permission.WRITE_SECURE_SETTINGS"); sh("appops set ${app.packageName} SYSTEM_ALERT_WINDOW allow")
        sh("settings put secure enabled_accessibility_services ${app.packageName}/com.fglauncher.app.system.HelperService"); sh("settings put secure accessibility_enabled 1")
        repeat(20) { if (HelperService.instance == null) Thread.sleep(300) }
        ins.runOnMainSync { hub.tv.refresh() }
        assertNotNull("assistente ligado", HelperService.instance)
    }

    private val leitor by lazy { Leitor(ins) }

    /** Todo lugar de onde se aperta Início, e uma palavra que só existe nele. */
    private fun lugares(controle: Controle): List<Triple<String, String, () -> Unit>> {
        fun seta(vararg k: Int) = controle.aperta(*k)
        fun ajustes(id: String) { com.fglauncher.app.ui.settings.openAt.value = id; open(Place.SETTINGS) }
        return listOf(
            Triple("ajustes, na lista", "Tela inicial", { ajustes("inicio") }),
            Triple("ajustes, dentro da seção", "Tela inicial", { ajustes("controle"); seta(right, down, down) }),
            Triple("ajustes, janela do relógio", "Só uma prévia", { ajustes("inicio"); ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { close -> Box(Modifier.fillMaxSize(), Alignment.Center) { ClockSheet(hub, close) } }) }; Thread.sleep(1_200); seta(down) }),
            Triple("ajustes, escolha numa lista", "Cancelar", { ajustes("aparencia"); seta(right); ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { _ -> val m = com.fglauncher.app.ui.kit.LocalModals.current; androidx.compose.runtime.LaunchedEffect(Unit) { m.confirm("Pergunta de teste", "Cancelar ou seguir", "Seguir") {} } }) }; Thread.sleep(900) }),
            Triple("ajustes, digitando", "", { ajustes("sistema"); ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { _ -> val m = com.fglauncher.app.ui.kit.LocalModals.current; androidx.compose.runtime.LaunchedEffect(Unit) { m.stack.clear(); m.typeForTest { } } }) }; Thread.sleep(1_200) }),
            Triple("aplicativos", "", { open(Place.APPS); seta(down, right) }),
            Triple("papéis de parede", "", { open(Place.AMBIENT); seta(right) }),
            Triple("busca", "", { open(Place.SEARCH); seta(right) }),
            Triple("painel rápido", "", { open(Place.CENTRAL); seta(down) }),
            Triple("usar o celular", "", { open(Place.PHONE) }),
            Triple("ferramentas", "", { ins.runOnMainSync { ToolsActivity.open(app) }; Thread.sleep(1_800); seta(right) }),
            Triple("calculadora", "", { ins.runOnMainSync { ToolsActivity.open(app, "calc") }; Thread.sleep(1_800) }),
            Triple("câmeras", "", { ins.runOnMainSync { CameraActivity.open(app) }; Thread.sleep(1_800) }),
            Triple("canais", "", { ins.runOnMainSync { com.fglauncher.app.ui.ChannelsActivity.open(app) }; Thread.sleep(1_800) }),
            Triple("arquivos", "", { ins.runOnMainSync { com.fglauncher.app.ui.FilesActivity.open(app) }; Thread.sleep(1_800) }),
            Triple("ajustes originais da TV", "", { ajustes("sistema"); ins.runOnMainSync { hub.tv.openSettings() }; Thread.sleep(2_500) }),
            Triple("outro aplicativo", "", { ajustes("sistema"); log("abre: " + sh("am start -W -n ${app.packageName}.test/com.fglauncher.app.OutroApp").trim()); Thread.sleep(1_500) }),
        )
    }

    /** Aperta Início em cada lugar. Tem de cair na tela inicial, sem janela aberta e com o foco num aplicativo. */
    private fun inicioDeTodoLugar(modo: String, controle: Controle): List<String> = lugares(controle).mapNotNull { (nome, palavra, abre) ->
        home(); val inicio = leitor.textos().toSet(); runCatching { abre() }.onFailure { log("$modo, $nome: não abriu, $it") }
        val fora = !MainActivity.visible || MainActivity.current?.where != Place.HOME || (leitor.textos().toSet() - inicio).size > 2
        val before = System.currentTimeMillis(); controle.aperta(KeyEvent.KEYCODE_HOME, gap = 0)
        // A mesma tela do começo, com o mesmo que havia nela (só a hora pode ter mudado) e um item em foco.
        fun chegou() = MainActivity.visible && MainActivity.current?.where == Place.HOME && leitor.foco() != null && (leitor.textos().toSet() - inicio).size <= 2 && (palavra.isEmpty() || !leitor.tem(palavra))
        val ok = leitor.espera(5_000, ::chegou); val ms = System.currentTimeMillis() - before; Thread.sleep(1_200); val fica = chegou()
        if (!fora) log("$modo, $nome: não chegou a sair do início")
        log("$modo, $nome: ${if (ok && fica) "início em $ms ms" else "FALHOU"} (estava fora=$fora, visível=${MainActivity.visible}, em=${MainActivity.current?.where}, foco=${leitor.foco()})")
        if (ok && fica) null else { shot("n01-falha-$modo-${nome.replace(Regex("[^a-z]+"), "-")}", 0); "$modo, $nome" }
    }

    @Test fun n01_inicio_e_botao_home() {
        conf { it.copy(homeGuard = true) }; home(); shot("n01-inicio", 3_000)
        Controle(ins).use { c ->
            c.aperta(down); Thread.sleep(400); val teve = leitor.foco(); c.aperta(up); assertNotNull("o controle de teste mexe no foco", teve)
            // Do jeito que a maioria usa: o assistente ligado e a tela original ainda instalada.
            helper(); val falhas = inicioDeTodoLugar("assistente", c).toMutableList()
            // Do jeito de quem fez do launcher a tela inicial da TV, com o assistente desligado.
            conf { it.copy(helperOn = false, helperKeep = false) }; sh("settings put secure enabled_accessibility_services ''"); Thread.sleep(1_500); ins.runOnMainSync { hub.tv.refresh() }
            val outra = "com.google.android.tvlauncher"; sh("pm disable-user --user 0 $outra"); sh("cmd package set-home-activity ${app.packageName}/.MainActivity"); Thread.sleep(1_500)
            log("é a inicial: ${hub.tv.isHome()}, assistente: ${HelperService.instance != null}")
            falhas += inicioDeTodoLugar("inicial", c)
            // Duas vezes seguidas, e no meio da troca de tela, também.
            open(Place.SETTINGS); c.aperta(KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_HOME, gap = 90); if (!leitor.espera(4_000) { MainActivity.current?.where == Place.HOME }) falhas += "duas vezes"
            ins.runOnMainSync { hub.pending.value = Place.SETTINGS }; Thread.sleep(60); c.aperta(KeyEvent.KEYCODE_HOME, gap = 0); Thread.sleep(2_500); if (MainActivity.current?.where != Place.HOME) falhas += "no meio da troca"
            sh("pm enable $outra")
            // Segurar Início, com o assistente, abre o painel rápido por cima de qualquer aplicativo.
            helper(); sh("am start -W -n ${app.packageName}.test/com.fglauncher.app.OutroApp"); Thread.sleep(1_500); c.aperta(KeyEvent.KEYCODE_HOME, hold = 1_000, gap = 1_200); shot("n01-segurar-inicio", 300); c.aperta(KeyEvent.KEYCODE_HOME, gap = 1_500); if (!MainActivity.visible) falhas += "início com o painel aberto"
            assertEquals("Início sempre volta ao começo", emptyList<String>(), falhas)
        }
    }

    @Test fun n02_relogio() {
        home(); ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { close -> Box(Modifier.fillMaxSize(), Alignment.Center) { ClockSheet(hub, close) } }) }
        shot("n02-escolha", 1_800)
        for (s in listOf("leve", "empilhado", "discreto", "sem")) { key(down); shot("n02-escolha-$s", 500) }
        key(back)
        // Nada pode encostar em nada, em nenhuma combinação de formato, altura e tamanho.
        val falhas = ArrayList<String>(); var contas = 0
        for (s in ClockStyle.entries) for (h in HeroSize.entries) for (size in listOf(60, 100, 140)) for (text in listOf(85, 130)) for (hi in listOf(false, true)) {
            conf { it.copy(clock = s, hero = h, clockSize = size, textScale = text, greeting = hi, owner = "Maria Aparecida") }; Thread.sleep(120)
            val all = leitor.pecas(); val name = "$s $h $size% texto=$text saudação=$hi"; contas++
            val clock = all.filter { !it.botao && Regex("\\d{1,2}[:\n]\\d{2}").matches(it.texto) }
            if (s != ClockStyle.HIDDEN && clock.size != 1) falhas += "$name: relógio aparece ${clock.size} vezes"
            val loose = all.filter { !it.botao && it.texto.isNotBlank() }; val buttons = all.filter { it.botao }
            for ((i, a) in loose.withIndex()) {
                if (a.caixa.top < 0 || a.caixa.left < 0) falhas += "$name: $a sai da tela"
                for (b in loose.drop(i + 1)) if (toca(a.caixa, b.caixa)) falhas += "$name: $a encosta em $b"
            }
            for (a in clock) for (b in buttons) if (toca(a.caixa, b.caixa)) falhas += "$name: $a encosta em $b"
        }
        log("relógio: $contas combinações, ${falhas.size} falhas"); falhas.take(30).forEach { log(it) }
        for (h in HeroSize.entries) { conf { it.copy(clock = ClockStyle.STACKED, hero = h, clockSize = 100, textScale = 100, greeting = h == HeroSize.MEDIUM, owner = "Ana") }; shot("n02-empilhado-${h.name.lowercase()}", 1_200) }
        conf { it.copy(hero = HeroSize.TALL, clockSize = 140, textScale = 115) }; shot("n02-empilhado-140", 1_200)
        for (s in listOf(ClockStyle.WIDE, ClockStyle.LIGHT, ClockStyle.COMPACT)) { conf { it.copy(clock = s, clockSize = 140, textScale = 115, greeting = true) }; shot("n02-${s.name.lowercase()}-140", 1_000) }
        assertEquals("nada cortado nem sobreposto", emptyList<String>(), falhas.take(5))
    }
    private fun toca(a: androidx.compose.ui.geometry.Rect, b: androidx.compose.ui.geometry.Rect) = minOf(a.right, b.right) - maxOf(a.left, b.left) > 2 && minOf(a.bottom, b.bottom) - maxOf(a.top, b.top) > 2

    @Test fun n03_permissoes() {
        val c = Controle(ins); val passos = ArrayList<String>()
        fun foco() = leitor.foco()?.texto.orEmpty()
        /** Aperta e confere onde o foco caiu. Sem foco, o controle deixaria de responder: é a falha que não pode existir. */
        fun vai(onde: String, vararg k: Int, espera: String) { c.aperta(*k); val ok = leitor.espera(2_500) { espera in foco() }; passos += "$onde → \"${foco()}\"${if (ok) "" else " (esperava \"$espera\")"}"; log(passos.last()) ; if (!ok) shot("n03-falha-${passos.size}", 0) }
        fun ve(texto: String, ms: Long = 5_000): Boolean = leitor.espera(ms) { leitor.tem(texto) }.also { if (!it) { log("não apareceu: $texto; na tela: ${leitor.textos().filter { x -> x.isNotBlank() }.take(14)}"); passos += "(não apareceu $texto)"; shot("n03-falta-${passos.size}", 0) } }
        sh("appops set ${app.packageName} SYSTEM_ALERT_WINDOW deny")
        hub.tv.fromFile = true; hub.tv.staged = false to false
        conf { Config(language = "pt-BR", favorites = TelasTest.apps.map { it.pkg }.take(6), clickSound = false) }
        home(); ve("Escolha a cara da sua TV"); vai("boas-vindas", espera = "Continuar"); c.aperta(ok); ve("Estes ficam na tela inicial"); vai("favoritos", espera = "Continuar"); c.aperta(ok)
        ve("O que o launcher pode fazer"); vai("escolha", espera = "Liberar tudo"); shot("n03-escolha")
        vai("escolha, baixo", down, espera = "Escolher uma por uma"); vai("escolha, baixo", down, espera = "Deixar para depois"); vai("escolha, baixo", down, espera = "Começar a usar"); vai("escolha, direita", right, espera = "Voltar"); vai("escolha, cima", up, espera = "Deixar para depois"); vai("escolha, cima", up, up, espera = "Liberar tudo"); vai("escolha, cima no topo", up, espera = "Liberar tudo"); vai("escolha, lados", left, right, espera = "Liberar tudo")
        // Um por um, com ida e volta aos ajustes da TV.
        vai("entra em uma por uma", down, espera = "Escolher uma por uma"); c.aperta(ok); ve("Uma por uma"); vai("lista", espera = "Assistente do controle"); shot("n03-uma-por-uma")
        // A TV desliga a chave sozinha: na volta, o item diz isso, e OK mostra o que fazer.
        if (!leitor.tem("A TV desliga esta chave sozinha")) { c.aperta(ok); Thread.sleep(2_500); log("acessibilidade na frente: launcher visível=${MainActivity.visible}"); shot("n03-acessibilidade", 0); sh("input keyevent 4"); leitor.espera(4_000) { MainActivity.visible }; ve("A TV desliga esta chave sozinha", 7_000); vai("volta da acessibilidade", espera = "Assistente do controle") }; shot("n03-chave-travada")
        c.aperta(ok); ve("Nesta TV, a chave se desliga sozinha"); vai("janela da chave travada", espera = "Liberar tudo de uma vez"); shot("n03-restrita"); c.aperta(back); vai("volta da janela", espera = "Assistente do controle")
        vai("lista, baixo", down, espera = "Aparecer sobre"); c.aperta(ok); Thread.sleep(2_500); log("ajuste da TV na frente: launcher visível=${MainActivity.visible}"); shot("n03-ajuste-da-tv", 0)
        sh("appops set ${app.packageName} SYSTEM_ALERT_WINDOW allow"); sh("input keyevent 4"); if (!leitor.espera(3_000) { MainActivity.visible }) sh("input keyevent 4"); leitor.espera(3_000) { MainActivity.visible }
        vai("volta do ajuste da TV", espera = "Aparecer sobre"); assertTrue("a chave acompanha", leitor.espera(4_000) { hub.tv.access.value.overlay })
        repeat(12) { c.aperta(down, gap = 120) }; passos += "fim da lista: \"${foco()}\""; assertTrue("foco no fim da lista", foco().isNotEmpty()); shot("n03-fim-da-lista", 300)
        repeat(14) { c.aperta(up, gap = 120) }; vai("de volta ao começo da lista", espera = "Assistente do controle"); vai("esquerda", left, espera = "Voltar às opções"); vai("direita", right, espera = "Assistente do controle"); c.aperta(back); ve("O que o launcher pode fazer"); vai("volta às opções", espera = "Liberar tudo")
        // Tudo de uma vez. A TV é que diz em que passo se está.
        c.aperta(ok); ve("Vou abrir a tela"); vai("passo 1", espera = "Abrir a tela Sobre"); shot("n03-passo-1"); vai("passo 1, direita", right, espera = "Agora não"); vai("passo 1, esquerda", left, espera = "Abrir a tela Sobre"); vai("passo 1, baixo", down, espera = "Começar a usar"); vai("passo 1, cima", up, espera = "Abrir a tela Sobre"); vai("passo 1, cima no topo", up, espera = "Abrir a tela Sobre")
        c.aperta(ok); Thread.sleep(2_500); shot("n03-passo-1-tv", 0); hub.tv.staged = true to false
        assertTrue("o launcher volta sozinho depois do passo 1", leitor.espera(6_000) { MainActivity.visible }); ve("Vou abrir as opções do desenvolvedor"); vai("passo 2", espera = "Abrir as opções"); shot("n03-passo-2")
        c.aperta(ok); Thread.sleep(2_500); shot("n03-passo-2-tv", 0); hub.tv.staged = true to true
        assertTrue("o launcher volta sozinho depois do passo 2", leitor.espera(6_000) { MainActivity.visible }); ve("Aperte o botão abaixo"); vai("passo 3", espera = "Continuar"); shot("n03-passo-3")
        c.aperta(ok); shot("n03-pedido-da-tv", 3_000)
        // Recusar não pode travar nada: o aviso aparece e o botão continua com o foco.
        ui.findObject(By.res("android:id/button2"))?.click() ?: log("sem botão de recusar"); if (ve("O pedido não foi aceito", 9_000)) { vai("depois de recusar", espera = "Continuar"); shot("n03-recusado") }
        c.aperta(ok); Thread.sleep(3_000); ui.findObject(By.res("android:id/button1"))?.click() ?: run { log("sem botão de aceitar"); shot("n03-sem-janela", 0) }
        assertTrue("liberou", leitor.espera(30_000) { hub.tv.access.value.secure && hub.tv.access.value.helper }); ve("Tudo liberado", 20_000); if (!MainActivity.visible) home()
        vai("pronto", espera = "Desligar a depuração"); shot("n03-pronto"); vai("pronto, direita", right, espera = "Manter ligada"); c.aperta(ok); ve("Está tudo liberado"); vai("depois de tudo", espera = "Liberar tudo"); shot("n03-escolha-depois")
        log("licenças: ${hub.tv.access.value}")
        // E continua ligado: o assistente responde e a chave não se apaga sozinha.
        Thread.sleep(4_000); ins.runOnMainSync { hub.tv.refresh() }; assertNotNull("assistente vivo", HelperService.instance); assertTrue(hub.tv.access.value.helper)
        c.aperta(down, down); vai("começar", down, espera = "Começar a usar"); c.aperta(ok); assertTrue("chega à tela inicial", leitor.espera(5_000) { MainActivity.current?.where == Place.HOME && leitor.foco() != null && !leitor.tem("Começar a usar") }); shot("n03-fim")
        hub.tv.fromFile = false; hub.tv.staged = null; c.close()
        assertEquals("todo passo com o foco certo", emptyList<String>(), passos.filter { "(esperava" in it || "(não apareceu" in it })
    }

    @Test fun n04_digitar_no_launcher() {
        home(); open(Place.SETTINGS); com.fglauncher.app.ui.settings.openAt.value = "inicio"; Thread.sleep(900)
        var got: String? = null
        ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { close -> androidx.compose.runtime.LaunchedEffect(Unit) { close() } }) }
        val idle = field(phone("ask?v="), "id"); assertEquals("-", idle)
        // O celular espera; a TV abre o campo; o celular fica sabendo na hora.
        val before = System.currentTimeMillis()
        val waiter = java.util.concurrent.Executors.newSingleThreadExecutor().submit<String> { phone("ask?v=-") }
        Thread.sleep(600)
        ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { _ -> val m = com.fglauncher.app.ui.kit.LocalModals.current; androidx.compose.runtime.LaunchedEffect(Unit) { m.stack.clear(); m.typeForTest { got = it } } }) }
        val ask = waiter.get(); log("campo avisado em ${System.currentTimeMillis() - before} ms: $ask")
        val id = field(ask, "id"); assertTrue(id != "-" && id.isNotEmpty())
        shot("n04-janela", 1_200)
        // As setas mexem só na janela, nunca no que está atrás.
        key(right, right, down, down, left, up, gap = 120); assertEquals(Place.SETTINGS, MainActivity.current?.where); assertNotNull(Ask.now.value); shot("n04-setas")
        phone("text?id=$id&live=1", "192.168."); Thread.sleep(300); assertEquals("192.168.", Ask.now.value?.text)
        log("fim: " + phone("text?id=$id", "192.168.0.77")); Thread.sleep(600)
        assertEquals("192.168.0.77", got); assertEquals(null, Ask.now.value)
        assertTrue("atrasado não cai em outro lugar", "\"ok\":false" in phone("text?id=$id", "tarde"))
        // Sem campo aberto, vira busca.
        home(); log("busca: " + phone("text", "ajustes")); Thread.sleep(900); assertEquals(Place.SEARCH, MainActivity.current?.where); shot("n04-busca")
        // Teclas do celular em qualquer tela do launcher.
        ins.runOnMainSync { ToolsActivity.open(app) }; Thread.sleep(1_800); phone("key?c=$right", ""); phone("key?c=$ok", ""); shot("n04-controle-do-celular", 1_500)
    }

    @Test fun n05_digitar_e_colar_em_outro_aplicativo() {
        helper()
        for (web in listOf(false, true)) {
            log("abre: " + sh("am start -W -n ${app.packageName}.test/com.fglauncher.app.OutroCampo --activity-clear-task --ez pagina $web").trim().replace('\n', ';')); Thread.sleep(3_500)
            if (MainActivity.visible || sh("dumpsys activity activities").lines().none { "ResumedActivity" in it && "OutroCampo" in it }) log("na frente: " + sh("dumpsys activity activities").lines().filter { "ResumedActivity" in it }.joinToString { it.trim() } + "; processo: " + sh("pidof ${app.packageName}.test"))
            val ask = phone("ask?v="); log("campo de fora (página=$web): $ask")
            ins.runOnMainSync { HelperService.instance?.let { h -> log("janelas=${h.getWindows().map { "${it.type}:${it.root?.packageName}" }} ativa=${h.rootInActiveWindow?.packageName} frente=${com.fglauncher.app.remote.Front.now} foco=${h.rootInActiveWindow?.findFocus(1)?.className}") } ?: log("sem assistente") }
            shot("n05-aberto-$web", 200)
            val id = field(ask, "id"); assertTrue("enxerga o campo", id.startsWith("c"))
            log("escreve: " + phone("text?id=$id&live=1", "Cidade de")); Thread.sleep(500)
            log("escreve: " + phone("text?id=$id&live=1", "Cidade de Deus")); Thread.sleep(700)
            val want = if (web) "digitado:Cidade de Deus" else "Cidade de Deus"
            shot("n05-escrito-$web"); assertTrue("escreveu (página=$web)", ui.wait(Until.hasObject(By.textContains(want)), 3_000))
            log("cola: " + phone("clip?paste=1", " 2002 ação")); Thread.sleep(700)
            assertTrue("colou (página=$web)", ui.wait(Until.hasObject(By.textContains("Deus 2002 ação")), 3_000)); shot("n05-colado-$web")
        }
        assertEquals(" 2002 ação", Clip.all.value.first())
        // Pelo painel rápido, com o controle.
        ins.runOnMainSync { HelperService.instance?.togglePanel() }; shot("n05-painel-colar", 2_000)
        ins.runOnMainSync { HelperService.instance?.closePanel() }; Actions.run(hub, "paste"); Thread.sleep(1_500)
        assertTrue("colou pelo painel", ui.wait(Until.hasObject(By.textContains("ação 2002 ação")), 3_000)); shot("n05-colado-painel")
        ins.runOnMainSync { Clip.forget() }
    }

    @Test fun n06_cameras() {
        fun find(host: String, pass: String) = runBlocking { Setup.find("yoosee", "", host, "admin", pass, 1, null) { _, _ -> } }
        val good = find("10.0.2.2:8555", "segredo#1"); log("teimosa udp: $good"); assertTrue(good is Setup.Result.Done)
        val bad = find("10.0.2.2:8555", "errada"); log("senha errada: $bad"); assertTrue(bad is Setup.Result.Fail)
        ins.runOnMainSync { Setup.keep(hub, (good as Setup.Result.Done).let { it.copy(camera = it.camera.copy(name = "Portão")) }) }
        assertEquals("a senha ficou guardada", "segredo#1", hub.store.now.cameras.single().password)
        ins.runOnMainSync { CameraActivity.open(app) }; shot("n06-udp", 14_000); assertTrue("a câmera por UDP não mostrou a imagem: ${leitor.textos()}", leitor.textos().none { "não chegou" in it }); log("caminho: ${hub.store.now.cameras.single().way.ifEmpty { "o primeiro" }}")
        val tcp = find("10.0.2.2:8556", "segredo#1") as Setup.Result.Done
        conf { it.copy(cameras = listOf(tcp.camera.copy(id = "t", name = "Quintal", transport = "auto"))) }; home(); ins.runOnMainSync { CameraActivity.open(app) }; shot("n06-tcp-sem-aviso", 16_000); assertTrue("a câmera por TCP não mostrou a imagem: ${leitor.textos()}", leitor.textos().none { "não chegou" in it })
        log("caminho: ${hub.store.now.cameras.single().way.ifEmpty { "o primeiro" }}")
        conf { it.copy(cameras = listOf(tcp.camera.copy(id = "e", name = "Garagem", url = tcp.camera.url.replace("segredo%231", "errada"), transport = "auto"))) }; home(); ins.runOnMainSync { CameraActivity.open(app) }; shot("n06-senha-recusada", 9_000)
        conf { it.copy(cameras = emptyList()) }; home(); ins.runOnMainSync { CameraActivity.open(app) }; Thread.sleep(2_000); key(ok); shot("n06-adicionar", 9_000)
    }

    @Test fun n07_ferramentas() {
        ins.runOnMainSync { ToolsActivity.open(app) }; shot("n07-ferramentas", 2_500)
        fun tool(id: String, wait: Long = 1_600) { ins.runOnMainSync { ToolsActivity.open(app, id) }; Thread.sleep(wait) }
        tool("calc"); key(ok); key(up, ok, gap = 160); key(right, right, right, gap = 120); key(ok, gap = 160); sh("input text 12"); sh("input keyevent ${KeyEvent.KEYCODE_PERIOD}"); sh("input text 5"); shot("n07-calculadora-conta"); sh("input keyevent ${KeyEvent.KEYCODE_EQUALS}"); shot("n07-calculadora")
        tool("timer"); shot("n07-timer"); key(ok); shot("n07-timer-andando", 1_600); ins.runOnMainSync { com.fglauncher.app.tools.Countdown.start(hub, 1_500) }; shot("n07-timer-fim", 3_200); key(ok); assertEquals(0L, com.fglauncher.app.tools.Countdown.state.value.now())
        tool("convert", 6_000); shot("n07-conversor-moeda"); key(right, right, right, ok); shot("n07-conversor-temperatura")
        tool("calendar"); shot("n07-calendario"); tool("score"); key(ok, ok, right, ok); shot("n07-placar")
        tool("draw"); key(ok); shot("n07-sorteio", 3_500); key(up, right, right, right, ok, gap = 200); key(down, ok); shot("n07-dado", 3_500)
        tool("sounds"); key(right, ok); shot("n07-sons"); ins.runOnMainSync { com.fglauncher.app.tools.Sounds.stop(app) }
        tool("lamp"); key(right); shot("n07-luminaria"); key(back)
    }

    /** Papéis de parede escolhidos para atrapalhar: branco puro, xadrez, verde forte, meio-tom com listras e preto. */
    private fun paredes(): List<Pair<String, String>> {
        val w = 1920; val h = 1080; val p = android.graphics.Paint()
        fun make(name: String, draw: (android.graphics.Canvas) -> Unit): Pair<String, String> { val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888); draw(android.graphics.Canvas(b)); val f = java.io.File(hub.photos.mine, "teste-$name.png"); f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }; return name to f.path }
        return listOf(
            make("branco") { it.drawColor(-1) },
            make("xadrez") { c -> c.drawColor(-1); p.color = 0xFF000000.toInt(); for (x in 0 until 16) for (y in 0 until 9) if ((x + y) % 2 == 0) c.drawRect(x * 120f, y * 120f, x * 120f + 120, y * 120f + 120, p) },
            make("verde") { c -> c.drawColor(0xFF00E040.toInt()); p.color = 0xFFFFE600.toInt(); for (i in 0 until 8) c.drawCircle(i * 280f, 540f + 300 * (i % 2), 130f, p) },
            make("listras") { c -> c.drawColor(0xFF7A8896.toInt()); p.color = 0xFFC9D3DC.toInt(); for (i in 0 until 24) if (i % 2 == 0) c.drawRect(i * 80f, 0f, i * 80f + 80, 1080f, p) },
            make("preto") { it.drawColor(0xFF000000.toInt()) },
        )
    }

    /** O contraste de cada texto com o que ficou atrás dele, medido na própria imagem da tela. */
    private fun contrastes(menos: Set<String> = emptySet()): List<Pair<Double, String>> {
        val all = leitor.pecas().filter { it.texto !in menos }; val shot = ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).takeScreenshot().copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        val root = MainActivity.current?.window?.decorView ?: return emptyList(); val k = shot.width / root.width.toFloat()
        val focus = all.filter { it.foco && it.botao }.map { it.caixa }
        val part = DoubleArray(256) { Math.pow(it / 255.0, 2.2) }
        fun lum(p: Int) = 0.2126 * part[p shr 16 and 255] + 0.7152 * part[p shr 8 and 255] + 0.0722 * part[p and 255]
        return all.filter { a -> !a.botao && a.texto.length > 2 && a.caixa.height in 10f..60f && focus.none { f -> f.overlaps(a.caixa) } }.mapNotNull { a ->
            val x0 = (a.letras.left * k).toInt().coerceIn(0, shot.width - 1); val x1 = (a.letras.right * k).toInt().coerceIn(0, shot.width); val y0 = (a.letras.top * k).toInt().coerceIn(0, shot.height - 1); val y1 = (a.letras.bottom * k).toInt().coerceIn(0, shot.height)
            if (x1 - x0 < 12 || y1 - y0 < 8) return@mapNotNull null
            val px = IntArray((x1 - x0) * (y1 - y0)); shot.getPixels(px, 0, x1 - x0, x0, y0, x1 - x0, y1 - y0)
            val l = DoubleArray(px.size) { lum(px[it]) }.also { it.sort() }
            // A letra ocupa pouco da caixa. A cor dela se sabe; do fundo, vale a parte que mais se aproxima da letra.
            val ink = if (a.clara) l[(l.size * 0.995).toInt()] else l[(l.size * 0.005).toInt()]; val back = if (a.clara) l[(l.size * 0.66).toInt()] else l[(l.size * 0.34).toInt()]
            (maxOf(ink, back) + 0.05) / (minOf(ink, back) + 0.05) to a.texto
        }.sortedBy { it.first }.also { shot.recycle() }
    }

    // Em três partes, para rodarem ao mesmo tempo, cada uma num aparelho.
    @Test fun n08_vidro_liso_e_foto() = vidro("branco", "preto", foto = true)
    @Test fun n08_vidro_xadrez() = vidro("xadrez")
    @Test fun n08_vidro_cores_e_listras() = vidro("verde", "listras")

    private fun vidro(vararg quais: String, foto: Boolean = false) {
        home(); val falhas = ArrayList<String>(); var medidos = 0
        for ((nome, caminho) in paredes().filter { it.first in quais }) {
            ins.runOnMainSync { hub.photos.pin(com.fglauncher.app.data.Photo(caminho, "", "", "", caminho, caminho)) }
            for (luz in listOf(LightMode.DARK, LightMode.LIGHT)) {
                conf { it.withTheme("vidro").copy(light = luz, ambient = AmbientKind.PHOTO, veil = 20, glass = 50) }; Thread.sleep(3_600)
                for (desfoque in listOf(60, 0)) {
                    if (desfoque == 0 && nome != "xadrez" && nome != "listras") continue
                    conf { it.copy(glassBlur = desfoque) }; Thread.sleep(700)
                    for (forca in listOf(10, 40, 70, 100)) {
                        conf { it.copy(glass = forca) }; Thread.sleep(500)
                        fun mede(onde: String, foto: Boolean, menos: Set<String> = emptySet()) {
                            val c = contrastes(menos); medidos += c.size; val pior = c.take(3).joinToString { "%.1f \"%s\"".format(it.first, it.second.take(24)) }
                            log("$nome ${luz.name} desfoque=$desfoque vidro=$forca $onde: ${c.size} textos, piores $pior")
                            c.filter { it.first < 3.0 }.forEach { falhas += "$nome ${luz.name} desfoque=$desfoque vidro=$forca $onde: %.1f \"%s\"".format(it.first, it.second.take(30)) }
                            if (foto) shot("n08-$nome-${luz.name.lowercase()}-$desfoque-$onde-$forca", 0)
                        }
                        val guarda = nome == "xadrez" || nome == "branco" || forca == 100
                        leitor.espera(4_000) { leitor.tem("Abertos recentemente") }; mede("inicio", guarda && forca != 40)
                        ins.runOnMainSync { hub.pending.value = Place.SETTINGS }; leitor.espera(4_000) { !leitor.tem("Abertos recentemente") }; Thread.sleep(700); mede("ajustes", guarda)
                        if (forca == 70) { val atras = leitor.textos().toSet(); ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { close -> Box(Modifier.fillMaxSize(), Alignment.Center) { ClockSheet(hub, close) } }) }; Thread.sleep(1_300); mede("janela", guarda, atras) }
                        ins.runOnMainSync { MainActivity.current?.press(KeyEvent.KEYCODE_HOME) }; Thread.sleep(600)
                    }
                }
            }
        }
        // E sobre uma fotografia de verdade, para olhar.
        if (foto) ins.runOnMainSync { hub.store.edit { it.copy(photoPinned = "", photoSource = "bing", light = LightMode.DARK, glassBlur = 60, glass = 30) } }; if (foto) Thread.sleep(9_000)
        if (foto) for (g in listOf(20, 60, 100)) { conf { it.copy(glass = g) }; shot("n08-foto-$g-inicio", 900); open(Place.SETTINGS); com.fglauncher.app.ui.settings.openAt.value = "aparencia"; key(right, down); shot("n08-foto-$g-ajustes", 900); ins.runOnMainSync { MainActivity.current?.press(KeyEvent.KEYCODE_HOME) }; Thread.sleep(500) }
        hub.photos.mine.listFiles().orEmpty().filter { it.name.startsWith("teste-") }.forEach { it.delete() }
        log("vidro: $medidos textos medidos, ${falhas.size} abaixo do mínimo"); falhas.take(40).forEach { log(it) }
        assertEquals("todo texto se lê", emptyList<String>(), falhas.take(8))
    }

    /** Guarda, numa imagem só, os itens medidos, ampliados, para olhar de perto. */
    private fun folha(nome: String, cortes: List<android.graphics.Bitmap>) {
        if (cortes.isEmpty()) return; val z = 3; val w = 1800; val at = ArrayList<Pair<Int, Int>>(); var x = 12; var y = 12; var tall = 0
        for (b in cortes) { if (x + b.width * z + 12 > w && x > 12) { x = 12; y += tall + 12; tall = 0 }; at += x to y; x += b.width * z + 12; tall = maxOf(tall, b.height * z) }
        val out = android.graphics.Bitmap.createBitmap(w, y + tall + 12, android.graphics.Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(out); c.drawColor(0xFF808080.toInt())
        cortes.forEachIndexed { i, b -> val (l, t) = at[i]; c.drawBitmap(b, null, android.graphics.Rect(l, t, l + b.width * z, t + b.height * z), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }
        val pipes = ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommandRw("dd of=/data/local/tmp/telas/$nome.png")
        ParcelFileDescriptor.AutoCloseOutputStream(pipes[1]).use { out.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }; ParcelFileDescriptor.AutoCloseInputStream(pipes[0]).use { it.readBytes() }; out.recycle()
    }

    /** Dá o foco a tudo o que está à mostra, um por um, e mede a letra de cada item que se pinta de cor cheia. */
    private fun varre(onde: String, falhas: MutableList<String>, guarda: Boolean, limite: Int = 40, minimo: Int = 0, menos: Set<String> = emptySet()): Int {
        val vistos = HashSet<String>(); val cortes = ArrayList<android.graphics.Bitmap>(); var n = 0; var pior = 1.0; var fraco = 99.0; var itens = 0
        while (vistos.size < limite) {
            val t = leitor.pecas().filter { it.botao && it.texto.isNotBlank() }.map { it.texto }.firstOrNull { it !in vistos && it !in menos } ?: break; vistos += t
            if (!leitor.focar(t)) continue; Thread.sleep(420)
            var r = leitor.realce() ?: continue
            if (r.letras.any { !it.limpa }) { Thread.sleep(600); r = leitor.realce() ?: continue }
            itens++; n += r.letras.size; r.letras.forEach { pior = maxOf(pior, it.contorno); fraco = minOf(fraco, it.contraste) }
            r.letras.filter { !it.limpa }.forEach { falhas += "$onde: $it" }
            if (guarda) cortes += r.recorte
        }
        log("realce $onde: $itens itens, $n textos, contorno até %.2f, contraste desde %.1f".format(pior, fraco)); folha("n22-$onde", cortes)
        if (itens < minimo) falhas += "$onde: só $itens itens medidos, de $minimo"
        return n
    }

    // A tela inicial sobre fotografias, no escuro e no claro, com destaques claros, médios e escuros e com mais ou menos vidro.
    @Test fun n22_realce_no_escuro() = realces(LightMode.DARK, "mata", "pitanga", "grafite")
    @Test fun n22_realce_no_claro() = realces(LightMode.LIGHT, "mata", "ipe", "grafite")

    private fun realces(luz: LightMode, vararg temas: String) {
        home(); val falhas = ArrayList<String>(); var n = 0; val fotos = paredes().filter { it.first in listOf("branco", "preto", "xadrez") }
        for ((nome, caminho) in fotos) {
            ins.runOnMainSync { hub.photos.pin(com.fglauncher.app.data.Photo(caminho, "", "", "", caminho, caminho)) }
            temas.forEachIndexed { i, tema ->
                conf { it.withTheme(tema).copy(light = luz, ambient = AmbientKind.PHOTO, veil = 20, glass = 0) }; Thread.sleep(3_200)
                for (vidro in if (i == 0) listOf(0, 50, 100) else listOf(50)) { conf { it.copy(glass = vidro) }; Thread.sleep(600); n += varre("$nome-${luz.name.lowercase()}-$tema-$vidro", falhas, i == 0 || nome == "xadrez", 26, 14) }
            }
        }
        hub.photos.mine.listFiles().orEmpty().filter { it.name.startsWith("teste-") }.forEach { it.delete() }
        log("realce: $n textos medidos, ${falhas.size} com defeito"); falhas.take(40).forEach { log(it) }
        assertTrue("mediu a tela inicial: $n", n > 100); assertEquals("a letra sobre o realce está limpa", emptyList<String>(), falhas.take(8))
    }

    /** As outras telas e as janelas: abas, botões, menus, listas e teclado, no escuro e no claro. */
    @Test fun n22_realce_telas_no_escuro() = telas(LightMode.DARK)
    @Test fun n22_realce_telas_no_claro() = telas(LightMode.LIGHT)

    private fun telas(luz: LightMode) {
        home(); val falhas = ArrayList<String>(); var n = 0
        for (vidro in listOf(0, 100)) {
            conf { it.withTheme("mata").copy(light = luz, glass = vidro) }; Thread.sleep(1_800); val m = "${luz.name.lowercase()}-$vidro"
            // Com uma janela aberta, os itens da tela de baixo continuam lá, e não contam.
            fun atras() = leitor.pecas().filter { it.botao }.map { it.texto }.toSet()
            for (p in listOf(Place.APPS, Place.SEARCH, Place.AMBIENT)) { open(p); n += varre("$m-${p.name.lowercase()}", falhas, true, 16); ins.runOnMainSync { MainActivity.current?.press(KeyEvent.KEYCODE_HOME) }; Thread.sleep(700) }
            for (s in listOf("inicio", "aparencia", "controle")) { com.fglauncher.app.ui.settings.openAt.value = s; open(Place.SETTINGS); n += varre("$m-ajustes-$s", falhas, true, 26); ins.runOnMainSync { MainActivity.current?.press(KeyEvent.KEYCODE_HOME) }; Thread.sleep(700) }
            var fundo = atras(); open(Place.CENTRAL); n += varre("$m-central", falhas, true, 12, 2, fundo); ins.runOnMainSync { MainActivity.current?.press(KeyEvent.KEYCODE_HOME) }; Thread.sleep(700)
            fundo = atras(); sh("input keyevent --longpress $ok"); Thread.sleep(1_200); n += varre("$m-menu", falhas, true, 12, 3, fundo); key(back); Thread.sleep(500)
            fundo = atras(); ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { close -> Box(Modifier.fillMaxSize(), Alignment.Center) { ClockSheet(hub, close) } }) }; Thread.sleep(1_300); n += varre("$m-janela", falhas, true, 12, 3, fundo); ins.runOnMainSync { MainActivity.current?.press(KeyEvent.KEYCODE_HOME) }; Thread.sleep(700)
        }
        log("realce: $n textos medidos, ${falhas.size} com defeito"); falhas.take(40).forEach { log(it) }
        assertTrue("mediu as telas: $n", n > 100); assertEquals("a letra sobre o realce está limpa", emptyList<String>(), falhas.take(8))
    }

    /** O foco vai de um atalho ao outro bem devagar. Em volta da letra, a cor tem de ir de uma à outra sem voltar atrás: voltar seria piscar. */
    @Test fun n22_realce_sem_piscar() {
        home(); val falhas = ArrayList<String>(); val d = app.resources.displayMetrics.density
        for ((nome, caminho) in paredes().filter { it.first == "branco" || it.first == "preto" }) for (luz in listOf(LightMode.DARK, LightMode.LIGHT)) {
            ins.runOnMainSync { hub.photos.pin(com.fglauncher.app.data.Photo(caminho, "", "", "", caminho, caminho)) }
            // Poucos atalhos e poucas fileiras: nada rola, e os dois itens ficam parados onde estão.
            conf { it.withTheme("mata").copy(light = luz, ambient = AmbientKind.PHOTO, veil = 20, glass = 50, shortcuts = listOf("search", "sleep", "warm", "speed"), rows = it.rows.filter { r -> r.id == "favorites" || r.id == "shortcuts" }) }; Thread.sleep(3_200)
            val (um, outro) = hub.store.now.shortcuts.drop(1).take(2).map { Actions.info(hub, it).title }
            assertTrue("há o atalho $um: ${leitor.textos()}", leitor.focar(um)); Thread.sleep(900); assertTrue(leitor.focar(outro)); Thread.sleep(900); assertTrue(leitor.focar(um)); Thread.sleep(900)
            fun item(t: String) = leitor.pecas().first { it.botao && it.texto == t }.caixa.let { intArrayOf(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt()) }
            fun letra(t: String) = leitor.pecas().first { !it.botao && it.texto == t }.letras.let { intArrayOf(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt()) }
            val antes = leitor.imagem()!!; val w = antes.second; val filme = ArrayList<IntArray>(); filme += antes.first
            ins.runOnMainSync { com.fglauncher.app.ui.kit.Pulse.pace = 14f }; leitor.focar(outro)
            val end = System.currentTimeMillis() + 6_000; while (System.currentTimeMillis() < end) filme += leitor.imagem()!!.first
            ins.runOnMainSync { com.fglauncher.app.ui.kit.Pulse.pace = 1f }; Thread.sleep(900); filme += leitor.imagem()!!.first
            for ((t, pronta) in listOf(outro to filme.last(), um to filme.first())) {
                val v = Tinta.volta(filme, pronta, w, item(t), letra(t), d); val sobe = v.last() > v.first(); var alto = v.first(); var volta = 0.0
                for (x in v) { volta = maxOf(volta, if (sobe) alto - x else x - alto); alto = if (sobe) maxOf(alto, x) else minOf(alto, x) }
                log("troca $nome ${luz.name} \"$t\": ${v.size} imagens, ${v.joinToString(" ") { "%.2f".format(it) }}, volta %.3f".format(volta)); if (volta > 0.04 || v.size < 8) falhas += "$nome ${luz.name} $t: volta %.3f em ${v.size}".format(volta)
            }
            val i = item(um); val j = item(outro); val passo = (filme.size / 12).coerceAtLeast(1)
            folha("n22-troca-$nome-${luz.name.lowercase()}", filme.filterIndexed { k, _ -> k % passo == 0 }.map { android.graphics.Bitmap.createBitmap(it, i[1] * w + i[0], w, j[2] - i[0], i[3] - i[1], android.graphics.Bitmap.Config.ARGB_8888) })
        }
        hub.photos.mine.listFiles().orEmpty().filter { it.name.startsWith("teste-") }.forEach { it.delete() }
        assertEquals("a troca de cor não pisca", emptyList<String>(), falhas)
    }

    @Test fun n09_fundos_e_temas() {
        home(); for (t in listOf("pequi", "jatoba")) for (l in listOf(LightMode.DARK, LightMode.LIGHT)) { conf { it.withTheme(t).copy(light = l) }; shot("n09-$t-${l.name.lowercase()}", 2_500) }
        conf { it.withTheme("cafe").copy(light = LightMode.DARK) }
        open(Place.AMBIENT); shot("n09-fotografias", 9_000); key(right); shot("n09-fundos", 3_000); key(right); shot("n09-aereos", 5_000); key(back)
        for (s in com.fglauncher.app.data.PhotoRepo.sources.map { it.id }) runBlocking { val r = runCatching { hub.photos.page(s, "", 0) }; log("acervo $s: ${r.getOrNull()?.size ?: r.exceptionOrNull()}"); r.getOrNull()?.firstOrNull()?.let { p -> val f = runCatching { hub.photos.file(p)?.length() }; log("imagem $s: ${f.getOrNull() ?: f.exceptionOrNull()}") } }
        runBlocking { log("comunidades: " + runCatching { hub.photos.communities("landscape").take(4) }.getOrElse { it.toString() }) }
        conf { it.copy(calmStyle = AmbientKind.AERIAL, aerialSources = setOf("apple"), aerialQuality = "1080p") }; ins.runOnMainSync { hub.events.tryEmit(UiEvent.Calm) }; shot("n09-apple", 26_000); key(back)
    }

    @Test fun n10_enderecos_escondidos() {
        home(); open(Place.PHONE); shot("n10-celular", 1_800); key(back)
        com.fglauncher.app.ui.settings.openAt.value = "rede"; open(Place.SETTINGS); shot("n10-rede", 1_500)
        conf { it.copy(hideAddresses = 2) }; key(back); open(Place.PHONE); shot("n10-celular-qr", 1_500); key(back)
    }

    @Test fun n11_musica() {
        sh("appops set ${app.packageName} MANAGE_EXTERNAL_STORAGE allow")
        repeat(20) { if (java.io.File("/sdcard/Midia").listFiles().isNullOrEmpty()) Thread.sleep(300) }
        val music = java.io.File("/sdcard/Midia").listFiles().orEmpty().filter { it.extension == "mp3" }.map { it.path }.sorted(); log("musicas=${music.size}")
        ins.runOnMainSync { com.fglauncher.app.ui.PlayerActivity.play(app, com.fglauncher.app.files.FileKind.MUSIC, music, 0) }
        shot("n11-musica-1", 5_000); shot("n11-musica-2", 400); shot("n11-musica-3", 400); key(KeyEvent.KEYCODE_MEDIA_NEXT); shot("n11-musica-outra", 5_000); assertTrue("o botão de próxima muda a música: ${leitor.textos()}", leitor.tem("2 de 3")); key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); assertTrue("o botão de tocar pausa", leitor.espera { leitor.tem("Tocar") }); key(back)
    }

    @Test fun n12_jogos() {
        val c = Controle(ins); val book = com.fglauncher.app.games.GameBook; book.open(app)
        fun jogo(id: String, wait: Long = 1_800) { val t0 = System.currentTimeMillis(); ins.runOnMainSync { ToolsActivity.open(app, id) }; leitor.espera(9_000) { com.fglauncher.app.remote.Front.now is ToolsActivity && leitor.foco() != null || id == "tucano" }; log("$id abriu em ${System.currentTimeMillis() - t0} ms"); Thread.sleep(wait) }
        fun nota(chave: String, v: String) { ins.runOnMainSync { book.put(chave, v) } }
        // A prateleira: chega-se por um atalho, e as setas passam por tudo.
        home(); jogo("games", 600); assertTrue("foco num jogo: ${leitor.foco()}", "| 2048 |" in leitor.foco()?.texto.orEmpty()); shot("n12-prateleira", 300)
        c.aperta(right); Thread.sleep(300); assertTrue(leitor.foco()?.texto.orEmpty().startsWith("Voo do tucano")); c.aperta(right); Thread.sleep(300); assertTrue(leitor.foco()?.texto.orEmpty().startsWith("Ladrilhos")); shot("n12-prateleira-ladrilhos", 500)
        c.aperta(up); Thread.sleep(300); log("em cima: ${leitor.foco()}"); assertTrue("as abas alcançam", leitor.foco()?.texto in setOf("Jogos", "Ferramentas"))

        // 2048
        c.aperta(down); Thread.sleep(300); c.aperta(left, left); c.aperta(ok); Thread.sleep(1_200); assertTrue(leitor.tem("Junte os números iguais")); shot("n12-2048-comeco", 200)
        for (i in 0 until 60) { c.aperta(listOf(left, down, right, down)[i % 4], gap = 95); if (i == 37) shot("n12-2048-meio", 60) }
        val antes = book.text("2048-partida"); shot("n12-2048-depois", 300); c.aperta(ok, hold = 900, gap = 500); assertTrue("segurar OK desfaz", book.text("2048-partida") != antes)
        c.aperta(ok); Thread.sleep(700); assertTrue(leitor.tem("Desfazer o último lance")); shot("n12-2048-menu", 200); c.aperta(back); Thread.sleep(500); assertTrue("volta ao tabuleiro", !leitor.tem("Desfazer o último lance"))
        c.aperta(back); Thread.sleep(900); assertTrue("volta à prateleira no jogo de antes: ${leitor.foco()}", "| 2048 |" in leitor.foco()?.texto.orEmpty())
        nota("2048-partida", "18200;1024,512,256,128,1024,64,32,16,2,4,8,4,0,0,2,0"); c.aperta(ok); Thread.sleep(1_200); c.aperta(down); shot("n12-2048-vitoria", 900); assertTrue("chegou a 2048", ",2048" in book.text("2048-partida") || ";2048" in book.text("2048-partida")); c.aperta(back)
        nota("2048-partida", "900;2,4,8,16,32,64,128,256,8,16,512,1024,32,64,128,0"); jogo("2048"); c.aperta(right, gap = 2_200); log("fim do 2048: ${book.text("2048-partida")}, ${leitor.textos().filter { it.isNotBlank() }.take(9)}"); shot("n12-2048-fim", 300); c.aperta(back); c.aperta(back); Thread.sleep(500)

        // Tucano: um piloto automático joga, para ver o cenário mudar.
        val sozinho = { f: com.fglauncher.app.games.Flight -> val g = f.gates.firstOrNull { it.x > 235f }; f.y > (if (g == null) 250f else (g.top + g.foot) / 2 + 26f) && f.speedY > -60f }
        jogo("tucano", 3_500); shot("n12-tucano-pronto", 100); c.aperta(ok); com.fglauncher.app.ui.games.pilot = sozinho
        shot("n12-tucano-1", 6_000); shot("n12-tucano-2", 6_000); c.aperta(back, gap = 500); assertTrue("Voltar pausa", leitor.tem("Pausado")); shot("n12-tucano-pausa", 100); c.aperta(ok); shot("n12-tucano-3", 11_000); shot("n12-tucano-4", 12_000)
        com.fglauncher.app.ui.games.pilot = null; assertTrue("caiu", leitor.espera(8_000) { leitor.tem("OK voa de novo") }); shot("n12-tucano-queda", 300); log("recorde ${book.number("tucano")}, pequis ${book.number("pequis")}, ${leitor.textos().filter { it.isNotBlank() }}"); assertTrue(book.number("tucano") > 5 && book.number("pequis") > 0)
        c.aperta(right, gap = 400); shot("n12-tucano-chapeu", 200); Thread.sleep(600); c.aperta(ok, gap = 500); assertTrue("começa de novo", leitor.tem("OK bate as asas")); c.aperta(back); assertTrue("quem veio por um atalho volta para onde estava", leitor.espera(4_000) { com.fglauncher.app.remote.Front.now !is ToolsActivity && leitor.foco() != null })
        jogo("games", 300); assertTrue(leitor.foco()?.texto.orEmpty().contains("2048"))

        // Ladrilhos
        nota("ladrilhos-partida", ""); jogo("ladrilhos"); shot("n12-ladrilhos-comeco", 200)
        c.aperta(down, gap = 300); c.aperta(ok, gap = 500); assertTrue("pegou a peça", leitor.tem("OK assenta")); c.aperta(left, left, down, down, down, down, down, gap = 90); shot("n12-ladrilhos-na-mao", 200); c.aperta(ok, gap = 500); assertTrue("assentou", !leitor.tem("OK assenta"))
        c.aperta(ok, gap = 400); c.aperta(ok, hold = 900, gap = 400); shot("n12-ladrilhos-girada", 200); c.aperta(back, gap = 500); assertTrue("Voltar devolve", leitor.tem("OK pega a peça"))
        nota("ladrilhos-partida", "120,5,1,1;1111111022334400220303041111000100000000003300000044000000550000;0.0.1,3.0.2,5.0.4"); jogo("calc", 900); jogo("ladrilhos"); c.aperta(ok, gap = 300); for (i in 0..7) c.aperta(up, right, gap = 60); shot("n12-ladrilhos-quase", 200); c.aperta(ok, gap = 60); shot("n12-ladrilhos-pronta", 60); shot("n12-ladrilhos-depois", 900)
        log("ladrilhos: ${book.text("ladrilhos-partida")} ${leitor.textos().filter { it.isNotBlank() }.take(14)}"); assertTrue("ganhou troca e pontos", leitor.tem("Você ganhou uma troca"))
        c.aperta(right, right, gap = 200); shot("n12-ladrilhos-troca", 200); c.aperta(ok, gap = 500); assertTrue("trocou", leitor.tem("Peças novas na mão")); c.aperta(back)
        c.close()
    }

    /** Numa TV que entrega uma tela de 4K, como a C6K, tudo passa por uma superfície menor, inclusive os jogos. O aparelho já liga assim. */
    @Test fun n15_quatro_k() {
        val c = Controle(ins); com.fglauncher.app.games.GameBook.open(app); home(); val m = app.resources.displayMetrics; log("tela de ${m.widthPixels}x${m.heightPixels}, densidade ${m.density}: ${sh("wm size").trim().replace('\n', ' ')}, desenho em ${(MainActivity.current?.window?.decorView?.findViewWithTag<android.view.View>("palco") as? com.fglauncher.app.ui.kit.Palco)?.width1}")
        assertEquals("a tela é de 4K", 3840, m.widthPixels)
        // Este aparelho emulado tem tela de toque: a primeira seta avisa que agora é o controle.
        leitor.espera(6_000) { leitor.pecas().isNotEmpty() }; c.aperta(down); val achou = leitor.espera(9_000) { leitor.foco() != null }; shot("n15-inicio", 2_000); assertTrue("foco no início: ${leitor.textos().take(9)}, janela na frente: ${sh("dumpsys window displays").lineSequence().firstOrNull { "mCurrentFocus" in it }?.trim()}", achou)
        fun jogo(id: String) { ins.runOnMainSync { ToolsActivity.open(app, id) }; leitor.espera(15_000) { com.fglauncher.app.remote.Front.now is ToolsActivity && (leitor.foco() != null || id == "tucano") } }
        jogo("games"); shot("n15-jogos", 1_500); c.aperta(right, ok, gap = 600); leitor.espera(9_000) { leitor.tem("OK bate as asas") }; shot("n15-tucano-pronto", 1_500); c.aperta(ok)
        com.fglauncher.app.ui.games.pilot = { f -> val g = f.gates.firstOrNull { it.x > 235f }; f.y > (if (g == null) 250f else (g.top + g.foot) / 2 + 26f) && f.speedY > -60f }; shot("n15-tucano", 5_000); com.fglauncher.app.ui.games.pilot = null
        c.aperta(back, gap = 700); c.aperta(back, gap = 700); jogo("ladrilhos"); shot("n15-ladrilhos", 1_500); assertTrue("ladrilhos na tela", leitor.tem("Complete fileiras e colunas"))
        home(); assertTrue("o início segue vivo depois do jogo", leitor.espera(9_000) { leitor.foco() != null }); shot("n15-inicio-depois", 2_000); open(Place.SETTINGS); shot("n15-ajustes", 2_000); assertTrue(leitor.espera(5_000) { leitor.foco() != null }); c.close()
    }

    /** Nenhum idioma corta letra nas telas que não rolam: ferramentas, jogos, escolha do relógio e primeiro uso. */
    @Test fun n16_idiomas() {
        com.fglauncher.app.games.GameBook.open(app); val falhas = ArrayList<String>(); var vistas = 0
        fun confere(onde: String, espera: Long) {
            Thread.sleep(espera); vistas++
            val ruins = leitor.cortados().filter { Regex("\\p{L}").containsMatchIn(it.substringBeforeLast(" (")) }
            if (ruins.isNotEmpty()) { falhas += "$onde: $ruins"; sh("timeout 20 screencap -p /data/local/tmp/telas/n16-$onde.png") }
        }
        for (l in I18n.available(app).filter { it.base == null }) {
            conf { it.copy(language = l.tag) }; home(); confere("${l.tag}-inicio", 500)
            for (x in listOf("", "calc", "timer", "convert", "calendar", "score", "draw", "sounds", "games", "2048", "tucano", "ladrilhos")) { ins.runOnMainSync { ToolsActivity.open(app, x) }; confere("${l.tag}-${x.ifEmpty { "ferramentas" }}", 900) }
            key(ok); confere("${l.tag}-ladrilhos-na-mao", 400); home()
            ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { close -> Box(Modifier.fillMaxSize(), Alignment.Center) { ClockSheet(hub, close) } }) }; confere("${l.tag}-relogio", 1_200); key(back)
            conf { Config(language = l.tag, favorites = TelasTest.apps.map { a -> a.pkg }.take(6), clickSound = false) }; home(); confere("${l.tag}-boas-vindas", 700); key(ok); confere("${l.tag}-favoritos", 700); key(ok); confere("${l.tag}-permissoes", 700)
            conf { TelasTest.start }
        }
        log("telas conferidas em todos os idiomas: $vistas, com letra cortada: ${falhas.size}"); falhas.forEach { log("cortada: $it") }
        assertEquals("letra cortada", emptyList<String>(), falhas)
    }

    /** Janelas com uma lista em cima e botões embaixo: só com as setas, chega-se a todos os botões. */
    @Test fun n17_botoes_do_pe() {
        val c = Controle(ins); val falhas = ArrayList<String>()
        fun foco() = leitor.foco()?.texto.orEmpty()
        fun janela(nome: String, pe: List<String>, antes: () -> Unit = {}, content: @androidx.compose.runtime.Composable (() -> Unit) -> Unit) {
            home(); ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { close -> Box(Modifier.fillMaxSize(), Alignment.Center) { content(close) } }) }; Thread.sleep(1_500); antes()
            leitor.espera(6_000) { leitor.tem(pe.last()) && leitor.foco() != null }
            val caminho = arrayListOf(foco()); var parado = 0
            while (foco() !in pe && caminho.size < 45 && parado < 3) { c.aperta(down, gap = 230); foco().let { if (it == caminho.last()) parado++ else parado = 0; caminho += it } }
            val chegou = LinkedHashSet<String>(); fun nota() { foco().let { if (it in pe) chegou += it } }
            nota(); repeat(4) { c.aperta(left); nota() }; repeat(5) { c.aperta(right); nota() }
            log("pé de $nome: chegou a $chegou, passando por ${caminho.map { it.substringBefore(" | ").take(22) }}")
            if (nome.startsWith("Botões") && caminho.last() != "Novo botão") falhas += "$nome: a seta para baixo cai em \"${caminho.last()}\", e não em \"Novo botão\""
            (pe - chegou).forEach { falhas += "$nome: não chega a \"$it\"" }; if (chegou.size < pe.size) shot("n17-${nome.replace(' ', '-').replace(",", "")}", 0)
            c.aperta(back, back, gap = 400)
        }
        val macro = com.fglauncher.app.core.Macro("m1", "Noite de filme", listOf("panel", "last"))
        val muitas = listOf(KeyEvent.KEYCODE_PROG_RED, KeyEvent.KEYCODE_PROG_GREEN, KeyEvent.KEYCODE_PROG_BLUE, KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_CHANNEL_UP).map { com.fglauncher.app.core.ButtonRule(it, com.fglauncher.app.core.Press.LONG, "panel") }
        fun botoes(como: String) {
            conf { it.copy(buttons = emptyList()) }; janela("Botões, $como", listOf("Novo botão", "Fechar")) { close -> com.fglauncher.app.ui.settings.ButtonsEditor(hub, close) }
            conf { it.copy(buttons = muitas) }; janela("Botões com regras, $como", listOf("Novo botão", "Fechar")) { close -> com.fglauncher.app.ui.settings.ButtonsEditor(hub, close) }
            conf { it.copy(buttons = emptyList()) }
        }
        sh("settings delete secure enabled_accessibility_services"); ins.runOnMainSync { hub.tv.refresh() }; botoes("assistente desligado")
        janela("Fileiras", listOf("Criar um grupo", "Pronto")) { close -> com.fglauncher.app.ui.settings.RowsEditor(hub, close) }
        janela("Blocos do painel", listOf("Adicionar", "Pronto")) { close -> com.fglauncher.app.ui.settings.ListEditor(hub, close, "Blocos do painel rápido", { it.panel }) { k, l -> k.copy(panel = l) } }
        janela("Lista vazia", listOf("Adicionar", "Pronto")) { close -> com.fglauncher.app.ui.settings.ListEditor(hub, close, "Lista vazia", { emptyList() }) { k, _ -> k } }
        conf { it.copy(macros = emptyList()) }; janela("Macros vazias", listOf("Criar macro", "Fechar")) { close -> com.fglauncher.app.ui.settings.MacrosEditor(hub, close) }
        conf { it.copy(macros = listOf(macro)) }; janela("Macros", listOf("Criar macro", "Fechar")) { close -> com.fglauncher.app.ui.settings.MacrosEditor(hub, close) }
        janela("Passos da macro", listOf("Adicionar passo", "Testar", "Pronto"), antes = { c.aperta(ok); Thread.sleep(1_200) }) { close -> com.fglauncher.app.ui.settings.MacrosEditor(hub, close) }
        conf { it.copy(macros = emptyList()) }
        janela("Permissões", listOf("Fechar")) { close -> com.fglauncher.app.ui.settings.PermissionsSheet(hub, close) }
        janela("Wi-Fi", listOf("Fechar")) { close -> com.fglauncher.app.ui.settings.WifiSheet(hub, close) }
        janela("DNS", listOf("Fechar")) { close -> com.fglauncher.app.ui.settings.DnsSheet(hub, close) { } }
        janela("Bluetooth", listOf("Ajustes originais", "Fechar")) { close -> com.fglauncher.app.ui.settings.BluetoothSheet(hub, close) }
        janela("Tempo de tela", listOf("Hoje", "7 dias", "30 dias", "Fechar")) { close -> com.fglauncher.app.ui.settings.ScreenTime(hub, close) }
        janela("FG Cine", listOf("Fechar")) { close -> com.fglauncher.app.ui.CineSheet(hub, close) }
        helper(); botoes("assistente ligado"); c.close()
        log("janelas com pé: ${falhas.size} falhas"); assertEquals("botões que o controle não alcança", emptyList<String>(), falhas)
    }

    /** "Novo botão" do começo ao fim, só com o controle. Sem o assistente, ele explica, ajuda a ligar e segue; com ele, vai direto. */
    @Test fun n18_novo_botao() {
        val c = Controle(ins); val falhas = ArrayList<String>(); val vermelho = KeyEvent.KEYCODE_PROG_RED; var caso = ""
        fun foco() = leitor.foco()?.texto.orEmpty()
        fun ve(texto: String, ms: Long = 7_000): Boolean = leitor.espera(ms) { leitor.tem(texto) }.also { if (!it) { falhas += "$caso: não apareceu \"$texto\"; na tela: ${leitor.textos().filter { x -> x.isNotBlank() }.take(8)}"; shot("n18-falha-${falhas.size}", 0) } }
        // Numa TV emulada engasgada, a leitura pode atrasar e a seta passar do ponto: chegando ao fim, volta devagar.
        fun desce(ate: String) { for (i in 1..26) { if (foco().startsWith(ate)) return; c.aperta(down, gap = 230) }; for (i in 1..26) { if (foco().startsWith(ate)) return; c.aperta(up, gap = 420) }; falhas += "$caso: as setas não chegam a \"$ate\"; o foco parou em \"${foco()}\""; shot("n18-falha-${falhas.size}", 0) }
        // Com licença, o launcher religa o assistente sozinho quando algo o desliga. Aqui ele precisa continuar desligado.
        fun desliga() { conf { it.copy(helperKeep = false) }; sh("settings delete secure enabled_accessibility_services"); repeat(30) { if (HelperService.instance != null) Thread.sleep(200) }; ins.runOnMainSync { hub.tv.askedHelper = false; hub.tv.refresh() } }
        fun liga() { sh("appops set ${app.packageName} ACCESS_RESTRICTED_SETTINGS allow"); sh("settings put secure enabled_accessibility_services ${app.packageName}/com.fglauncher.app.system.HelperService"); sh("settings put secure accessibility_enabled 1") }
        fun regras() = hub.store.now.buttons
        fun abre(nome: String) { caso = nome; conf { it.copy(buttons = emptyList()) }; home(); com.fglauncher.app.ui.settings.openAt.value = "controle"; open(Place.SETTINGS); leitor.espera(9_000) { foco().startsWith("Controle e botões") }; Thread.sleep(400); c.aperta(right, gap = 500); repeat(9) { c.aperta(up, gap = 130) }; desce("Remapear botões"); c.aperta(ok); ve("Ideias prontas"); Thread.sleep(900) }
        fun escolhe() {
            if (!ve("Aperte o botão do controle", 12_000)) return; shot("n18-aperte", 400); c.aperta(vermelho); if (!ve("Que toque deve acionar?")) return; shot("n18-toque", 400)
            c.aperta(ok); if (!ve("O que deve acontecer?")) return; Thread.sleep(900); c.aperta(down, gap = 400); c.aperta(ok)
            if (!leitor.espera(5_000) { regras().any { it.key == vermelho } }) falhas += "$caso: o botão não ficou guardado: ${regras()}"; Thread.sleep(700); shot("n18-pronto", 0); log("$caso: guardou ${regras()}; foco de volta em ${foco()}")
        }
        // 1. Sem o assistente e sem licença para ligar daqui: a TV abre a tela dela, a pessoa vira a chave, e o launcher volta sozinho para continuar.
        desliga(); abre("desligado, pela tela da TV"); shot("n18-janela", 0); desce("Novo botão"); shot("n18-no-botao", 300); c.aperta(ok); ve("Falta ligar o assistente do controle"); Thread.sleep(700)
        if (foco() != "Ligar agora") falhas += "$caso: o foco começa em ${foco()}"; shot("n18-explica", 0); c.aperta(ok)
        repeat(30) { if (MainActivity.visible) Thread.sleep(200) }; if (MainActivity.visible) falhas += "$caso: a tela da TV não abriu"; Thread.sleep(2_500); shot("n18-tela-da-tv", 0); liga()
        repeat(60) { if (!MainActivity.visible) Thread.sleep(200) }; if (!MainActivity.visible) falhas += "$caso: o launcher não voltou sozinho"; escolhe()
        // 2. Uma ideia pronta também não pode ser guardada sem funcionar. Recusar não guarda nada; aceitar liga na hora, com licença, e guarda.
        desliga(); abre("desligado, ideia pronta"); c.aperta(ok); ve("Falta ligar o assistente do controle"); Thread.sleep(700); c.aperta(right, gap = 400); c.aperta(ok); Thread.sleep(900); if (regras().isNotEmpty()) falhas += "$caso: guardou uma regra que não funciona"
        sh("pm grant ${app.packageName} android.permission.WRITE_SECURE_SETTINGS"); ins.runOnMainSync { hub.tv.refresh() }
        c.aperta(ok); ve("Falta ligar o assistente do controle"); Thread.sleep(700); c.aperta(ok); if (!leitor.espera(9_000) { regras().size == 1 }) falhas += "$caso: ligou e não guardou"; log("$caso: ${regras()}")
        // 3. Com licença: liga na hora e já pede o botão.
        desliga(); abre("desligado, com licença"); desce("Novo botão"); c.aperta(ok); ve("Falta ligar o assistente do controle"); Thread.sleep(700); c.aperta(ok); escolhe()
        // 4. Com o assistente ligado, vai direto.
        abre("ligado"); desce("Novo botão"); c.aperta(ok); escolhe(); c.close()
        log("novo botão: ${falhas.size} falhas"); falhas.forEach { log("falha: $it") }; assertEquals("novo botão", emptyList<String>(), falhas)
    }

    /** Uma janela aberta por cima de outra assume o controle na hora, e devolve o foco ao item certo quando fecha, mesmo numa TV engasgada. */
    @Test fun n20_janela_sobre_janela() {
        helper(); val c = Controle(ins); val falhas = ArrayList<String>(); var caso = ""
        fun foco() = leitor.foco()?.texto.orEmpty()
        fun botoes() = leitor.pecas().filter { it.botao }.map { it.texto }.toSet()
        fun falha(o: String) { falhas += "$caso: $o"; log("falha em $caso: $o"); shot("n20-falha-${falhas.size}", 0) }
        fun espera(onde: String, ms: Long = 6_000): Boolean = leitor.espera(ms) { foco().startsWith(onde) }.also { if (!it) falha("esperava o foco em \"$onde\", e ele está em \"${foco()}\"") }
        fun desce(ate: String): Boolean { for (i in 1..30) { if (foco().startsWith(ate)) return true; c.aperta(down, gap = 200) }; falha("as setas não chegam a \"$ate\"; o foco está em \"${foco()}\""); return false }
        /** Aperta, e o foco precisa ir para algo que não existia antes: a janela nova. As setas continuam nela, e Voltar devolve ao item de antes. */
        fun porCima(nome: String, fica: Boolean = false, segura: Long = 40) {
            caso = nome; val antes = botoes(); val item = foco(); c.aperta(ok, hold = segura, gap = 150)
            if (!leitor.espera(6_000) { foco().let { it.isNotEmpty() && it !in antes } }) return falha("abriu, mas o controle continua atrás, em \"${foco()}\"")
            repeat(2) { c.aperta(down, gap = 200); foco().let { if (it in antes || it.isEmpty()) falha("a seta foi parar em \"$it\", atrás da janela") } }
            log("$nome: o controle foi para \"${foco()}\""); if (fica) return
            c.aperta(back, gap = 500); if (!leitor.espera(4_000) { foco() == item }) falha("ao fechar, o foco foi para \"${foco()}\", e não voltou a \"$item\"")
        }
        fun mostra(content: @androidx.compose.runtime.Composable (() -> Unit) -> Unit) { home(); ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { close -> Box(Modifier.fillMaxSize(), Alignment.Center) { content(close) } }) }; Thread.sleep(1_600) }
        fun regra() = hub.store.now.buttons.firstOrNull()
        val linha = "Início, segurar"; val opcoes = listOf("Trocar a ação", "Trocar o tipo de toque", "Valer só em um aplicativo", "Remover")

        // O caso do Fernando: põe uma ideia pronta, abre, passa por todas as opções, usa cada uma e remove.
        fun remapear(como: String) {
            caso = como; conf { it.copy(buttons = emptyList()) }; mostra { close -> com.fglauncher.app.ui.settings.ButtonsEditor(hub, close) }
            espera("Segurar Início", 9_000); c.aperta(ok, gap = 700); if (!leitor.espera(4_000) { regra() != null }) return falha("a ideia pronta não foi guardada"); for (i in 1..8) { if (foco().startsWith(linha)) break; c.aperta(up, gap = 200) }
            espera(linha); c.aperta(ok); if (!espera(opcoes[0])) return; shot("n20-opcoes-$como", 400)
            for (o in opcoes.drop(1)) { c.aperta(down, gap = 250); espera(o, 1_500) }; c.aperta(back, gap = 500); espera(linha)
            c.aperta(ok); espera(opcoes[0]); c.aperta(ok); espera("Ações"); c.aperta(down, down, gap = 250); val nova = foco(); c.aperta(ok, gap = 800); if (regra()?.action == "panel") falha("não trocou a ação, com o foco em \"$nova\""); espera(linha)
            c.aperta(ok); espera(opcoes[0]); c.aperta(down, gap = 250); espera(opcoes[1]); c.aperta(ok, gap = 900); shot("n20-toque-$como", 0); val toque = regra()?.press; c.aperta(up, gap = 250); if (foco().startsWith("Início")) falha("a lista de toques não assumiu o controle"); c.aperta(ok, gap = 800); if (regra()?.press == toque) falha("não trocou o tipo de toque")
            espera("Início"); c.aperta(ok); espera(opcoes[0]); c.aperta(down, down, gap = 250); espera(opcoes[2]); c.aperta(ok, gap = 900); c.aperta(down, gap = 250); c.aperta(ok, gap = 800); if (regra()?.app.isNullOrEmpty()) falha("não prendeu a um aplicativo")
            espera("Início"); c.aperta(ok); espera(opcoes[0]); c.aperta(down, down, down, gap = 250); espera(opcoes[3]); c.aperta(ok, gap = 900); if (regra() != null) falha("não removeu")
            if (!leitor.espera(3_000) { foco().isNotEmpty() }) falha("depois de remover, o controle ficou sem lugar") else log("$como: depois de remover, o foco ficou em \"${foco()}\""); shot("n20-removeu-$como", 0)
            c.aperta(down, gap = 250); if (foco().isEmpty()) falha("depois de remover, a seta não anda")
        }
        // Na primeira abertura, o "ir para o início" do teste pode chegar depois da janela e fechá-la.
        home(); leitor.espera(9_000) { leitor.pecas().count { it.botao } > 8 }; Thread.sleep(3_000)
        remapear("normal")
        // A TV engasgada: a tela só anda aos trancos, e a pessoa aperta sem esperar a janela aparecer.
        val main = android.os.Handler(android.os.Looper.getMainLooper()); val pesa = java.util.concurrent.atomic.AtomicBoolean(true)
        val peso = object : Runnable { override fun run() { if (pesa.get()) { Thread.sleep(130); main.postDelayed(this, 25) } } }; main.post(peso)
        caso = "engasgada, sem esperar"; conf { it.copy(buttons = listOf(com.fglauncher.app.core.ButtonRule(KeyEvent.KEYCODE_HOME, com.fglauncher.app.core.Press.LONG, "panel"))) }; mostra { close -> com.fglauncher.app.ui.settings.ButtonsEditor(hub, close) }
        espera(linha, 12_000); c.aperta(ok, down, down, down, gap = 70); leitor.espera(12_000) { foco() in opcoes }; if (foco() !in opcoes) falha("o controle ficou atrás da janela, em \"${foco()}\""); log("$caso: o foco está em \"${foco()}\""); c.aperta(back, gap = 1_200); espera(linha, 9_000)
        pesa.set(false); Thread.sleep(600)

        // As outras janelas que abrem por cima de uma lista.
        val macro = com.fglauncher.app.core.Macro("m1", "Noite de filme", listOf("panel", "last")); conf { it.copy(macros = listOf(macro), buttons = emptyList()) }
        mostra { close -> com.fglauncher.app.ui.settings.RowsEditor(hub, close) }; porCima("opções de uma fileira", segura = 900); desce("Pronto"); c.aperta(left, gap = 250); porCima("nome do grupo")
        mostra { close -> com.fglauncher.app.ui.settings.ListEditor(hub, close, "Blocos do painel rápido", { it.panel }) { k, l -> k.copy(panel = l) } }; desce("Pronto"); c.aperta(left, gap = 250); porCima("adicionar um bloco")
        mostra { close -> com.fglauncher.app.ui.settings.MacrosEditor(hub, close) }; porCima("passos da macro", fica = true); for (i in 1..4) { if (foco() in setOf("Adicionar passo", "Testar", "Pronto")) break; c.aperta(down, gap = 200) }; c.aperta(left, left, gap = 200); porCima("adicionar um passo", fica = true); c.aperta(up, up, up, gap = 200); c.aperta(right, right, right, gap = 250); caso = "esperar"; c.aperta(down, gap = 300); espera("Esperar"); porCima("quarta janela, a duração")
        mostra { close -> com.fglauncher.app.ui.settings.DnsSheet(hub, close) { } }; if (desce("Outro endereço")) porCima("endereço do DNS")
        // Na tela inicial e nos ajustes, a primeira janela também abre por cima de uma lista.
        home(); porCima("menu de um aplicativo", segura = 900)
        com.fglauncher.app.ui.settings.openAt.value = "inicio"; open(Place.SETTINGS); espera("Tela inicial", 9_000); Thread.sleep(400); c.aperta(right, gap = 400); repeat(9) { c.aperta(up, gap = 120) }; porCima("fileiras, nos ajustes")
        c.close(); log("janela sobre janela: ${falhas.size} falhas"); assertEquals("janela sobre janela", emptyList<String>(), falhas)
    }

    /** Nenhuma janela tem beco sem saída: anda-se por ela inteira só com as setas, e todo botão que aparece é alcançado. */
    @Test fun n19_becos_a() = becos(0)
    @Test fun n19_becos_b() = becos(1)
    @Test fun n19_becos_c() = becos(2)
    private fun becos(parte: Int) {
        val c = Controle(ins); val falhas = ArrayList<String>()
        fun varre(nome: String, fora: Set<String>, lados: Int, abas: Int = 1) {
            val visto = LinkedHashSet<String>(); val chegou = HashSet<String>(); var foco = ""
            fun nota() { val p = leitor.pecas().filter { it.botao && it.texto.isNotBlank() }; p.forEach { if (it.texto !in fora) visto += it.texto }; foco = p.filter { it.foco }.minByOrNull { it.caixa.width * it.caixa.height }?.texto.orEmpty(); if (foco.isNotEmpty()) chegou += foco }
            fun anda(k: Int, vezes: Int) { for (v in 1..vezes) { val antes = foco; c.aperta(k, gap = 150); nota(); if (foco == antes) break } }
            nota(); if (foco.isEmpty()) falhas += "$nome: abriu sem foco"
            for (sentido in listOf(down, up)) { var parado = 0; for (passo in 1..34) { anda(right, lados); anda(left, lados + 1); val antes = foco; c.aperta(sentido, gap = 170); nota(); if (foco == antes) { if (++parado == 2) break } else parado = 0; if (foco.isEmpty()) { falhas += "$nome: o foco sumiu"; break } } }
            // Cada aba tem a sua lista: vai até o alto, passa para a aba e desce por ela.
            if (abas > 1) for (aba in 0 until abas) { anda(up, 60); anda(left, abas + 1); for (i in 1..aba) { c.aperta(right, gap = 500); nota() }; anda(down, 60) }
            // O texto de um botão pode mudar enquanto se passa por ele: vale o começo.
            val falta = visto.filter { v -> chegou.none { it == v || it.substringBefore(" | ") == v.substringBefore(" | ") } }
            log("$nome: ${chegou.size} alcançados de ${visto.size}${if (falta.isEmpty()) "" else "; faltam $falta"}"); if (falta.isNotEmpty()) { falhas += "$nome: $falta"; shot("n19-${nome.replace(' ', '-')}", 0) }
        }
        fun janela(nome: String, lados: Int = 3, abas: Int = 1, content: @androidx.compose.runtime.Composable (() -> Unit) -> Unit) {
            // O que é da tela inicial não conta. Espera ela terminar de montar, senão um ícone atrasado parece ser da janela.
            home(); var fora = emptySet<String>(); for (i in 1..12) { val agora = leitor.pecas().filter { it.botao }.map { it.texto }.toSet(); if (agora.size > 8 && agora == fora) break; fora = agora; Thread.sleep(500) }
            ins.runOnMainSync { hub.events.tryEmit(UiEvent.Show { close -> Box(Modifier.fillMaxSize(), Alignment.Center) { content(close) } }) }; Thread.sleep(1_800); varre(nome, fora, lados, abas); c.aperta(back, back, gap = 350)
        }
        fun pelas(nome: String, lados: Int = 3, abre: com.fglauncher.app.ui.kit.Modals.() -> Unit) = janela(nome, lados) { _ -> val m = com.fglauncher.app.ui.kit.LocalModals.current; androidx.compose.runtime.LaunchedEffect(Unit) { m.stack.clear(); m.abre() } }
        conf { it.copy(macros = listOf(com.fglauncher.app.core.Macro("m1", "Noite de filme", listOf("panel", "last"))), buttons = listOf(com.fglauncher.app.core.ButtonRule(KeyEvent.KEYCODE_PROG_RED, com.fglauncher.app.core.Press.LONG, "panel"))) }
        if (parte == 0) {
        janela("Escolha do relógio") { close -> ClockSheet(hub, close) }
        janela("O que deve acontecer", abas = 4) { close -> com.fglauncher.app.ui.ActionPicker(hub, close) { } }
        janela("Botões do controle") { close -> com.fglauncher.app.ui.settings.ButtonsEditor(hub, close) }
        janela("Permissões") { close -> com.fglauncher.app.ui.settings.PermissionsSheet(hub, close) }
        janela("Chave que se desliga") { close -> com.fglauncher.app.ui.settings.RestrictedSheet(hub, close) }
        }
        if (parte == 1) {
        janela("Liberar tudo") { close -> com.fglauncher.app.ui.UnlockSheet(hub, close) }
        janela("Usar o celular") { close -> com.fglauncher.app.ui.PhoneSheet(hub, close) }
        janela("Apoiar") { close -> com.fglauncher.app.ui.settings.SupportSheet(hub, close) }
        janela("Aprender um ajuste") { close -> com.fglauncher.app.ui.settings.LearnSheet(hub, close) }
        janela("Avisos do celular") { close -> com.fglauncher.app.ui.settings.PhoneNotices(hub, close) }
        janela("Detalhes da rede") { close -> com.fglauncher.app.ui.settings.NetDetails(hub, close) }
        janela("FG Cine") { close -> com.fglauncher.app.ui.CineSheet(hub, close) }
        }
        if (parte == 2) {
        pelas("Teclado", 12) { typeForTest { } }
        pelas("Pergunta") { confirm("Pergunta de teste", "Um texto qualquer.", "Apagar") { } }
        pelas("Lista de escolhas") { pick("Escolha de teste", (1..14).map { it to "Opção $it" }, 9) { } }
        // Câmeras: a busca, a marca e o formulário, um depois do outro.
        ins.runOnMainSync { CameraActivity.open(app) }; Thread.sleep(2_200); c.aperta(ok); Thread.sleep(2_500); varre("Adicionar câmera", setOf("Adicionar câmera"), 3)
        for (i in 1..12) { if (leitor.foco()?.texto == "Digitar o IP") break; c.aperta(if (i < 7) down else left, gap = 200) }; c.aperta(ok); Thread.sleep(1_200); varre("Marca da câmera", setOf("Digitar o IP", "Preencher pelo celular", "Fechar", "Adicionar câmera") + leitor.pecas().filter { it.botao && "Tuya" in it.texto }.map { it.texto }, 2)
        for (i in 1..30) { val antes = leitor.foco()?.texto; c.aperta(up, gap = 150); if (leitor.foco()?.texto == antes) break }; c.aperta(ok); Thread.sleep(1_200); if (!leitor.tem("IP da câmera")) falhas += "o formulário da câmera não abriu" else varre("Formulário da câmera", leitor.pecas().filter { it.botao && it.texto.substringBefore(" | ") !in setOf("IP da câmera", "Usuário", "Testar e adicionar", "Voltar") }.map { it.texto }.toSet(), 3)
        c.aperta(back, back, back, back, gap = 350)
        }
        c.close()
        log("becos: ${falhas.size}"); assertEquals("becos sem saída", emptyList<String>(), falhas)
    }

    /** O ponteiro clica no que a TV tem: no launcher, em outros aplicativos feitos de vários jeitos, nos ajustes da TV e na tela inicial original. */
    @Test fun n14_ponteiro() {
        helper(); val h = HelperService.instance!!; val c = Controle(ins); val falhas = ArrayList<String>()
        val auto = ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        fun frente() = sh("dumpsys activity activities").lineSequence().firstOrNull { "topResumedActivity" in it || "mResumedActivity" in it || "ResumedActivity:" in it }?.substringAfter("u0 ")?.substringBefore(' ').orEmpty()
        fun meio(o: androidx.test.uiautomator.UiObject2) = o.visibleBounds.let { it.exactCenterX() to it.exactCenterY() }
        fun mira(x: Float, y: Float) { ins.runOnMainSync { h.pointAt(x, y) }; Thread.sleep(350) }
        fun clica(x: Float, y: Float) { mira(x, y); c.aperta(ok, gap = 100); Thread.sleep(700) }
        fun abre(extra: String = "") { log("alvos: " + sh("am start -W -n ${app.packageName}.test/com.fglauncher.app.OutroAlvo --activity-clear-task $extra").trim().replace('\n', ';')); Thread.sleep(1_500) }
        fun resposta() = ui.findObject(By.textStartsWith("abriu:"))?.text.orEmpty()

        // O jeito antigo, só com o toque: a lista do que ele não consegue abrir é a explicação do defeito.
        val alvos = listOf("botao", "cartao", "tecla", "falso", "desenho"); abre()
        for (a in alvos) { val o = ui.findObject(By.desc(a)); val (x, y) = meio(o); ins.runOnMainSync { h.tap(x, y) }; Thread.sleep(900); log("só com o toque, $a: ${if (resposta() == "abriu:$a") "abriu" else "não abriu"}") }
        // O jeito novo, com o OK do controle.
        ins.runOnMainSync { h.togglePointer() }; Thread.sleep(500); abre()
        for (a in alvos) {
            val o = ui.findObject(By.desc(a)); val (x, y) = meio(o); clica(x, y); var vezes = 1
            fun veio() = leitor.espera(1_600) { resposta() == "abriu:$a" }
            while (!veio() && vezes < 4) { c.aperta(ok, gap = 100); vezes++ }
            val foi = resposta() == "abriu:$a"; log("ponteiro, $a: ${if (foi) "abriu" else "FALHOU"} em $vezes clique(s), por ${h.clicker.last}"); if (vezes > 1) log("como foi: ${h.clicker.diary}"); if (!foi || vezes > (if (a == "falso") 2 else 1)) falhas += "$a em $vezes"
        }
        shot("n14-alvos", 100)
        val vao = ui.findObject(By.desc("cartao")).visibleBounds; clica(vao.right + 8f, vao.exactCenterY()); if (resposta() != "abriu:desenho") falhas += "o vão entre dois itens abriu ${resposta()}"
        // Segurar OK, e rolar uma lista que não rola com o dedo.
        val (bx, by) = meio(ui.findObject(By.desc("botao"))); mira(bx, by); c.aperta(ok, hold = 900, gap = 900); if (resposta() != "abriu:segurou") falhas += "segurar: ${resposta()}"
        abre("--ez pagina true"); Thread.sleep(1_500); (ui.wait(Until.findObject(By.textContains("Link da")), 9_000) ?: ui.findObject(By.descContains("Link da")) ?: null.also { shot("n14-pagina", 0) })?.let { val (x, y) = meio(it); clica(x, y); val foi = ui.wait(Until.hasObject(By.textContains("clicou na página")), 2_500) == true; log("ponteiro, página: $foi por ${h.clicker.last}"); if (!foi) falhas += "página" } ?: run { falhas += "página não apareceu" }

        // O launcher: abrir outro aplicativo por um cartão da tela inicial.
        home(); val cartao = leitor.pecas().filter { it.botao && it.caixa.top > 300 }.first(); log("cartão: $cartao"); val antes = frente(); clica(cartao.caixa.center.x, cartao.caixa.center.y); shot("n14-inicio-clicado", 1_500); log("cartão do início: $antes para ${frente()}, por ${h.clicker.last}")
        if (h.clicker.last != Clicker.Way.OWN) falhas += "cartão do início por ${h.clicker.last}"; 
        if (leitor.tem("Tirar dos favoritos")) falhas += "o clique valeu por segurar"
        // Um botão do launcher que abre outra tela dele, e o painel rápido, que fica por cima de tudo.
        home(); val roda = leitor.pecas().first { it.botao && it.texto.startsWith("Ajustes") }; clica(roda.caixa.center.x, roda.caixa.center.y); if (!leitor.espera(3_000) { MainActivity.current?.where == Place.SETTINGS }) falhas += "ajustes do launcher"; shot("n14-ajustes-do-launcher", 600)
        mira(700f, 700f); c.aperta(ok, hold = 40, gap = 600); home()
        // Os ajustes originais da TV: entrar num item e em outro dentro dele.
        ins.runOnMainSync { hub.tv.openSettings() }; Thread.sleep(3_500); shot("n14-ajustes-da-tv", 0)
        fun textos() = ui.findObjects(By.pkg("com.android.tv.settings").clazz("android.widget.TextView")).mapNotNull { runCatching { it.text }.getOrNull() }
        for (volta in 0..1) {
            val item = ui.findObjects(By.pkg("com.android.tv.settings").clickable(true)).ifEmpty { ui.findObjects(By.pkg("com.android.tv.settings").focusable(true).hasDescendant(By.clazz("android.widget.TextView"))) }.filter { it.visibleBounds.height() in 40..260 && it.visibleBounds.left > 0 }.getOrNull(1)
            if (item == null) { falhas += "nenhum item nos ajustes da TV"; break }
            val nome = item.findObject(By.clazz("android.widget.TextView"))?.text; val eram = textos(); val (x, y) = meio(item); clica(x, y); Thread.sleep(1_800); val sao = textos()
            log("ajustes da TV, \"$nome\": ${eram.take(4)} para ${sao.take(4)}, na frente ${frente()}, por ${h.clicker.last}"); shot("n14-ajustes-da-tv-$volta", 0); if (eram == sao) falhas += "ajustes da TV: $nome"
        }
        // A tela inicial original da TV.
        conf { it.copy(homeGuard = false) }; ins.runOnMainSync { app.startActivity(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME).setPackage("com.google.android.tvlauncher").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }; Thread.sleep(4_000); shot("n14-tela-original", 0)
        val outros = ui.findObjects(By.pkg("com.google.android.tvlauncher").focusable(true)).filter { it.visibleBounds.width() in 60..500 && it.visibleBounds.height() in 40..320 && it.childCount >= 0 }
        log("tela original: ${frente()}, ${outros.size} itens: ${outros.take(8).map { runCatching { "${it.contentDescription ?: it.text} ${it.visibleBounds.toShortString()}" }.getOrNull() }}")
        // Os vídeos sugeridos mudam de um dia para o outro e têm teste próprio (n21): aqui, o botão dos ajustes.
        (outros.firstOrNull { it.contentDescription?.startsWith("Settings") == true } ?: outros.lastOrNull())?.let { o -> val era = frente(); val (x, y) = meio(o); clica(x, y); Thread.sleep(2_500); log("tela original: $era para ${frente()}, por ${h.clicker.last}"); shot("n14-tela-original-clicada", 0); if (era == frente()) falhas += "tela original" }
        ins.runOnMainSync { h.togglePointer() }; conf { it.copy(homeGuard = true) }; home(); c.close()
        assertEquals("o ponteiro clica em tudo", emptyList<String>(), falhas)
    }

    /** Um vídeo sugerido na tela original da TV: o ponteiro precisa fazer o que o OK do controle faz, em no máximo dois cliques. */
    @Test fun n21_tela_original() {
        helper(); val h = HelperService.instance!!; val c = Controle(ins); val casa = "com.google.android.tvlauncher"
        val auto = ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        fun nodes(n: android.view.accessibility.AccessibilityNodeInfo?): List<android.view.accessibility.AccessibilityNodeInfo> = if (n == null) emptyList() else listOf(n) + (0 until n.childCount).flatMap { nodes(n.getChild(it)) }
        fun frente() = sh("dumpsys activity activities").lineSequence().firstOrNull { "ResumedActivity" in it && "u0 " in it }?.substringAfter("u0 ")?.substringBefore(' ').orEmpty()
        fun caixa(n: android.view.accessibility.AccessibilityNodeInfo) = android.graphics.Rect().also(n::getBoundsInScreen)
        fun video() = nodes(auto.rootInActiveWindow).firstOrNull { it.packageName == casa && it.isFocusable && it.isClickable && caixa(it).let { b -> b.width() in 300..640 && b.height() in 180..360 && b.left < 700 } }
        fun abre(): android.view.accessibility.AccessibilityNodeInfo? {
            ins.runOnMainSync { app.startActivity(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME).setPackage(casa).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }; Thread.sleep(4_000)
            repeat(12) { video()?.let { Thread.sleep(1_500); return video() }; Thread.sleep(1_000) }; return null
        }
        /** O que aconteceu: outra tela passou pela frente, ou o menu do cartão apareceu. No aparelho emulado, o YouTube não roda. */
        fun deu(era: String): String { val fim = System.currentTimeMillis() + 5_000; while (System.currentTimeMillis() < fim) { frente().let { if (it.isNotEmpty() && it != era) return it }; if (nodes(auto.rootInActiveWindow).any { it.text?.toString() == "Open" }) return "menu do cartão"; Thread.sleep(60) }; return "" }
        conf { it.copy(homeGuard = false) }
        // A referência: o OK do controle num cartão que está em foco.
        var alvo = abre(); val era = frente(); if (alvo == null) { log("sem vídeo na tela original"); shot("n21-sem-video", 0); conf { it.copy(homeGuard = true) }; home(); c.close(); return }
        alvo.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_FOCUS); Thread.sleep(2_000); c.aperta(ok, gap = 0); val controle = deu(era); log("com o controle: \"$controle\""); shot("n21-controle", 300)
        c.aperta(back, back, gap = 900); home(); alvo = abre(); log("antes do ponteiro, em foco: ${alvo?.isFocused}")
        ins.runOnMainSync { h.togglePointer() }; Thread.sleep(500); val b = caixa(alvo!!); ins.runOnMainSync { h.pointAt(b.exactCenterX(), b.exactCenterY()) }; Thread.sleep(700)
        var vezes = 0; var ponteiro = ""
        while (ponteiro.isEmpty() && vezes < 3) { vezes++; c.aperta(ok, gap = 0); ponteiro = deu(era); log("clique $vezes: \"$ponteiro\" por ${h.clicker.last}"); shot("n21-clique-$vezes", 300) }
        ins.runOnMainSync { h.togglePointer() }; c.aperta(back, gap = 700); conf { it.copy(homeGuard = true) }; home(); c.close()
        if (controle.isNotEmpty()) assertTrue("o controle deu em \"$controle\", e o ponteiro em \"$ponteiro\" depois de $vezes", ponteiro.isNotEmpty() && vezes <= 2)
    }

    /** O FG Ponte, no papel do celular: copiou lá, já está aqui. E, com o campo da TV aberto, já aparece escrito. */
    @Test fun n13_copia_do_celular() {
        helper(); home(); phone("ask?v="); val address = hub.phone.address.value!!.removePrefix("http://").trimEnd('/'); val key = address.substringAfterLast('/')
        val ip = java.net.NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }.first { it is java.net.Inet4Address && it.isSiteLocalAddress }.hostAddress; val where = "$ip:${address.substringAfter(':').substringBefore('/')}/$key"
        val auto = ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        fun nodes(n: android.view.accessibility.AccessibilityNodeInfo?): List<android.view.accessibility.AccessibilityNodeInfo> = if (n == null) emptyList() else listOf(n) + (0 until n.childCount).flatMap { nodes(n.getChild(it)) }
        val comJanelas = auto.serviceInfo.apply { flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }; auto.serviceInfo = comJanelas
        fun tudo() = auto.windows.flatMap { nodes(it.root) }.ifEmpty { nodes(auto.rootInActiveWindow) }
        fun acha(texto: String, ms: Long = 8_000): android.view.accessibility.AccessibilityNodeInfo? { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { tudo().firstOrNull { it.text?.toString()?.contains(texto, true) == true || it.contentDescription?.toString()?.contains(texto, true) == true }?.let { return it }; Thread.sleep(200) }; return null }
        // O serviço do Google às vezes cai no aparelho emulado e leva junto quem o usava: nesse caso, abre de novo.
        var off: android.view.accessibility.AccessibilityNodeInfo? = null
        for (vez in 1..4) {
            log("ponte: " + sh("am start -W -n com.fglauncher.ponte.teste/com.fglauncher.ponte.MainActivity -a android.intent.action.VIEW -d fgponte://tv/$where").trim().replace('\n', ';'))
            val aba = acha("Digitar", 9_000) ?: continue; Thread.sleep(1_500); shot("n13-ponte", 500)
            generateSequence(acha("Digitar", 3_000) ?: aba) { it.parent }.firstOrNull { it.isClickable }?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK); shot("n13-ponte-digitar", 900)
            off = acha("Desligado. Ligue"); if (off != null) break
        }
        assertNotNull("a opção de copiar aparece no FG Ponte", off)
        val button = tudo().let { l -> l.drop(l.indexOfFirst { it.text?.contains("Desligado. Ligue") == true }).firstOrNull { it.isClickable } }; log("botão: ${button?.text}"); button?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
        assertNotNull("ligou", acha("Ligado quando o FG Ponte está aberto")); shot("n13-ponte-ligada", 300)
        sh("appops set com.fglauncher.ponte.teste ACCESS_RESTRICTED_SETTINGS allow"); sh("settings put secure enabled_accessibility_services ${app.packageName}/com.fglauncher.app.system.HelperService:com.fglauncher.ponte.teste/com.fglauncher.ponte.Copiou"); Thread.sleep(2_500)
        fun ligado(): Boolean {
            val d = sh("dumpsys accessibility")
            fun parte(nome: String): String { return d.substringAfter(nome + " services:", "").substringBefore('\n') }
            return "Copiou" in parte("Enabled") && "Copiou" !in parte("Binding") && "Copiou" !in parte("Crashed") && sh("pidof com.fglauncher.ponte.teste").isNotBlank()
        }
        var chegou = false
        for (vez in 1..3) {
            val texto = "receita-de-pao-de-queijo-$vez"; ins.runOnMainSync { Clip.forget() }; sh("am start -W -n ${app.packageName}.test/com.fglauncher.app.OutroCampo --activity-clear-task --es copiar $texto"); Thread.sleep(2_000)
            val pronto = leitor.espera(12_000, ::ligado); Thread.sleep(1_500)
            val copy = acha("Copiar"); if (copy == null) { shot("n13-sem-copiar", 0); log("na tela: ${tudo().mapNotNull { it.text }.take(12)}") }; assertNotNull("o botão de copiar", copy); copy!!.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK); val before = System.currentTimeMillis()
            chegou = leitor.espera(6_000) { Clip.all.value.firstOrNull() == texto }; log("copiado no outro aplicativo (serviço ligado: $pronto): ${if (chegou) "na TV em ${System.currentTimeMillis() - before} ms" else "não chegou; ligado agora: ${ligado()}, tem ${Clip.all.value.take(2)}"}"); if (chegou) break
        }
        assertTrue("chegou sozinho", chegou)
        // Um campo aberto na TV e a opção de colar sozinho.
        conf { it.copy(clipPaste = true) }; acha("Buscar filmes")?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_FOCUS); phone("ask?v="); ins.runOnMainSync { Clip.forget() }
        log("chega e cola: " + phone("clip", "Bacurau")); assertTrue("colou sozinho", ui.wait(Until.hasObject(By.textContains("Bacurau")), 4_000)); shot("n13-colado-sozinho"); conf { it.copy(clipPaste = false) }
    }
}
