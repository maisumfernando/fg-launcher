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

    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 700) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png") }
    private fun key(vararg k: Int, gap: Long = 260) = k.forEach { sh("input keyevent $it"); Thread.sleep(gap) }
    private fun conf(change: (Config) -> Config) { ins.runOnMainSync { hub.store.edit(change) }; Thread.sleep(250) }
    private fun home() { ins.runOnMainSync { Actions.home(app) }; leitor.espera(12_000) { MainActivity.visible }; Thread.sleep(1_000) }
    private fun open(p: Place) { ins.runOnMainSync { hub.pending.value = p }; Thread.sleep(1_300) }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    private fun toca(texto: String) { assertTrue("há \"$texto\": ${leitor.textos().take(40)}", leitor.espera(6_000) { leitor.focarTitulo(texto) }); Thread.sleep(300); key(ok) }

    @Before fun ready() {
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
                val f = list.firstNotNullOfOrNull { runCatching { hub.photos.file(it) }.getOrNull() }
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; f?.let { BitmapFactory.decodeFile(it.path, o) }
                val detour = if (s.id == "best") hub.photos.detour.value?.let { " (reserva: $it)" }.orEmpty() else ""
                log("acervo ${s.name} / ${name.ifEmpty { "Tudo" }}: ${list.size} imagens, a primeira com ${o.outWidth}x${o.outHeight}$detour ${why ?: ""}")
                if (list.size < 5 || o.outWidth < 1200 || detour.isNotEmpty()) bad += "${s.name} / $name: ${list.size}, ${o.outWidth} $detour ${why ?: ""}"
                if (list.any { PhotoRepo.rude(it.title) || PhotoRepo.rude(it.license) }) bad += "${s.name} / $name: palavra que não pode aparecer"
                Thread.sleep(600)
            }
        }
        assertEquals("todos os temas trazem imagens", emptyList<String>(), bad)
    }

    private fun galeria(ms: Long = 25_000) = leitor.espera(ms) { leitor.pecas().count { it.botao && it.caixa.height > 150 && it.caixa.top > 250 } >= 4 || leitor.tem("As imagens não vieram") }

    @Test fun w02_galeria_com_o_controle() {
        home(); open(Place.AMBIENT); galeria()
        for (n in listOf("Paisagens", "Mais votados", "Comunidades", "NASA", "Wikimedia Commons", "Foto do dia")) {
            toca(n); assertTrue("$n traz imagens", galeria()); assertFalse("$n: ${leitor.textos().take(30)}", leitor.tem("As imagens não vieram")); shot("w02-${n.lowercase().replace(' ', '-')}", 2_500)
            assertFalse("a palavra não aparece em $n", leitor.textos().any { PhotoRepo.rude(it) })
        }
        // Os temas novos: escolher um, descer até as fotos e usar a primeira.
        toca("Paisagens"); galeria(); toca("Cachoeiras"); assertTrue(galeria()); key(down); Thread.sleep(500)
        val f = leitor.foco(); assertTrue("o foco desceu para as fotos: $f", f != null && f.caixa.height > 150); shot("w02-cachoeiras")
        key(ok); assertTrue("a foto vira papel de parede", leitor.espera(40_000) { hub.store.now.photoPinned.isNotEmpty() }); key(back); shot("w02-inicio-com-foto", 4_000)
        // Trocar depressa de acervo, antes de o anterior responder: só vale o último.
        conf { it.copy(photoPinned = "") }; open(Place.AMBIENT); toca("The Met"); toca("Cleveland Museum of Art"); toca("Mais votados"); assertTrue(galeria()); Thread.sleep(9_000)
        assertFalse("a resposta atrasada não apaga as imagens", leitor.tem("As imagens não vieram")); assertTrue(galeria(1_000)); shot("w02-troca-rapida")
    }

    @Test fun w03_quando_a_rede_falha() {
        // O Wallhaven bloqueado: entram as da Wikipédia, a tela diz por quê e "Tentar de novo" volta ao Wallhaven.
        home(); open(Place.AMBIENT); galeria(); hub.photos.leave(UnknownHostException("wallhaven.cc"))
        toca("Mais votados"); assertTrue(galeria()); assertTrue("diz o motivo: ${leitor.textos().take(30)}", leitor.tem("Wallhaven")); assertTrue(leitor.tem("fotos em destaque da Wikipédia")); shot("w03-reserva", 2_500)
        toca("Tentar de novo"); assertTrue("o Wallhaven volta", leitor.espera(20_000) { !leitor.tem("fotos em destaque da Wikipédia") && !leitor.tem("As imagens não vieram") }); assertTrue(galeria())
        assertTrue("o foco não se perde: ${leitor.foco()}", leitor.espera { leitor.foco() != null })
        // Sem internet nenhuma.
        sh("cmd connectivity airplane-mode enable"); sh("svc wifi disable"); sh("svc data disable"); Thread.sleep(3_000)
        try {
            toca("NASA"); assertTrue("avisa em vez de ficar vazio: ${leitor.textos().take(30)}", leitor.espera(45_000) { leitor.tem("As imagens não vieram") }); assertTrue(leitor.tem("NASA")); assertTrue(leitor.tem("Tentar de novo")); shot("w03-sem-internet")
        } finally { sh("cmd connectivity airplane-mode disable"); sh("svc wifi enable"); sh("svc data enable") }
        leitor.espera(30_000) { runCatching { java.net.URL("https://images-api.nasa.gov/search?q=moon").openStream().close() }.isSuccess }
        toca("Tentar de novo"); assertTrue(galeria(45_000)); assertFalse("as imagens voltam", leitor.tem("As imagens não vieram")); shot("w03-voltou", 2_000)
    }

    // ---- Atalhos ----

    /** O que se vê e o que se ouve agora, para saber se um atalho fez alguma coisa. O relógio não conta. */
    private fun cena(): String {
        val audio = app.getSystemService(AudioManager::class.java)
        val clock = Regex("\\d{1,2}:\\d{2}")
        return listOf(Front.now?.javaClass?.simpleName, MainActivity.visible, MainActivity.current?.where, MainActivity.current?.resting, Overs.fiveOpen, leitor.textos().filterNot { clock.containsMatchIn(it) }.toSet().hashCode(), hub.store.now.hashCode(), audio.getStreamVolume(AudioManager.STREAM_MUSIC), audio.isStreamMute(AudioManager.STREAM_MUSIC)).joinToString("|")
    }
    private fun quieto() { var a = cena(); var same = 0; val end = System.currentTimeMillis() + 9_000; while (same < 5 && System.currentTimeMillis() < end) { Thread.sleep(300); val b = cena(); if (a == b) same++ else { same = 0; a = b } } }

    private fun atalhos(ids: List<String>) {
        val mudos = ArrayList<String>()
        for (id in ids) {
            conf { it.copy(shortcuts = listOf(id, "search"), rows = it.rows.filter { r -> r.id == "favorites" || r.id == "shortcuts" }, dim = 0, warmth = 0) }; home()
            val title = Actions.info(hub, id).title
            if (!leitor.espera(6_000) { leitor.focarTitulo(title) }) { mudos += "$id: \"$title\" não apareceu na fileira"; continue }
            // A barra do volume e os avisos curtos somem sozinhos: antes de apertar, a tela tem de estar parada.
            quieto(); val before = cena(); key(ok)
            val did = leitor.espera(7_000) { cena() != before }
            log("atalho $id: " + if (did) "faz (${Front.now?.javaClass?.simpleName}, ${MainActivity.current?.resting})" else "NADA"); if (!did) { mudos += id; shot("w04-$id-nada", 0) }
            if (id == "screensaver") { Thread.sleep(2_500); assertTrue("a proteção de tela fica aberta", MainActivity.current?.resting == true); shot("w04-protecao"); key(back); assertTrue("a tecla seguinte acorda", leitor.espera { MainActivity.current?.resting == false }) }
            ins.runOnMainSync { Overs.closeAll() }; if (Front.now !is MainActivity) key(back)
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
        // "Ver agora", nos vídeos aéreos.
        open(Place.AMBIENT); toca("Vídeo aéreo"); toca("Ver agora"); passa("por Ver agora", back)
        // O painel rápido: o bloco fecha o painel e abre a proteção.
        conf { it.copy(calmStyle = AmbientKind.LIVING, panel = listOf("screensaver")) }; home(); open(Place.CENTRAL); shot("w06-painel"); toca("Proteção de tela"); passa("pelo painel rápido")
    }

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
        assertFalse("sem o Globoplay", leitor.tem("Globoplay")); assertFalse("sem repetir a TV", leitor.tem("Live TV")); assertTrue("diz para que serve", leitor.tem("Antena e canais pela internet"))
        assertEquals("ligado só no HDMI com aparelho", 1, leitor.textos().count { it == "Ligado" })
        // Segurar OK: os dados para descobrir uma entrada estranha, e esconder.
        fun menu(n: String) { assertTrue(leitor.espera { leitor.focarTitulo(n) }); Thread.sleep(300); sh("input keyevent --longpress $ok"); assertTrue("o menu abre", leitor.espera { leitor.tem("Mover para a esquerda") }) }
        menu("TV"); assertTrue("cada uma ainda abre sozinha", leitor.tem("Abrir só Live TV")); assertTrue("os dados das duas", leitor.tem("com.sintonia/.S")); shot("w07-menu-tv"); key(back); Thread.sleep(500)
        menu("AirPlay"); toca("Mover para a esquerda"); assertEquals("mudou de lugar", "f/.A", hub.store.now.inputsOrder.getOrNull(1)); toca("Esconder"); assertTrue("sumiu", leitor.espera { !leitor.tem("AirPlay") }); assertTrue("o foco fica na tela", leitor.espera { leitor.foco() != null }); shot("w07-escondida")
        com.fglauncher.app.ui.settings.openAt.value = "entradas"; open(Place.SETTINGS); assertTrue(leitor.espera { leitor.tem("Aperte OK para mostrar de novo") }); shot("w07-ajustes"); toca("AirPlay"); assertTrue(leitor.espera { hub.store.now.inputsHidden.isEmpty() })
        home(); assertTrue("voltou", leitor.espera { leitor.tem("AirPlay") })
        // Um botão que apontava para uma entrada que saiu não quebra: tem nome e avisa.
        assertEquals("Entrada", Actions.info(hub, "input:nao/.existe").title); Actions.run(hub, "input:nao/.existe"); Thread.sleep(1_500); assertTrue("o launcher continua de pé", MainActivity.current != null)
    }
}
