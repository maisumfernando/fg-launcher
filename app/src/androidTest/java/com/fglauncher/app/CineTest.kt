package com.fglauncher.app

import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.Configurator
import com.fglauncher.app.cine.CineWhere
import com.fglauncher.app.cine.Greeting
import com.fglauncher.app.cine.Meeting
import com.fglauncher.app.cine.Note
import com.fglauncher.app.cine.Parcel
import com.fglauncher.app.cine.Peer
import com.fglauncher.app.cine.TvLink
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.I18n
import com.fglauncher.app.system.HelperService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.sin

/** O launcher recebendo a câmera de um celular de mentira, que conversa e transmite vídeo como o FG Cine. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class CineTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long = 900) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png"); runCatching { Leitor(ins).cortados() }.getOrDefault(emptyList()).ifEmpty { null }?.let { android.util.Log.i("FGTESTE", "LETRA CORTADA em $name: $it") }; Leitor(ins).confere(name) }
    @org.junit.After fun letras() = org.junit.Assert.assertEquals("a letra do item em foco se lê em toda captura", emptyList<String>(), Leitor.acerto().take(12))
    private fun key(vararg codes: Int, gap: Long = 320) = codes.forEach { sh("input keyevent $it"); Thread.sleep(gap) }
    private fun home() { ins.runOnMainSync { app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)) }; repeat(40) { if (!MainActivity.visible) Thread.sleep(250) }; Thread.sleep(if (warm) 1_600 else 9_000); warm = true }
    /** No emulador, a primeira tela demora: o desenho do fundo é feito pelo processador. */
    private var warm = false
    private val right = KeyEvent.KEYCODE_DPAD_RIGHT; private val down = KeyEvent.KEYCODE_DPAD_DOWN; private val ok = KeyEvent.KEYCODE_DPAD_CENTER; private val back = KeyEvent.KEYCODE_BACK

    private fun <T : Any> until(what: String, limit: Long = 15_000, get: () -> T?): T {
        val end = SystemClock.elapsedRealtime() + limit
        while (SystemClock.elapsedRealtime() < end) { get()?.let { return it }; Thread.sleep(30) }
        shot("falhou-${what.replace(' ', '-')}", 0)
        Log.i("FGTESTE", "parou em: $what; ${hub.cine.state.value.let { "onde=${it.where} imagem=${it.picture} tamanho=${it.size} problema=${it.trouble} celular=${it.phone}" }}")
        throw AssertionError("Não aconteceu a tempo: $what")
    }
    private fun yes(b: Boolean) = if (b) true else null

    /** O celular: apresenta-se, obedece aos pedidos da TV e desenha uma pessoa num cenário, em movimento. */
    private class FakePhone {
        val me = Peer("celular-de-teste", "Pura 80 Pro")
        var secret: ByteArray? = null
        val heard = LinkedBlockingQueue<Note>()
        @Volatile var meeting: Meeting? = null
        @Volatile var size = 1920 to 1080
        @Volatile var recording = false
        @Volatile var look = ""
        @Volatile private var live = false
        private val looks = listOf("cromo_suave" to "Cromo Suave", "cinema_ambar" to "Cinema Âmbar", "retrato_pele" to "Retrato Pele", "noite_neon" to "Noite Neon", "pb_classico" to "P&B Clássico", "sepia" to "Sépia", "verao" to "Verão", "inverno" to "Inverno")

        fun call(): Meeting {
            val m = Greeting.asPhone(Socket(InetAddress.getLoopbackAddress(), TvLink.PORT), me) { secret }
            m.wire.patience(60_000)
            meeting = m
            return m
        }

        fun talk() {
            val m = checkNotNull(meeting)
            m.wire.send(Note.of("looks", "n" to looks.size, *looks.flatMapIndexed { i, (id, name) -> listOf("i$i" to id, "n$i" to name) }.toTypedArray()))
            tell()
            thread(isDaemon = true) {
                runCatching {
                    while (true) {
                        val n = m.wire.receive().note()
                        if (n.kind != "ping") heard += n
                        when (n.kind) {
                            "ping" -> m.wire.send(Note("pong"))
                            "play" -> { Log.i("FGTESTE", "a TV pediu a imagem"); stream() }
                            "stop" -> live = false
                            "record" -> { recording = !recording; tell() }
                            "look" -> { look = n["id"].orEmpty(); tell() }
                        }
                    }
                }
                live = false
            }
        }

        fun tell() = checkNotNull(meeting).wire.send(Note.of("state", "ready" to true, "mode" to "Vídeo", "format" to "4K 30", "rec" to recording, "s" to if (recording) 12 else 0, "look" to look, "looks" to true, "mic" to true))

        fun turn(w: Int, h: Int) { size = w to h; stream() }

        private var worker: Thread? = null

        @Synchronized private fun stream() {
            live = false; worker?.join(1_500); live = true
            val (w, h) = size
            val m = checkNotNull(meeting)
            worker = thread(isDaemon = true) {
                val codec = MediaCodec.createEncoderByType("video/avc")
                codec.configure(MediaFormat.createVideoFormat("video/avc", w, h).apply { setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface); setInteger(MediaFormat.KEY_BIT_RATE, 8_000_000); setInteger(MediaFormat.KEY_FRAME_RATE, 30); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1) }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                Log.i("FGTESTE", "transmitindo com ${codec.name}")
                val surface = codec.createInputSurface()
                codec.start()
                val info = MediaCodec.BufferInfo()
                runCatching {
                    var n = 0
                    while (live) {
                        surface.lockHardwareCanvas().let { c -> scene(c, w.toFloat(), h.toFloat(), n++ / 30f); surface.unlockCanvasAndPost(c) }
                        while (true) {
                            val i = codec.dequeueOutputBuffer(info, 8_000)
                            if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                                val f = codec.outputFormat
                                val headers = listOf("csd-0", "csd-1").mapNotNull { f.getByteBuffer(it) }.map { b -> ByteArray(b.remaining()).also { b.duplicate().get(it) } }.fold(ByteArray(0)) { a, b -> a + b }
                                m.wire.send(Parcel.SETUP, Parcel.setup(w, h, headers))
                                continue
                            }
                            if (i < 0) break
                            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) m.wire.send(Parcel.FRAME, Parcel.frame(info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0, info.presentationTimeUs, codec.getOutputBuffer(i)!!.apply { position(info.offset); limit(info.offset + info.size) }))
                            codec.releaseOutputBuffer(i, false)
                        }
                        Thread.sleep(12)
                    }
                }.onFailure { Log.i("FGTESTE", "transmissão: $it") }
                runCatching { codec.stop() }; codec.release(); surface.release()
            }
        }

        private fun scene(c: Canvas, w: Float, h: Float, t: Float) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            if (look == "pb_classico") p.colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) })
            p.shader = LinearGradient(0f, 0f, w, h, intArrayOf(0xFF38445A.toInt(), 0xFF7A5C4C.toInt(), 0xFF2A2430.toInt()), null, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, p)
            p.shader = RadialGradient(w * 0.2f, h * 0.25f, h * 0.7f, 0xCCFFC98A.toInt(), 0, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, p); p.shader = null
            val u = minOf(w, h); val x = w / 2 + sin(t * 1.4f) * u * 0.03f; val y = h * 0.5f
            p.color = 0xFF27465E.toInt(); c.drawRoundRect(RectF(x - u * 0.34f, y + u * 0.13f, x + u * 0.34f, y + u * 1.2f), u * 0.2f, u * 0.2f, p)
            p.color = 0xFFB97F5E.toInt(); c.drawRoundRect(RectF(x - u * 0.07f, y, x + u * 0.07f, y + u * 0.22f), u * 0.05f, u * 0.05f, p)
            p.color = 0xFFCF9572.toInt(); c.drawOval(RectF(x - u * 0.145f, y - u * 0.25f, x + u * 0.145f, y + u * 0.12f), p)
            p.color = 0xFF2B1D17.toInt(); c.drawArc(RectF(x - u * 0.16f, y - u * 0.28f, x + u * 0.16f, y + u * 0.04f), 180f, 180f, true, p)
            p.color = Color.WHITE; c.drawCircle(x - u * 0.052f, y - u * 0.05f, u * 0.014f, p); c.drawCircle(x + u * 0.052f, y - u * 0.05f, u * 0.014f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = u * 0.01f; c.drawArc(RectF(x - u * 0.05f, y - u * 0.02f, x + u * 0.05f, y + u * 0.06f), 20f, 140f, false, p)
        }

        fun drop() { live = false; meeting?.wire?.close(); meeting = null }
        fun leave() { live = false; runCatching { meeting?.wire?.send(Note("bye")) }; Thread.sleep(200); drop() }
    }

    @Before fun ready() {
        Configurator.getInstance().setWaitForIdleTimeout(0)
        sh("mkdir -p /data/local/tmp/telas")
        ins.runOnMainSync { hub.apps.demo(TelasTest.apps, TelasTest.covers, TelasTest.inputs); hub.store.edit { Config(onboarded = true, language = "pt-BR", favorites = TelasTest.apps.map { it.pkg }.take(7), calmAfter = 0, clickSound = false, homeGuard = false) }; I18n.load(app, "pt-BR") }
        sh("appops set ${app.packageName} SYSTEM_ALERT_WINDOW allow")
        until("a TV à espera") { yes(runCatching { Socket(InetAddress.getLoopbackAddress(), TvLink.PORT).close() }.isSuccess) }
    }

    @Test fun a_camera_na_tv() {
        // A TV responde ao chamado na rede.
        DatagramSocket().use { s ->
            s.soTimeout = 2_000
            val q = TvLink.CALL.toByteArray(); val p = DatagramPacket(ByteArray(300), 300)
            until("resposta ao chamado", 20_000) { s.send(DatagramPacket(q, q.size, InetAddress.getLoopbackAddress(), TvLink.PORT)); yes(runCatching { s.receive(p) }.isSuccess) }
            val (tv, port) = checkNotNull(TvLink.readAnswer(String(p.data, 0, p.length)))
            Log.i("FGTESTE", "a TV respondeu: ${tv.name} na porta $port")
        }
        home()
        val phone = FakePhone()
        val m = phone.call()
        assertTrue("ninguém se conhece ainda", !m.trusted)
        m.wire.send(Note("pair"))
        val ask = until("a pergunta") { hub.cine.state.value.ask }
        assertEquals("o mesmo número nos dois lados", m.code, ask.code)
        shot("c01-autorizar", 1_600); key(ok); shot("c02-falta-o-celular", 1_000)
        assertEquals("accept", m.wire.receive().note().kind)
        phone.secret = m.secret
        m.wire.send(Note("accept"))
        phone.talk()
        // Autorizada agora, a imagem já abre em tela cheia.
        val from = SystemClock.elapsedRealtime()
        until("imagem") { yes(hub.cine.state.value.picture) }
        Log.i("FGTESTE", "do sim à imagem na tela: ${SystemClock.elapsedRealtime() - from} ms")
        shot("c03-controles", 900); shot("c04-limpa", 6_000)
        key(right); shot("c05-controles-de-volta", 700)
        key(ok); until("gravar pelo controle") { yes(phone.recording) }; shot("c06-gravando", 700)
        key(ok); until("parar pelo controle") { yes(!phone.recording) }
        key(right, ok, gap = 600); shot("c07-perfis-de-cor", 900); key(down, down, down, down, down, ok); until("perfil escolhido pela TV") { yes(phone.look == "pb_classico") }; shot("c08-preto-e-branco", 900)
        key(back, gap = 700); key(right, right, right, ok); shot("c09-precisa-de-fone", 1_000); key(back)
        assertTrue("sem fone, sem som", !hub.cine.state.value.sound)
        phone.turn(1080, 1920); until("em pé") { yes(hub.cine.state.value.size == 1080 to 1920) }; shot("c10-em-pe", 6_500)
        phone.turn(1920, 1080); until("deitada") { yes(hub.cine.state.value.size == 1920 to 1080) }

        // Janela pequena por cima de outro aplicativo, sem o assistente ligado, como na edição leve.
        ins.runOnMainSync { hub.cine.open(CineWhere.FLOAT) }; Thread.sleep(1_500)
        sh("am start -n ${app.packageName}.test/com.fglauncher.app.OutroApp"); shot("c11-janela-sobre-outro-app", 3_500)
        assertEquals(CineWhere.FLOAT, hub.cine.state.value.where)
        key(right, right); shot("c12-o-controle-continua-no-app", 700)
        phone.turn(1080, 1920); shot("c13-janela-em-pe", 3_000); phone.turn(1920, 1080)
        ins.runOnMainSync { hub.store.edit { it.copy(cineCorner = 2, cineSize = 2) } }; shot("c14-outro-canto-grande", 1_500)
        ins.runOnMainSync { hub.store.edit { it.copy(cineCorner = 0, cineSize = 1) } }
        home(); shot("c15-janela-sobre-o-launcher", 1_500)
        ins.runOnMainSync { hub.pending.value = Place.CENTRAL }; shot("c16-painel-rapido", 9_000); key(back)
        ins.runOnMainSync { hub.cine.open(CineWhere.FULL) }; Thread.sleep(2_000); until("de volta à tela cheia") { yes(hub.cine.state.value.picture) }; shot("c17-de-volta-a-tela-cheia", 5_500)

        // A rede cai, e volta sozinha.
        phone.drop(); shot("c18-perdeu-o-celular", 3_500)
        val again = phone.call(); assertTrue("agora se conhecem", again.trusted); phone.talk()
        until("imagem de volta") { yes(hub.cine.state.value.picture) }; shot("c19-voltou", 1_000)
        key(back, gap = 900); if (hub.cine.state.value.where == CineWhere.FULL) key(back, gap = 900)
        assertEquals(CineWhere.NONE, hub.cine.state.value.where)
        until("o celular para de transmitir") { phone.heard.poll(100, TimeUnit.MILLISECONDS)?.takeIf { it.kind == "stop" } }
        home(); key(down, down, down); shot("c20-inicio-com-cartao", 1_500)
        phone.leave()
    }

    @Test fun b_convite() {
        val phone = FakePhone()
        val m = phone.call(); m.wire.send(Note("pair")); until("pergunta") { hub.cine.state.value.ask }.yes(); m.wire.receive(); phone.secret = m.secret; m.wire.send(Note("accept")); phone.talk()
        until("tela cheia") { yes(hub.cine.state.value.where == CineWhere.FULL) }; Thread.sleep(1_500)
        ins.runOnMainSync { hub.cine.close() }; phone.leave(); Thread.sleep(1_200)

        home()
        val from = SystemClock.elapsedRealtime()
        phone.call(); phone.talk()
        until("reconhecido") { hub.cine.state.value.phone }
        Log.i("FGTESTE", "reconhecido em ${SystemClock.elapsedRealtime() - from} ms")
        shot("c30-convite", 1_300); key(ok); until("aceito") { yes(hub.cine.state.value.picture) }; key(back, back); phone.leave(); Thread.sleep(1_500)

        // Com outro aplicativo na frente.
        sh("am start -n ${app.packageName}.test/com.fglauncher.app.OutroApp"); Thread.sleep(2_500)
        phone.call(); phone.talk(); shot("c31-convite-sobre-outro-app", 1_800)
        key(right, ok, gap = 500); until("janela pequena") { yes(hub.cine.state.value.where == CineWhere.FLOAT && hub.cine.state.value.picture) }; shot("c32-aceito-na-janela", 1_000)
        ins.runOnMainSync { hub.cine.close() }

        // Agora com o assistente do controle ligado: as janelas passam por ele.
        val me = app.packageName
        sh("settings put secure enabled_accessibility_services $me/com.fglauncher.app.system.HelperService"); sh("settings put secure accessibility_enabled 1")
        until("assistente") { HelperService.instance }
        Thread.sleep(1_800)
        ins.runOnMainSync { hub.cine.open(CineWhere.FLOAT) }; until("janela pelo assistente") { yes(hub.cine.state.value.picture) }
        ins.runOnMainSync { HelperService.instance?.togglePanel() }; shot("c33-painel-por-cima", 3_000); ins.runOnMainSync { HelperService.instance?.closePanel() }
        sh("settings delete secure enabled_accessibility_services"); Thread.sleep(1_500)
        Log.i("FGTESTE", "depois de desligar o assistente: ${hub.cine.state.value.where} imagem=${hub.cine.state.value.picture}")
        ins.runOnMainSync { hub.cine.close() }; phone.leave()

        home(); ins.runOnMainSync { com.fglauncher.app.ui.settings.openAt.value = "celular"; hub.pending.value = Place.SETTINGS }; Thread.sleep(1_500); key(right, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_UP, down, ok, gap = 500); shot("c34-ajustes-do-fg-cine", 1_200)
        ins.runOnMainSync { hub.cine.forget(phone.me.id) }; shot("c35-sem-celular", 900); key(back, back)
    }

    /** Trocar o idioma refaz o clima na unidade dele, sem esperar a próxima consulta. */
    @Test fun c_clima_na_unidade_do_idioma() {
        ins.runOnMainSync {
            I18n.load(app, "en-US")
            hub.store.edit { it.copy(language = "en-US", city = "São Paulo", lat = -23.55, lon = -46.63, uses = TelasTest.apps.takeLast(4).mapIndexed { i, a -> a.pkg to com.fglauncher.app.core.AppUse(9 - i, System.currentTimeMillis() - i * 60_000, List(24) { 5 - i }) }.toMap()) }
        }
        until("clima em Fahrenheit", 40_000) { hub.weather.now.value?.takeIf { it.temp > 45 } }
        ins.runOnMainSync { I18n.load(app, "pt-BR"); hub.store.edit { it.copy(language = "pt-BR") } }
        until("clima em Celsius", 40_000) { hub.weather.now.value?.takeIf { it.temp < 45 } }
        home(); key(right, right); shot("02-inicio-foco", 2_500)
    }
}
