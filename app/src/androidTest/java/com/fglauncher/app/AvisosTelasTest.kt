package com.fglauncher.app

import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.t
import com.fglauncher.app.data.PhotoRepo
import com.fglauncher.app.remote.Front
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.HelperService
import com.fglauncher.app.system.NoticeService
import com.fglauncher.app.system.Notices
import com.fglauncher.app.system.Overs
import com.fglauncher.app.system.Patch
import com.fglauncher.app.system.Rhythm
import com.fglauncher.app.system.Vacant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** A 1.5.1 na tela: os avisos, os acervos que não respondem e a medida da fluidez. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AvisosTelasTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private val leitor by lazy { Leitor(ins) }
    private val up = KeyEvent.KEYCODE_DPAD_UP; private val down = KeyEvent.KEYCODE_DPAD_DOWN; private val left = KeyEvent.KEYCODE_DPAD_LEFT; private val right = KeyEvent.KEYCODE_DPAD_RIGHT
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER; private val back = KeyEvent.KEYCODE_BACK
    private val auto get() = ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(auto.executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 700) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png"); leitor.confere(name) }
    private fun key(vararg k: Int, gap: Long = 260) = k.forEach { sh("input keyevent $it"); Thread.sleep(gap) }
    private fun conf(change: (Config) -> Config) { ins.runOnMainSync { hub.store.edit(change) }; Thread.sleep(250) }
    private fun home() { ins.runOnMainSync { Actions.home(app) }; leitor.espera(12_000) { MainActivity.visible }; Thread.sleep(1_000) }
    private fun open(p: Place) { ins.runOnMainSync { hub.pending.value = p }; Thread.sleep(1_300) }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    private fun toca(texto: String) {
        if (!leitor.espera(3_000) { leitor.focarTitulo(texto) }) { for (k in List(10) { left } + List(16) { right }) { key(k, gap = 120); if (leitor.focarTitulo(texto)) break } }
        assertTrue("há \"$texto\": ${leitor.textos().take(40)}", leitor.espera(6_000) { leitor.focarTitulo(texto) }); Thread.sleep(300); key(ok)
    }

    /** Numa lista comprida, só o que está perto da tela existe: anda por ela até chegar. */
    private fun desce(texto: String) { for (i in 0..24) { if (leitor.foco()?.texto?.startsWith(texto) == true) { key(ok); return }; key(down, gap = 150) }; org.junit.Assert.fail("não cheguei a \"$texto\": ${leitor.foco()} ${leitor.textos().take(40)}") }

    @Before fun ready() {
        androidx.test.uiautomator.Configurator.getInstance().uiAutomationFlags = android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        sh("mkdir -p /data/local/tmp/telas")
        ins.runOnMainSync { hub.apps.demo(TelasTest.apps, TelasTest.covers, TelasTest.inputs); I18n.load(app, "pt-BR"); Overs.closeAll(); Notices.clear() }
        conf { TelasTest.start.copy(ambient = AmbientKind.LIVING, calmStyle = AmbientKind.LIVING) }
        hub.photos.comeBack()
    }
    @After fun rede() { Http.lost = { null }; assertEquals("a letra do item em foco se lê em toda captura", emptyList<String>(), Leitor.acerto().take(12)) }

    // ---- Avisos ----

    private fun assistente() {
        sh("appops set ${app.packageName} ACCESS_RESTRICTED_SETTINGS allow"); sh("appops set ${app.packageName} SYSTEM_ALERT_WINDOW allow")
        sh("settings put secure enabled_accessibility_services ${app.packageName}/com.fglauncher.app.system.HelperService"); sh("settings put secure accessibility_enabled 1")
        sh("cmd notification allow_listener ${app.packageName}/com.fglauncher.app.system.NoticeService")
        assertTrue("assistente ligado", leitor.espera(12_000) { HelperService.instance != null }); assertTrue("lê os avisos", leitor.espera(15_000) { NoticeService.instance != null }); Thread.sleep(3_000)
    }
    /** Quem avisa é o "shell" do Android: uma peça do sistema que ninguém abre, como o Ginga. */
    private fun avisa(n: Int) = sh("cmd notification post -S bigtext -t \"Aviso_$n\" teste$n \"Texto do aviso número $n\"")
    private fun caixa(): Patch? = HelperService.instance?.noticeBox()
    private val shell = "com.android.shell"

    @Test fun a01_avisos() {
        assistente(); home()
        // Uma peça interna: nada na tela, nada na lista, nada no número do botão.
        avisa(1); Thread.sleep(2_500)
        assertEquals("a lista fica vazia", emptyList<String>(), Notices.all.value.map { it.source }); assertEquals("nada surge", null, caixa()); shot("a01-1-interno-calado")
        assertTrue("mas fica anotado, para quem quiser ouvi-lo", leitor.espera { shell in hub.store.now.noticeSeen })
        // Com a permissão da pessoa, ele aparece, sem cobrir nada do alto da tela.
        conf { it.copy(noticeApps = mapOf(shell to true), noticeSeconds = 12) }; avisa(2)
        assertTrue("surge", leitor.espera(6_000) { caixa()?.let { it.right > it.left + 100 } == true }); Thread.sleep(900)
        val a = caixa()!!; log("aviso em $a; ocupados: ${Vacant.taken()}"); shot("a01-2-no-inicio", 200)
        assertTrue("os botões e a hora foram marcados: ${Vacant.taken()}", Vacant.taken().size >= 2)
        for (t in Vacant.taken()) assertEquals("cobre $t", 0f, t.over(a), 0f)
        for (b in leitor.pecas().filter { it.botao }) assertEquals("cobre \"${b.texto}\"", 0f, Patch(b.caixa.left, b.caixa.top, b.caixa.right, b.caixa.bottom).over(a), 0f)
        assertEquals("entra na lista", 1, Notices.all.value.size)
        // Com o painel rápido aberto, ele vai para o outro lado.
        Thread.sleep(13_000); open(Place.CENTRAL); assertTrue(leitor.espera(8_000) { Vacant.taken().size >= 3 }); avisa(3); assertTrue(leitor.espera(6_000) { caixa()?.let { it.right > it.left + 100 } == true }); Thread.sleep(900)
        val p = caixa()!!; shot("a01-3-com-o-painel", 200); for (t in Vacant.taken()) assertEquals("cobre $t", 0f, t.over(p), 0f)
        key(back); Thread.sleep(12_500)
        // Uma escolha de canto continua valendo.
        conf { it.copy(noticeSpot = "bottomleft") }; avisa(4); assertTrue(leitor.espera(6_000) { caixa()?.let { it.right > it.left + 100 } == true }); Thread.sleep(700)
        val m = app.resources.displayMetrics; val q = caixa()!!; assertTrue("embaixo, à esquerda: $q", q.left < m.widthPixels / 3 && q.top > m.heightPixels / 2); shot("a01-4-canto-escolhido", 100)
        // Calado de novo, some da lista na hora.
        conf { it.copy(noticeApps = emptyMap(), noticeSpot = "auto") }; ins.runOnMainSync { Notices.review(hub) }; assertTrue(leitor.espera { Notices.all.value.isEmpty() })
        for (n in 1..4) sh("cmd notification cancel teste$n")
    }

    @Test fun a02_ajustes_dos_avisos() {
        conf { it.copy(noticeSeen = listOf(shell, "com.android.settings", "com.google.android.gms"), noticeApps = mapOf(shell to true)) }
        home(); open(Place.SETTINGS); toca("Avisos"); shot("a02-1-avisos", 1_200); toca("Quem pode avisar"); assertTrue("abre: ${leitor.textos().take(30)}", leitor.espera { leitor.tem("Quem pode avisar") }); shot("a02-2-quem", 1_500); key(back, back, gap = 700)
    }

    // ---- Acervos que não respondem ----

    /** Um endereço para onde a ligação sai e de onde nada volta, nem recusa. */
    private val nada = "10.255.255.1"
    private fun miniaturas() = leitor.pecas().count { it.botao && it.caixa.height > 150 && it.caixa.top > 250 }
    private fun acabou() = leitor.tem("As imagens não vieram") || leitor.tem("Sem internet")
    /** Quanto a pessoa espera até ver fotos ou uma explicação. */
    private fun espera(limite: Long): Long { val t = System.currentTimeMillis(); val veio = leitor.espera(limite) { miniaturas() >= 4 || acabou() }; assertTrue("a espera acaba em $limite ms: ${leitor.textos().take(30)}", veio); return System.currentTimeMillis() - t }

    @Test fun a03_mais_votados_sem_o_wallhaven() {
        home(); open(Place.AMBIENT); leitor.espera(20_000) { miniaturas() >= 4 || acabou() }
        // O Wallhaven não responde, como na TV do dono: entram as da Wikipédia, e a tela diz de onde elas são.
        Http.lost = { h -> if ("wallhaven" in h) nada else null }
        toca("Mais votados"); val t = espera(16_000); log("mais votados, sem o Wallhaven: $t ms, ${miniaturas()} fotos")
        assertTrue("com fotos: ${leitor.textos().take(30)}", leitor.espera(8_000) { miniaturas() >= 8 }); assertFalse(acabou()); assertTrue("diz de onde vêm: ${leitor.textos()}", leitor.textos().any { "Wikip" in it }); shot("a03-1-reserva", 3_500)
        // Na segunda vez nem se tenta: abre depressa.
        toca("NASA"); espera(16_000); toca("Mais votados"); val t2 = espera(9_000); log("de novo: $t2 ms"); assertTrue("$t2", t2 < 6_500); assertFalse(acabou())
        // Um tema também.
        toca("Montanhas"); espera(12_000); if (acabou()) { log("tema: ${leitor.textos().take(30)}"); Thread.sleep(65_000); toca("Tentar de novo"); espera(16_000) }; assertFalse("um tema: ${leitor.textos().take(30)}", acabou()); shot("a03-2-tema", 2_500)
        // Nem um nem outro: a tela explica e oferece tentar de novo.
        Http.lost = { h -> if ("wallhaven" in h || "wiki" in h) nada else null }; hub.photos.comeBack(); toca("Praias")
        val t3 = espera(16_000); log("sem nenhum dos dois: $t3 ms"); assertTrue("explica: ${leitor.textos().take(30)}", leitor.espera(16_000) { acabou() }); assertTrue(leitor.tem("Tentar de novo")); shot("a03-3-sem-nenhum", 900)
        // A rede volta, e o botão também funciona.
        var outra = 0; Http.lost = { h -> if ("wallhaven" in h) outra++; null }; toca("Tentar de novo"); assertTrue(leitor.espera(25_000) { miniaturas() >= 8 }); assertFalse(acabou()); shot("a03-4-voltou", 2_500)
        log("de volta: ${outra} perguntas ao Wallhaven"); assertTrue("Tentar de novo tem de perguntar ao Wallhaven outra vez", outra > 0)
    }

    @Test fun a04_nenhum_acervo_prende_a_tela() {
        home(); open(Place.AMBIENT); leitor.espera(20_000) { miniaturas() >= 4 || acabou() }; Http.lost = { nada }
        var calados = 0
        for (s in PhotoRepo.sources.filter { it.id !in setOf("mine", "liked") }) {
            val nome = t(s.name); toca(nome); Thread.sleep(400); val t = espera(23_000); log("$nome, sem resposta: $t ms, ${miniaturas()} fotos")
            // O que já tinha chegado antes de a rede sumir continua à mostra, e não há o que explicar.
            if (miniaturas() >= 4) continue
            calados++; assertTrue("$nome explica: ${leitor.textos().take(30)}", acabou()); assertTrue(leitor.tem("Tentar de novo"))
        }
        assertTrue("quase todos sem resposta: $calados", calados >= 5); shot("a04-explica", 500)
        // A lista chega, mas as fotos não: quadros vazios para sempre também não valem.
        val pedidos = java.util.Collections.synchronizedSet(sortedSetOf<String>())
        Http.lost = { h -> pedidos += h; if (h == "images-api.nasa.gov") null else nada }
        val t0 = System.currentTimeMillis(); toca("NASA"); Thread.sleep(3_000); log("lista: ${miniaturas()} quadros"); shot("a04-esperando", 0)
        val acabou = leitor.espera(35_000) { acabou() }; log("sem miniaturas: $acabou em ${System.currentTimeMillis() - t0} ms, sites $pedidos"); shot("a04-sem-miniaturas", 0)
        assertTrue("sem miniaturas, explica: ${leitor.textos().take(20)}", acabou)
        Http.lost = { null }
    }

    // ---- A medida da fluidez ----

    @Test fun a05_medir_a_fluidez() {
        home(); open(Place.SETTINGS); desce("Mais recursos"); Thread.sleep(900); if (leitor.foco()?.texto?.startsWith("Mais recursos") == true) key(right); desce("Medir a fluidez"); assertTrue("abre: ${leitor.textos().take(30)}", leitor.espera { leitor.tem("Fluidez nesta TV") }); shot("a05-1-antes", 900)
        toca("Medir agora"); assertTrue("começa", leitor.espera(5_000) { Rhythm.walking }); Thread.sleep(9_000); shot("a05-2-passeando", 0)
        assertTrue("termina", leitor.espera(90_000) { !Rhythm.walking }); assertTrue("mostra os números: ${leitor.textos().take(30)}", leitor.espera(6_000) { leitor.tem("quadros por segundo") }); shot("a05-3-depois", 1_200)
        val r = Rhythm.last!!; log("fluidez: $r"); assertEquals("passou por todas as telas", 6, r.parts.size); assertFalse(r.stopped)
        // Uma tecla do controle encerra o passeio e não faz mais nada.
        val a = MainActivity.current!!; ins.runOnMainSync { Rhythm.walk(a, hub) { } }; Thread.sleep(4_000)
        ins.runOnMainSync { a.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, right, 0, 0, 5, 106)) }; assertTrue("encerra", leitor.espera(3_000) { !Rhythm.walking }); assertTrue(Rhythm.last!!.stopped)
        assertTrue(Front.now is MainActivity)
    }

    // ---- A TV desliga o assistente ----

    @Test fun a06_a_tv_desliga_o_assistente() {
        val aviso = "Falta ligar o assistente do controle"
        assistente(); conf { it.copy(homeGuard = true) }; home(); assertTrue(hub.store.now.helperOn)
        sh("pm revoke ${app.packageName} android.permission.WRITE_SECURE_SETTINGS"); hub.tv.refresh(); assertFalse("sem a licença, só a pessoa religa", hub.tv.access.value.secure)
        ins.runOnMainSync { MainActivity.current!!.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS)) }; leitor.espera(5_000) { !MainActivity.visible }
        // Foi a TV que desligou, com outra tela na frente. De volta ao launcher, ele conta o que houve.
        sh("settings delete secure enabled_accessibility_services"); sh("settings put secure accessibility_enabled 0"); assertTrue("parou", leitor.espera(9_000) { HelperService.instance == null })
        home(); assertTrue("avisa: ${leitor.textos().take(30)}", leitor.espera(15_000) { leitor.tem(aviso) }); shot("a06-1-parou", 900)
        toca("Agora não"); assertTrue("fecha", leitor.espera(4_000) { !leitor.tem(aviso) }); assertFalse("quem não quer não é perguntado de novo", hub.store.now.helperOn)
        ins.runOnMainSync { MainActivity.current!!.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS)) }; leitor.espera(5_000) { !MainActivity.visible }; home(); Thread.sleep(8_000); assertFalse("não insiste", leitor.tem(aviso))
        // Ligado de novo, volta a cuidar da tela inicial; e uma parada nova é contada de novo.
        assistente(); assertTrue(hub.store.now.helperOn); home(); Thread.sleep(1_500)
        sh("settings delete secure enabled_accessibility_services"); sh("settings put secure accessibility_enabled 0"); leitor.espera(9_000) { HelperService.instance == null }
        ins.runOnMainSync { MainActivity.current!!.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS)) }; leitor.espera(5_000) { !MainActivity.visible }; home()
        // Na segunda vez seguida, a janela é outra: leva à liberação que deixa o launcher religar o assistente sozinho.
        val outra = "A TV desligou o assistente de novo"
        assertTrue("conta de novo, com a saída que vale para sempre: ${leitor.textos().take(30)}", leitor.espera(15_000) { leitor.tem(outra) }); shot("a06-2-de-novo", 900); key(back); assertTrue("Voltar fecha", leitor.espera(4_000) { !leitor.tem(outra) }); assertTrue("Voltar não é um não", hub.store.now.helperOn)
    }

    /** A TV desliga o assistente com janelas dele na tela, e o Android passa a dizer que elas não têm tamanho. O launcher continua de pé. */
    @Test fun a07_janelas_que_a_tv_tirou() {
        assistente(); home(); val pid = android.os.Process.myPid()
        fun desliga() { sh("settings delete secure enabled_accessibility_services"); sh("settings put secure accessibility_enabled 0"); assertTrue("parou", leitor.espera(9_000) { HelperService.instance == null }); Thread.sleep(1_200) }
        // Com o painel rápido aberto por cima, com o ensaio invisível dele no meio, e com um aviso surgindo.
        for (caso in listOf("painel", "ensaio", "aviso")) {
            if (HelperService.instance == null) assistente()
            ins.runOnMainSync { MainActivity.current!!.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS)) }; leitor.espera(5_000) { !MainActivity.visible }
            ins.runOnMainSync { HelperService.instance!!.let { s -> when (caso) { "painel" -> s.togglePanel(); "ensaio" -> s.warmPanel(); else -> s.showNotice(com.fglauncher.app.system.Notice("x", "Teste", "Teste", "Texto", System.currentTimeMillis(), false, source = "com.teste")) } } }
            Thread.sleep(if (caso == "ensaio") 150 else 900); desliga(); log("$caso: assistente desligado com a janela aberta, processo de pé"); home()
        }
        // As mesmas contas em todas as telas, com a tela dizendo que tem zero de largura e, depois, voltando ao normal.
        val telas = listOf(MainActivity::class.java, com.fglauncher.app.desk.DesktopActivity::class.java, com.fglauncher.app.ui.tools.ToolsActivity::class.java, com.fglauncher.app.ui.FilesActivity::class.java, com.fglauncher.app.ui.CameraActivity::class.java, com.fglauncher.app.ui.ChannelsActivity::class.java)
        for (t in telas) { app.startActivity(android.content.Intent(app, t).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); Thread.sleep(4_000); log("${t.simpleName}: ${some()}"); Thread.sleep(700); assertTrue("${t.simpleName} volta a desenhar", leitor.pecas().isNotEmpty()); if (t != MainActivity::class.java) { key(back); Thread.sleep(1_200) } }
        assertEquals(pid, android.os.Process.myPid())
    }

    /** A tela da frente medida sem largura, sem altura e muito estreita, como o Android faz com a que já saiu. */
    private fun some(): String {
        var r = "nenhuma"
        ins.runOnMainSync {
            val a = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).first(); val v = a.window.decorView; val w = v.width; val h = v.height
            fun m(x: Int, y: Int) { v.measure(android.view.View.MeasureSpec.makeMeasureSpec(x, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(y, android.view.View.MeasureSpec.EXACTLY)); v.layout(0, 0, x, y) }
            for ((x, y) in listOf(0 to 0, 0 to h, w to 0, 60 to 40, 200 to 120)) m(x, y)
            m(w, h); v.requestLayout(); r = "${a.javaClass.simpleName} ${w}x$h"
        }
        return r
    }

    /** O que aconteceria sem a moldura, tela por tela. Só conta; não aprova nem reprova. */
    @Test fun a08_sem_a_moldura() {
        com.fglauncher.app.ui.kit.Firm.guard = false
        try { for (t in listOf(com.fglauncher.app.desk.DesktopActivity::class.java, MainActivity::class.java)) { app.startActivity(android.content.Intent(app, t).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); Thread.sleep(5_000); log("sem moldura, ${t.simpleName}: " + runCatching { some() }.fold({ "aguenta" }, { "cai: ${it.message} ${it.cause?.message} ${it.cause?.stackTrace?.firstOrNull { f -> "fglauncher" in f.className }}" })) } } finally { com.fglauncher.app.ui.kit.Firm.guard = true }
    }
}
