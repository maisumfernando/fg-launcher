package com.fglauncher.app

import android.graphics.BitmapFactory
import android.media.AudioManager
import android.media.tv.TvInputInfo
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.I18n
import com.fglauncher.app.data.Inputs
import com.fglauncher.app.data.Photo
import com.fglauncher.app.data.PhotoRepo
import com.fglauncher.app.data.RawInput
import com.fglauncher.app.remote.Front
import com.fglauncher.app.system.Actions
import com.fglauncher.app.system.HelperService
import com.fglauncher.app.system.Overs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.net.UnknownHostException

/** Papéis de parede com a internet de verdade, os atalhos da tela inicial um por um e as entradas da TV. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PapeisTelasTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private val leitor by lazy { Leitor(ins) }
    private val up = KeyEvent.KEYCODE_DPAD_UP; private val down = KeyEvent.KEYCODE_DPAD_DOWN; private val left = KeyEvent.KEYCODE_DPAD_LEFT; private val right = KeyEvent.KEYCODE_DPAD_RIGHT
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER; private val back = KeyEvent.KEYCODE_BACK

    // Sem esta marca, a ferramenta de teste desligaria o assistente do launcher.
    private val auto get() = ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(auto.executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 700) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png"); leitor.confere(name) }
    @org.junit.After fun letras() = org.junit.Assert.assertEquals("a letra do item em foco se lê em toda captura", emptyList<String>(), Leitor.acerto().take(12))
    private fun key(vararg k: Int, gap: Long = 260) = k.forEach { sh("input keyevent $it"); Thread.sleep(gap) }
    private fun conf(change: (Config) -> Config) { ins.runOnMainSync { hub.store.edit(change) }; Thread.sleep(250) }
    private fun home() { ins.runOnMainSync { Actions.home(app) }; leitor.espera(12_000) { MainActivity.visible }; Thread.sleep(1_000) }
    private fun open(p: Place) { ins.runOnMainSync { hub.pending.value = p }; Thread.sleep(1_300) }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    private fun toca(texto: String, lista: Boolean = false) {
        // Uma fileira comprida só tem na memória o que está perto da tela: anda por ela até o item aparecer.
        if (!leitor.espera(3_000) { leitor.focarTitulo(texto) }) { for (k in if (lista) List(10) { down } else List(10) { left } + List(16) { right }) { key(k, gap = 120); if (leitor.focarTitulo(texto)) break } }
        assertTrue("há \"$texto\": ${leitor.textos().take(40)}", leitor.espera(6_000) { leitor.focarTitulo(texto) }); Thread.sleep(300); key(ok)
    }

    @Before fun ready() {
        androidx.test.uiautomator.Configurator.getInstance().uiAutomationFlags = android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        sh("mkdir -p /data/local/tmp/telas")
        ins.runOnMainSync { hub.apps.demo(TelasTest.apps, TelasTest.covers, TelasTest.inputs); I18n.load(app, "pt-BR"); Overs.closeAll() }
        conf { TelasTest.start.copy(ambient = AmbientKind.LIVING, calmStyle = AmbientKind.LIVING) }
        hub.photos.comeBack()
    }

    // ---- Papéis de parede ----

    /** Cada acervo e cada tema, como o aplicativo pergunta, com a internet de verdade: tem de vir lista, e a primeira imagem tem de abrir grande. */
    @Test fun w01_todos_os_acervos() = runBlocking {
        val bad = ArrayList<String>()
        for (s in PhotoRepo.sources.filter { it.id !in setOf("mine", "liked") }) {
            val topics = if (s.id == "community") PhotoRepo.suggested.map { PhotoRepo.label(it) to it } else s.topics.ifEmpty { listOf("" to "") }
            for ((name, word) in topics) {
                var list = emptyList<Photo>(); var why: Throwable? = null
                for (rest in listOf(0L, 8_000L, 20_000L)) { Thread.sleep(rest); why = null; list = runCatching { hub.photos.page(s.id, word, 0) }.onFailure { why = it }.getOrDefault(emptyList()); if (list.isNotEmpty()) break }
                // Uma página pode vir curta; a tela pede as seguintes até encher.
                for (p in 1..3) if (list.isNotEmpty() && list.size < 9) list = (list + runCatching { hub.photos.page(s.id, word, p) }.getOrDefault(emptyList())).distinctBy { it.id }
                // Às vezes o museu demora a entregar a imagem grande, e vem a pequena no lugar: vale a primeira das cinco que abrir grande.
                val least = if (s.id == "met" || s.id == "cleveland") 1000 else 1200
                fun side(f: java.io.File) = BitmapFactory.Options().apply { inJustDecodeBounds = true; BitmapFactory.decodeFile(f.path, this) }
                var o = BitmapFactory.Options(); for (p in list.take(5)) { o = side(runCatching { hub.photos.file(p) }.getOrNull() ?: continue); if (maxOf(o.outWidth, o.outHeight) >= least) break }
                val detour = if (s.id == "best") hub.photos.detour.value?.let { " (reserva: $it)" }.orEmpty() else ""
                log("acervo ${s.name} / ${name.ifEmpty { "Tudo" }}: ${list.size} imagens, a primeira com ${o.outWidth}x${o.outHeight}$detour ${why ?: ""}")
                if (list.size < 5 || maxOf(o.outWidth, o.outHeight) < least || detour.isNotEmpty()) bad += "${s.name} / $name: ${list.size}, ${o.outWidth} $detour ${why ?: ""}"
                if (list.any { PhotoRepo.rude(it.title) || PhotoRepo.rude(it.license) }) bad += "${s.name} / $name: palavra que não pode aparecer"
                Thread.sleep(if (s.id == "met") 15_000 else 600)
            }
        }
        assertEquals("todos os temas trazem imagens", emptyList<String>(), bad)
    }

    private fun miniaturas() = leitor.pecas().count { it.botao && it.caixa.height > 150 && it.caixa.top > 250 }
    private fun galeria(ms: Long = 25_000) = leitor.espera(ms) { miniaturas() >= 4 || leitor.tem("As imagens não vieram") }

    @Test fun w02_galeria_com_o_controle() {
        home(); open(Place.AMBIENT); galeria()
        for (n in listOf("Foto do dia", "Paisagens", "Mais votados", "Comunidades", "NASA", "Wikimedia Commons")) {
            toca(n); assertTrue("$n traz imagens", galeria()); assertFalse("$n: ${leitor.textos().take(30)}", leitor.tem("As imagens não vieram")); assertTrue("$n enche a tela: ${miniaturas()}", leitor.espera(20_000) { miniaturas() >= 9 }); shot("w02-${n.lowercase().replace(' ', '-')}", 2_500)
            assertFalse("a palavra não aparece em $n", leitor.textos().any { PhotoRepo.rude(it) })
        }
        // Os temas novos: escolher um, descer até as fotos e usar a primeira.
        toca("Paisagens"); galeria(); toca("Cachoeiras"); assertTrue(galeria()); key(down); Thread.sleep(500)
        val f = leitor.foco(); assertTrue("o foco desceu para as fotos: $f", f != null && f.caixa.height > 150); shot("w02-cachoeiras")
        key(ok); assertTrue("a foto vira papel de parede", leitor.espera(40_000) { hub.store.now.photoPinned.isNotEmpty() }); key(back); shot("w02-inicio-com-foto", 4_000)
        // O relógio de duas cores, sobre a foto: o contorno é escuro nas duas linhas.
        conf { it.copy(clock = com.fglauncher.app.core.ClockStyle.STACKED) }; shot("w02-relogio-empilhado", 1_500); conf { it.copy(clock = TelasTest.start.clock) }
        // Trocar depressa de acervo, antes de o anterior responder: só vale o último.
        conf { it.copy(photoPinned = "") }; open(Place.AMBIENT); toca("The Met"); toca("Cleveland Museum of Art"); toca("Mais votados"); assertTrue(galeria()); Thread.sleep(9_000)
        assertFalse("a resposta atrasada não apaga as imagens", leitor.tem("As imagens não vieram")); assertTrue(galeria(1_000)); shot("w02-troca-rapida")
    }

    @Test fun w03_quando_a_rede_falha() {
        // O Wallhaven bloqueado: entram as da Wikipédia, a tela diz por quê e "Tentar de novo" volta ao Wallhaven.
        home(); open(Place.AMBIENT); galeria(); hub.photos.leave(UnknownHostException("wallhaven.cc"))
        toca("Mais votados"); assertTrue(galeria()); assertTrue("diz o motivo: ${leitor.textos().take(30)}", leitor.tem("Wallhaven")); assertTrue(leitor.tem("finalistas da Foto do Ano")); shot("w03-reserva", 2_500)
        toca("Tentar de novo"); assertTrue("o Wallhaven volta", leitor.espera(20_000) { !leitor.tem("finalistas da Foto do Ano") && !leitor.tem("As imagens não vieram") }); assertTrue(galeria())
        assertTrue("o foco não se perde: ${leitor.foco()}", leitor.espera { leitor.foco() != null })
        // Sem internet nenhuma.
        sh("cmd connectivity airplane-mode enable"); sh("svc wifi disable"); sh("svc data disable"); Thread.sleep(3_000)
        // No emulador do Android 14, a rede da máquina às vezes continua de pé mesmo assim: aí não há falta de internet para ver.
        fun responde() = runCatching { java.net.URL("https://images-api.nasa.gov/search?q=moon").openConnection().apply { connectTimeout = 4_000; readTimeout = 4_000 }.getInputStream().close() }.isSuccess
        val fora = leitor.espera(12_000) { !responde() }; log("sem internet de verdade: $fora")
        try {
            if (fora) toca("NASA"); if (fora) assertTrue("avisa em vez de ficar vazio: ${leitor.textos().take(30)}", leitor.espera(45_000) { leitor.tem("As imagens não vieram") || leitor.tem("Confira a internet da TV") }); if (fora) assertTrue(leitor.tem("Tentar de novo")); shot("w03-sem-internet")
        } finally { sh("cmd connectivity airplane-mode disable"); sh("svc wifi enable"); sh("svc data enable") }
        leitor.espera(30_000) { runCatching { java.net.URL("https://images-api.nasa.gov/search?q=moon").openStream().close() }.isSuccess }
        if (!fora) return
        toca("Tentar de novo"); assertTrue(galeria(45_000)); assertFalse("as imagens voltam", leitor.tem("As imagens não vieram")); shot("w03-voltou", 2_000)
    }

    // ---- Atalhos ----

    /** O que se vê e o que se ouve agora, para saber se um atalho fez alguma coisa. O relógio não conta. */
    private fun cena(): String {
        val audio = app.getSystemService(AudioManager::class.java)
        val clock = Regex("\\d{1,2}:\\d{2}")
        // O painel das estatísticas é uma janela que não recebe o controle, e o leitor só lê a que recebe.
        return listOf(hub.nerd.open, Front.now?.javaClass?.simpleName, MainActivity.visible, MainActivity.current?.where, MainActivity.current?.resting, Overs.fiveOpen, leitor.textos().filterNot { clock.containsMatchIn(it) }.toSet().hashCode(), hub.store.now.hashCode(), audio.getStreamVolume(AudioManager.STREAM_MUSIC), audio.isStreamMute(AudioManager.STREAM_MUSIC)).joinToString("|")
    }
    private fun quieto() { var a = cena(); var same = 0; val end = System.currentTimeMillis() + 9_000; while (same < 5 && System.currentTimeMillis() < end) { Thread.sleep(300); val b = cena(); if (a == b) same++ else { same = 0; a = b } } }

    private fun atalhos(ids: List<String>) {
        val mudos = ArrayList<String>()
        for (id in ids) {
            conf { it.copy(shortcuts = listOf(id, "search"), rows = it.rows.filter { r -> r.id == "favorites" || r.id == "shortcuts" }, dim = 0, warmth = 0) }; home()
            val title = Actions.info(hub, id).title
            if (!leitor.espera(6_000) { leitor.focarTitulo(title) }) { mudos += "$id: \"$title\" não apareceu na fileira"; continue }
            // A barra do volume e os avisos curtos somem sozinhos: antes de apertar, a tela tem de estar parada.
            quieto()
            // Num emulador lento, o botão Início leva o foco ao primeiro favorito depois de ele já estar no atalho.
            if (leitor.foco()?.texto?.startsWith(title) != true) { leitor.focarTitulo(title); quieto() }
            val before = cena(); val casa = letreiros(); key(ok)
            var did = leitor.espera(7_000) { cena() != before }
            if (did && !fica(id, casa)) { did = false; log("atalho $id: não ficou aberto (${Front.now?.javaClass?.simpleName}, ${MainActivity.current?.where})") }
            if (id == "ambient") shot("w04-papeis", 1_500)
            log("atalho $id: " + if (did) "faz (${Front.now?.javaClass?.simpleName}, ${MainActivity.current?.resting})" else "NADA"); if (!did) { mudos += id; shot("w04-$id-nada", 0) }
            if (id == "screensaver") { Thread.sleep(2_500); assertTrue("a proteção de tela fica aberta", MainActivity.current?.resting == true); shot("w04-protecao"); key(back); assertTrue("a tecla seguinte acorda", leitor.espera { MainActivity.current?.resting == false }) }
            ins.runOnMainSync { Overs.closeAll(); hub.nerd.close() }; if (Front.now !is MainActivity) key(back)
        }
        assertEquals("todo atalho faz algo que se vê", emptyList<String>(), mudos)
    }
    /** Os que vêm de fábrica. */
    @Test fun w04_atalhos_de_fabrica() = atalhos(Config().shortcuts)
    /** Todos os outros que a pessoa pode pôr. Ficam de fora os que não têm o que mostrar na própria tela inicial e os que desligam a TV ou a rede dela. */
    @Test fun w05_os_outros_atalhos() = atalhos(Actions.fixed.map { it.id }.filter { it !in Config().shortcuts && it !in setOf("home", "back", "none", "off", "reboot", "wifi") })

    /** Todos os caminhos até a proteção de tela: ela fica aberta, e a tecla seguinte só acorda. */
    @Test fun w06_protecao_de_tela() {
        fun passa(why: String, wake: Int = ok) {
            assertTrue("$why: abre", leitor.espera(9_000) { MainActivity.current?.resting == true && MainActivity.visible }); Thread.sleep(2_500)
            assertTrue("$why: continua aberta", MainActivity.current?.resting == true); key(wake)
            assertTrue("$why: uma tecla acorda", leitor.espera { MainActivity.current?.resting == false }); Thread.sleep(700); assertTrue("$why: e só acorda", MainActivity.visible && !Overs.fiveOpen)
        }
        home(); Actions.run(hub, "screensaver"); passa("pela tela inicial")
        // Pelo celular, a ação chega do mesmo jeito, com outra tela do launcher na frente.
        open(Place.SETTINGS); Actions.run(hub, "screensaver"); passa("de dentro dos ajustes", back); assertEquals("e volta aos ajustes", Place.SETTINGS, MainActivity.current?.where)
        home(); ins.runOnMainSync { com.fglauncher.app.ui.tools.ToolsActivity.open(app, "calc") }; assertTrue(leitor.espera(9_000) { !MainActivity.visible }); Thread.sleep(900); Actions.run(hub, "screensaver"); passa("com outra tela na frente")
        home(); sh("am start -W -a android.settings.SETTINGS"); assertTrue(leitor.espera(9_000) { !MainActivity.visible }); Thread.sleep(900); Actions.run(hub, "screensaver"); passa("de outro aplicativo", down)
        // Início, já em casa, continua fechando.
        home(); Actions.run(hub, "screensaver"); assertTrue(leitor.espera(6_000) { MainActivity.current?.resting == true }); ins.runOnMainSync { Actions.home(app) }; assertTrue("Início acorda", leitor.espera { MainActivity.current?.resting == false })
        // Numa TV lenta, o Início ainda está a caminho quando a proteção sai: espera ele chegar antes de abrir outro lugar.
        Thread.sleep(1_800)
        // "Ver agora", nos vídeos aéreos.
        open(Place.AMBIENT); toca("Vídeo aéreo"); toca("Ver agora"); passa("por Ver agora", back)
        // O painel rápido: o bloco fecha o painel e abre a proteção.
        conf { it.copy(calmStyle = AmbientKind.LIVING, panel = listOf("screensaver")) }; home(); open(Place.CENTRAL); shot("w06-painel"); toca("Proteção de tela"); passa("pelo painel rápido")
    }

    // ---- O painel rápido, bloco por bloco ----

    private val lugares = mapOf("ambient" to Place.AMBIENT, "settings" to Place.SETTINGS, "apps" to Place.APPS, "search" to Place.SEARCH)
    private val telas = listOf("tools", "games", "calc", "timer", "sounds", "lamp").associateWith { "ToolsActivity" } + mapOf("files" to "FilesActivity", "player" to "PlayerActivity", "channels" to "ChannelsActivity", "cameras" to "CameraActivity", "desktop" to "DesktopActivity")
    private val folhas = setOf("phone", "speed", "cine", "trackpad")
    private fun letreiros() = leitor.textos().filterNot { Regex("\\d{1,2}:\\d{2}").containsMatchIn(it) }.toSet()

    /** O que abre um lugar está mesmo aberto? Nulo para o que só muda um valor ou dá um aviso. */
    private fun chegou(id: String, casa: Set<String>): Boolean? = when (id) {
        in lugares -> MainActivity.visible && MainActivity.current?.where == lugares[id]
        in telas -> Front.now?.javaClass?.simpleName == telas[id]
        "screensaver" -> MainActivity.visible && MainActivity.current?.resting == true
        in folhas -> MainActivity.visible && (letreiros() - casa).size >= 2
        else -> null
    }
    /** Abrir não basta: o defeito de 22/12 era voltar ao começo da tela inicial logo em seguida. */
    private fun fica(id: String, casa: Set<String>): Boolean {
        if (chegou(id, casa) == null) return true
        if (!leitor.espera(9_000) { chegou(id, casa) == true }) return false
        Thread.sleep(2_500); return chegou(id, casa) == true
    }
    private fun assistente() {
        sh("appops set ${app.packageName} ACCESS_RESTRICTED_SETTINGS allow"); sh("appops set ${app.packageName} SYSTEM_ALERT_WINDOW allow")
        sh("settings put secure enabled_accessibility_services ${app.packageName}/com.fglauncher.app.system.HelperService"); sh("settings put secure accessibility_enabled 1")
        assertTrue("assistente ligado", leitor.espera(12_000) { HelperService.instance != null }); ins.runOnMainSync { hub.tv.refresh() }; Thread.sleep(8_000)
    }
    private fun ponteiro() = HelperService.instance?.let { h -> runCatching { HelperService::class.java.getDeclaredField("pointer").apply { isAccessible = true }.get(h) != null }.getOrNull() }
    /** A cena, mais a janela em foco: por cima de outro aplicativo, o launcher não lê o que está na tela. */
    private fun vista() = cena() + "|" + Overs.isDark + "|" + ponteiro() + "|" + hub.nerd.open + "|" + Regex("mCurrentFocus=(.*)").findAll(sh("dumpsys window")).lastOrNull()?.groupValues?.get(1)
    private fun parada() { quieto(); var a = vista(); for (n in 1..6) { Thread.sleep(400); val b = vista(); if (a == b) return; a = b } }

    private fun blocos(ids: List<String>, fora: Boolean, fabrica: Boolean = false) {
        val mudos = ArrayList<String>(); val nome = if (fora) "w10" else "w09"
        // A TV emulada não tem tela de imagem, e o painel não mostra um bloco que ali não serviria para nada.
        for (id in ids.filter(hub.device::offers)) {
            conf { it.copy(panel = if (fabrica) Config().panel else listOf(id), rows = it.rows.filter { r -> r.id == "favorites" }, dim = 0, warmth = 0) }; home(); quieto(); val casa = letreiros()
            if (fora) { sh(if (id == "tvsettings") "am start -W -f 0x10008000 -n com.fglauncher.app.test/com.fglauncher.app.OutroApp" else "am start -W -f 0x10008000 -a android.settings.SETTINGS"); assertTrue("outro aplicativo na frente", leitor.espera(9_000) { !MainActivity.visible }); Thread.sleep(1_200) }
            parada(); val antes = vista(); val title = com.fglauncher.app.ui.blockTitle(hub, id)
            if (fora) ins.runOnMainSync { HelperService.instance!!.togglePanel() } else open(Place.CENTRAL)
            val abriu = leitor.espera(9_000) { leitor.foco() != null }; if (!abriu) { shot("$nome-$id-fechado", 0); log("o painel não abriu para $id: à vista ${MainActivity.visible}, com as teclas ${MainActivity.current?.window?.decorView?.hasWindowFocus()}, ${vista()}; ${sh("logcat -d -t 400 -s FG:I").trim().lines().takeLast(8)}") }
            assertTrue("o painel abre para $id", abriu); if (id == ids.first()) shot("$nome-painel-$id", 1_200)
            if (!leitor.espera(2_000) { leitor.focarTitulo(title) }) for (n in 1..10) { key(down, gap = 160); if (leitor.focarTitulo(title)) break }
            if (leitor.foco()?.texto?.startsWith(title) != true) { mudos += "$id: \"$title\" não apareceu no painel"; shot("$nome-$id-sumiu", 0); ins.runOnMainSync { HelperService.instance?.closePanel() }; continue }
            parada(); val aberto = vista(); key(ok)
            // Se o painel só fechou, a tela volta a ser a de antes: isso é não fazer nada.
            var fez = leitor.espera(8_000) { vista().let { it != aberto && it != antes } }; val ficou = fica(id, casa)
            // Sem o assistente, quem volta antes de 1,5 s é igual a uma tela da TV que se fechou sozinha, e o launcher tenta o jeito seguinte de abri-la.
            if (id in setOf("tvsound", "tvpicture")) Thread.sleep(5_500)
            log("bloco $id ${if (fora) "por cima de outro" else "na tela inicial"}: faz=$fez fica=$ficou (${Front.now?.javaClass?.simpleName}, ${MainActivity.current?.where}, visível ${MainActivity.visible})")
            if (!fez || !ficou) { mudos += id; shot("$nome-$id-nada", 0) } else if (id in setOf("ambient", "phone", "settings", "screensaver")) shot("$nome-$id")
            if (id == "screensaver" && ficou) { key(back); assertTrue("a tecla seguinte só acorda", leitor.espera { MainActivity.current?.resting == false } && MainActivity.visible) }
            ins.runOnMainSync { Overs.closeAll(); hub.nerd.close(); HelperService.instance?.closePanel() }; if (id == "pointer" && ponteiro() == true) ins.runOnMainSync { HelperService.instance?.togglePointer(true) }
            if (Front.now !is MainActivity) { key(back); Thread.sleep(300) }
        }
        assertEquals("todo bloco do painel faz algo que se vê", emptyList<String>(), mudos)
    }
    /** As barras mudam na hora, e a música e os avisos só aparecem quando existem. */
    private val barras = setOf("volume", "warm", "dim", "playing", "notices")

    /** O painel como vem de fábrica, na tela inicial. Primeiro com as setas, como uma pessoa: descer até Papéis de parede e apertar OK. */
    @Test fun w09_painel_de_fabrica() {
        // Com os ajustes trancados, a engrenagem do painel também pede o código.
        conf { it.copy(panel = Config().panel, lockSettings = true, pinHash = com.fglauncher.app.core.Store.hash("1234")) }; home(); open(Place.CENTRAL); toca("Ajustes"); assertTrue("pede o código", leitor.espera(6_000) { leitor.tem("Código dos ajustes") }); assertEquals(Place.HOME, MainActivity.current?.where); shot("w09-codigo"); key(back)
        conf { it.copy(lockSettings = false, pinHash = "") }; home(); open(Place.CENTRAL); assertTrue(leitor.espera(9_000) { leitor.foco() != null })
        val alvo = Actions.info(hub, "ambient").title; val fileira = listOf("games", "screensaver", "ambient", "off").map { Actions.info(hub, it).title }
        for (n in 1..12) { if (leitor.foco()?.texto in fileira) break; key(down) }
        for (k in listOf(left, left, left, right, right, right)) { if (leitor.foco()?.texto == alvo) break; key(k) }
        assertEquals("as setas chegam ao bloco", alvo, leitor.foco()?.texto); shot("w09-foco-papeis"); leitor.encurtados().let { log("encurtados no painel: $it") }; assertEquals("nenhuma letra cortada", emptyList<String>(), leitor.cortados())
        key(ok); assertTrue("abre a galeria e fica nela", fica("ambient", emptySet())); assertTrue("com imagens", galeria()); shot("w09-galeria", 2_500)
        key(back); assertTrue("Voltar traz a tela inicial", leitor.espera { MainActivity.current?.where == Place.HOME })
        blocos(Config().panel - barras - "off", fora = false, fabrica = true)
    }
    private val outros get() = Actions.fixed.map { it.id }.filter { it !in Config().panel && it !in barras && it !in setOf("home", "back", "none", "reboot", "wifi", "panel", "notices", "desktop") } + "desktop"
    @Test fun w09_painel_os_outros() = blocos(outros.let { it.take(it.size / 2) }, fora = false)
    @Test fun w09_painel_o_resto() = blocos(outros.let { it.drop(it.size / 2) }, fora = false)
    /** O mesmo painel por cima de outro aplicativo. "Último aplicativo" e os que só avisam ficam de fora: o aviso ali é da TV, e o teste não o lê. */
    @Test fun w10_por_cima_de_fabrica() { assistente(); blocos(Config().panel - barras - setOf("off", "last"), fora = true, fabrica = true) }
    @Test fun w10_por_cima_lugares() { assistente(); blocos((lugares.keys + telas.keys + folhas - Config().panel.toSet() - "desktop").toList(), fora = true) }
    @Test fun w10_por_cima_resto() { assistente(); blocos(listOf("home", "closeapp", "strip", "black", "theme", "light", "nextphoto", "volup", "voldown", "listen", "tvsettings", "desktop"), fora = true) }

    // ---- Entradas ----

    @Test fun w07_entradas() {
        val T = TvInputInfo.TYPE_TUNER; val H = TvInputInfo.TYPE_HDMI
        val raw = listOf(
            RawInput("f/.H/HW1", "HDMI 1", H, true, "f", "HDMI", connected = true), RawInput("f/.H/HW2", "HDMI 2", H, true, "f", "HDMI"), RawInput("f/.A", "AirPlay", TvInputInfo.TYPE_OTHER, true, "f", "AirPlay", connected = true),
            RawInput("com.globo.globotv/.S", "Globoplay", T, false, "com.globo.globotv", "Globoplay", launcher = true, connected = true, target = "tv/.M"),
            RawInput("com.canais/.S", "Live TV", T, false, "com.canais", "Canais", maker = true, connected = true, target = "tv/.M"), RawInput("com.sintonia/.S", "TV", T, false, "com.sintonia", "Sintonia", maker = true, connected = true, target = "tv/.M"),
        )
        val list = Inputs.pick(raw) { "globotv" in it }
        ins.runOnMainSync { hub.apps.demo(TelasTest.apps, TelasTest.covers, list) }
        conf { it.copy(rows = it.rows.filter { r -> r.id == "favorites" || r.id == "inputs" }) }; home()
        assertTrue(leitor.espera { leitor.focarTitulo("AirPlay") }); shot("w07-entradas"); log("entradas: ${leitor.textos()}")
        assertFalse("sem o Globoplay", leitor.tem("Globoplay")); assertFalse("sem repetir a TV", leitor.tem("Live TV")); assertTrue("diz para que serve", leitor.tem("Antena e internet"))
        assertEquals("ligado só no HDMI com aparelho", 1, leitor.textos().count { it == "Ligado" })
        // Segurar OK: os dados para descobrir uma entrada estranha, e esconder.
        fun menu(n: String) { assertTrue(leitor.espera { leitor.focarTitulo(n) }); Thread.sleep(300); sh("input keyevent --longpress $ok"); assertTrue("o menu abre", leitor.espera { leitor.tem("Mover") }) }
        menu("TV"); assertTrue("cada uma ainda abre sozinha", leitor.tem("Abrir só Live TV")); shot("w07-menu-tv"); toca("Detalhes", lista = true); assertTrue("os dados das duas", leitor.espera { leitor.tem("com.sintonia/.S") && leitor.tem("com.canais/.S") }); shot("w07-detalhes"); key(back, back); Thread.sleep(500)
        menu("AirPlay"); toca("Mover", lista = true); Thread.sleep(500); key(left); key(ok); Thread.sleep(400); assertEquals("mudou de lugar: ${hub.store.now.inputsOrder}", "f/.A", hub.store.now.inputsOrder.getOrNull(2)); menu("AirPlay"); toca("Esconder", lista = true); assertTrue("sumiu", leitor.espera { !leitor.tem("AirPlay") }); assertTrue("o foco fica na tela", leitor.espera { leitor.foco() != null }); shot("w07-escondida")
        com.fglauncher.app.ui.settings.openAt.value = "entradas"; open(Place.SETTINGS); assertTrue(leitor.espera { leitor.tem("Aperte OK para mostrar de novo") }); shot("w07-ajustes"); toca("AirPlay"); assertTrue(leitor.espera { hub.store.now.inputsHidden.isEmpty() })
        home(); assertTrue("voltou", leitor.espera { leitor.tem("AirPlay") })
        // Um botão que apontava para uma entrada que saiu não quebra: tem nome e avisa.
        assertEquals("Entrada", Actions.info(hub, "input:nao/.existe").title); Actions.run(hub, "input:nao/.existe"); Thread.sleep(1_500); assertTrue("o launcher continua de pé", MainActivity.current != null)
    }

    // ---- O passo a passo do site ----

    private fun janela(): List<String> { val u = androidx.test.uiautomator.UiDevice.getInstance(ins); return u.findObjects(androidx.test.uiautomator.By.clazz("android.widget.TextView")).mapNotNull { runCatching { it.text }.getOrNull() } + u.findObjects(androidx.test.uiautomator.By.clazz("android.widget.Button")).mapNotNull { runCatching { it.text }.getOrNull() } }

    /** O que a TV mostra quando alguém abre um APK num aplicativo que ainda não pode instalar, como o navegador dela. Outro aplicativo faz o papel dele, com a TV em português. */
    @Test fun w08_instalar_um_arquivo() {
        sh("appops set ${app.packageName} WRITE_SETTINGS allow"); val shell = auto; shell.adoptShellPermissionIdentity()
        try { Class.forName("com.android.internal.app.LocalePicker").getMethod("updateLocale", java.util.Locale::class.java).invoke(null, java.util.Locale.forLanguageTag("pt-BR")) } finally { shell.dropShellPermissionIdentity() }
        assertTrue("a TV está em português", leitor.espera(15_000) { "pt-rBR" in sh("am get-config") }); Thread.sleep(5_000)
        val fonte = "com.fglauncher.app.test"; sh("appops set $fonte REQUEST_INSTALL_PACKAGES default"); sh("settings put global package_verifier_enable 0"); sh("settings put global verifier_verify_adb_installs 0")
        val apk = java.io.File(app.filesDir, "minhas-fotos").apply { mkdirs() }.let { java.io.File(it, "FG-Launcher.apk") }
        java.io.File(ins.context.packageManager.getApplicationInfo("com.fglauncher.ponte.teste", 0).sourceDir).copyTo(apk, overwrite = true)
        val uri = androidx.core.content.FileProvider.getUriForFile(app, app.packageName + ".arquivos", apk); val ler = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
        home(); app.grantUriPermission(fonte, uri, ler); ins.runOnMainSync { app.startActivity(android.content.Intent().setClassName(fonte, "com.fglauncher.app.OutroApp").putExtra("instalar", uri.toString()).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or ler)) }
        var abriu = false
        for (step in 1..7) {
            Thread.sleep(3_000); shot("w08-passo-$step", 0); val t = janela(); log("instalar $step: $t")
            if (MainActivity.visible && step > 1) break
            when {
                t.any { it.equals("Abrir", true) || it.equals("Open", true) } -> { log("instalar: chegou em Abrir"); abriu = true; key(back); break }
                t.any { it.equals("Instalar", true) || it.equals("Atualizar", true) || it.equals("Install", true) || it.equals("Update", true) } -> toca2(t.first { it.equals("Instalar", true) || it.equals("Atualizar", true) || it.equals("Install", true) || it.equals("Update", true) })
                t.any { it.equals("Configurações", true) || it.equals("Settings", true) } && step == 1 -> toca2(t.first { it.equals("Configurações", true) || it.equals("Settings", true) })
                // A chave do aplicativo que vai instalar. O primeiro OK pode só trazer o foco.
                else -> {
                    // Na TV, a tela é uma lista de todos os que podem instalar, e o foco começa no primeiro: desce até o certo.
                    val u = androidx.test.uiautomator.UiDevice.getInstance(ins)
                    if (fonte in t) for (k in 1..12) { if (u.findObjects(androidx.test.uiautomator.By.focused(true)).any { o -> o.findObjects(androidx.test.uiautomator.By.clazz("android.widget.TextView")).any { runCatching { it.text }.getOrNull() == fonte } }) break; key(down) }
                    fun ligada() = janela().let { l -> l.indexOf(fonte).let { i -> if (i < 0) l.none { it.equals("Não permitido", true) || it.equals("Not allowed", true) } else l.getOrNull(i + 1).let { it.equals("Permitido", true) || it.equals("Allowed", true) } } }
                    for (k in 1..3) { key(ok); Thread.sleep(1_200); if (ligada()) break }
                    // Ligada a chave, a pergunta volta sozinha. Quem apertasse Voltar nessa hora cancelaria a instalação.
                    val so = leitor.espera(5_000) { janela().any { it.equals("Instalar", true) || it.equals("Atualizar", true) } && janela().none { it.equals("Permitido", true) } }; log("instalar: a pergunta volta sozinha: $so"); shot("w08-passo-$step-ligado", 300); if (!so) key(back) }
            }
        }
        apk.delete(); home(); assertTrue("o passo a passo chega em Abrir", abriu)
    }
    private fun toca2(texto: String) { val u = androidx.test.uiautomator.UiDevice.getInstance(ins); u.findObject(androidx.test.uiautomator.By.text(texto))?.click() }
}
