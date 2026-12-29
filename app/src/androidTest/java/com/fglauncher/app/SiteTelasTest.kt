package com.fglauncher.app

import android.content.Intent
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Camera
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.Lens
import com.fglauncher.app.desk.Desk
import com.fglauncher.app.desk.DeskConf
import com.fglauncher.app.desk.DesktopActivity
import com.fglauncher.app.desk.Shelf
import com.fglauncher.app.desk.Win
import com.fglauncher.app.desk.writeDoc
import com.fglauncher.app.files.FileKind
import com.fglauncher.app.football.Cups
import com.fglauncher.app.remote.Front
import com.fglauncher.app.slides.Aim
import com.fglauncher.app.ui.CameraActivity
import com.fglauncher.app.ui.PdfActivity
import com.fglauncher.app.ui.PlayerActivity
import com.fglauncher.app.ui.StageActivity
import com.fglauncher.app.ui.tools.ToolsActivity
import com.fglauncher.app.write.Doc
import com.fglauncher.app.write.Kind
import com.fglauncher.app.write.Par
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * As telas que o site mostra, em cada idioma do launcher. O que aparece nelas (nomes de aplicativos, um texto, uma apostila) é
 * inventado e vem de assets/site.json. As capturas vão para docs/assets/telas/<idioma>/.
 */
@RunWith(AndroidJUnit4::class)
class SiteTelasTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = ins.targetContext.applicationContext
    private val hub get() = Hub.get(app)
    private val ui = UiDevice.getInstance(ins)
    private val desk: Desk get() = hub.desk
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER
    private val leitor by lazy { Leitor(ins) }
    private fun sh(c: String): String = ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(c)).bufferedReader().readText()
    private fun shot(name: String, wait: Long) { Thread.sleep(wait); sh("timeout 20 screencap -p /data/local/tmp/telas/$name.png") }
    private fun key(vararg codes: Int, gap: Long = 280) = codes.forEach { sh("input keyevent $it"); Thread.sleep(gap) }
    private fun log(s: String) = android.util.Log.i("FGTESTE", s)
    private fun <T> main(f: () -> T): T { var r: Result<T>? = null; ins.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }
    private fun until(what: String, ms: Long = 25_000, f: () -> Boolean) { val t = SystemClock.uptimeMillis(); while (SystemClock.uptimeMillis() - t < ms) { if (main(f)) return; Thread.sleep(80) }; log("não aconteceu: $what") }
    private fun JSONArray.all() = (0 until length()).map { getString(it) }

    @Before fun ready() { Configurator.getInstance().setWaitForIdleTimeout(0); sh("mkdir -p /data/local/tmp/telas"); sh("settings put global hide_error_dialogs 1"); sh("appops set com.fglauncher.app MANAGE_EXTERNAL_STORAGE allow"); sh("pm grant com.fglauncher.app android.permission.DUMP") }

    @Test fun s01_europa() = fotografa("pt-BR", "pt-PT", "en-US")
    @Test fun s02_europa() = fotografa("de-DE", "it-IT", "tr-TR", "ru-RU")
    @Test fun s03_asia() = fotografa("hi-IN", "id-ID", "ja-JP", "zh-CN")
    @Test fun s04_europa() = fotografa("ar", "es-419", "fr-FR")

    /** O painel das estatísticas sobre um vídeo de verdade. À parte, porque as câmeras de mentira dos outros testes tiram o vídeo do ritmo. */
    @Test fun s05_estatisticas() {
        main { hub.store.edit { TelasTest.start } }; main { PlayerActivity.play(app, FileKind.VIDEO, listOf("/sdcard/Movies/Fiorde.mp4"), 0) }; Thread.sleep(6_000)
        for (tag in I18n.available(app).filter { it.base == null }.map { it.tag } + "pt-PT") {
            main { I18n.load(app, tag); hub.store.edit { it.copy(language = tag) }; if (hub.nerd.open) hub.nerd.close() }; Thread.sleep(700); main { hub.nerd.toggle() }
            Thread.sleep(4_000); until("o vídeo no ritmo dele em $tag", 12_000) { (hub.nerd.now.value.fps ?: 0f) > 23.4f }; log("$tag: ${main { hub.nerd.now.value }}"); shot("$tag+estatisticas", 0)
        }
        main { hub.nerd.close(); Front.now?.finish() }
    }

    private fun fotografa(vararg tags: String) {
        val all = JSONArray(ins.context.assets.open("site.json").bufferedReader().readText()).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
        val langs = I18n.available(app).filter { it.base == null }.map { it.tag }; if (langs.any { l -> all.none { it.getString("tag") == l } }) error("falta um idioma em site.json: $langs")
        val failed = ArrayList<String>(); for (t in tags) for (attempt in 1..2) { val e = runCatching { uma(all.first { it.getString("tag") == t }) }.exceptionOrNull() ?: break; log("$t, tentativa $attempt: $e"); if (attempt == 2) failed += "$t: $e" }
        org.junit.Assert.assertEquals(emptyList<String>(), failed)
    }

    private fun uma(j: JSONObject) {
        val tag = j.getString("tag"); val cams = j.getJSONArray("cameras").all()
        val (apps, covers) = TelasTest.named(j.getJSONArray("apps").all())
        main { app.getSystemService(android.app.ActivityManager::class.java).appTasks.forEach { it.finishAndRemoveTask() } }; Thread.sleep(1_500)
        main { hub.apps.demo(apps, covers, TelasTest.inputs); hub.store.edit { TelasTest.start.copy(language = tag, photoPinned = LAGO, desk = DeskConf(met = true, known = true, restore = false), cameras = listOf(Camera("a", cams[0], "yoosee", url = "rtsp://10.0.2.2:8554/onvif1", dual = true, lens = Lens.BOTH, transport = "tcp"), Camera("b", cams[1], "tapo", url = "rtsp://10.0.2.2:8554/stream1", transport = "tcp"), Camera("c", cams[2], "intelbras", url = "rtsp://10.0.2.2:8554/stream2", transport = "tcp"), Camera("d", cams[3], "tapo", url = "rtsp://10.0.2.2:8554/stream3", transport = "tcp"))) }; I18n.load(app, tag) }
        // O modo desktop em uso: um texto, a pasta da escola e a calculadora sobre o lago.
        val d = j.getJSONArray("doc").all(); val doc = Doc(listOf(Par(d[0], Kind.TITLE), Par(d[1], Kind.SUB), Par(d[2]), Par(d[3], Kind.HEAD), Par(d[4], Kind.BULLET), Par(d[5], Kind.BULLET), Par(d[6], Kind.BULLET)))
        val school = File("/sdcard/Documents/${j.getString("pasta")}").apply { deleteRecursively(); mkdirs() }; val files = j.getJSONArray("arquivos").all()
        File(school, "${d[0]}.docx").outputStream().use { writeDoc(doc, "docx", it) }; File(school, "${files[0]}.pdf").outputStream().use { writeDoc(doc, "pdf", it) }
        for (n in j.getJSONArray("pastas").all()) File(school, n).apply { mkdirs(); File(this, "1.txt").writeText("1") }; File(school, "${files[1]}.txt").writeText("240 × 15% = ?")
        File(app.filesDir, "desk-session.json").delete(); File(app.filesDir, "textos").deleteRecursively(); main { Desk.enter(hub) }; until("a mesa") { (Front.now as? DesktopActivity)?.cursor?.on == true }; Thread.sleep(1_200)
        val a = Front.now as DesktopActivity; val r = main { desk.room }; fun at(w: Win?, x: Float, y: Float, width: Float, h: Float) = main { w!!.x = r.x + r.w * x; w.y = r.y + r.h * y; w.w = r.w * width; w.h = r.h * h }
        at(main { desk.open("files", school.path) }, 0.40f, 0.05f, 0.50f, 0.56f); Thread.sleep(600); val shelf = Shelf(hub); val f = shelf.fresh(); shelf.save(f, Shelf.Text(doc)); at(main { desk.open("write", f.path) }, 0.09f, 0.16f, 0.53f, 0.74f); Thread.sleep(600)
        val c = main { desk.open("calc") }; at(c, 0.66f, 0.36f, 0.28f, 0.56f); Thread.sleep(900)
        for (k in listOf("2", "4", "0", "×", "1", "5", "%", "=")) { (ui.wait(Until.findObject(By.desc(k)), 3_000) ?: ui.findObject(By.text(k)))?.visibleBounds?.let { b -> main { a.cursor.to(b.exactCenterX(), b.exactCenterY()) }; Thread.sleep(120); key(ok) } ?: log("$tag: sem a tecla $k") }
        val px = a.resources.displayMetrics.density * desk.conf.scale / 100f; val b = main { c!!.box }; main { a.cursor.to((b.x + b.w * 0.4f) * px, (b.y + b.h * 0.93f) * px) }; shot("$tag+mesa", 1_500); main { desk.closeAll(); a.finish() }; Thread.sleep(900)
        // Uma apostila na tela da TV, com as ferramentas à mostra.
        val book = File("/sdcard/Documents/${j.getString("livro")}.pdf"); if (!book.exists()) livro(book, j.getString("capitulo"), j.getString("texto"), tag == "ar"); File(app.filesDir, "leituras.json").delete()
        main { hub.readings.of(book)?.let(hub.readings::forget); PdfActivity.open(app, book) }; until("o leitor") { (Front.now as? PdfActivity)?.open != null }; Thread.sleep(1_800); key(ok); shot("$tag+leitor", 1_100); main { Front.now?.finish() }; Thread.sleep(800)
        // A tela inicial, com o foco no primeiro favorito, e com o fundo de dunas.
        // Abaixo dos favoritos, o que ficou pela metade. As imagens são as paisagens que a página já credita.
        fun watched(app: String, title: String, detail: String, art: String?, progress: Float) = com.fglauncher.app.core.WatchCard("$app|$title", "demo.$app", title, detail, art?.let { "file:///android_asset/paisagens/mini/$it.webp" }, null, null, progress, 0, System.currentTimeMillis())
        main { hub.watch.demo(listOf(watched("cine", d[0], "", "geiranger", 0.62f), watched("serie", j.getString("livro"), j.getString("capitulo"), "ryten", 0.28f), watched("infantil", apps[7].label, "", null, 0.45f))) }
        main { app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)) }; until("a tela inicial") { MainActivity.visible }; Thread.sleep(3_500)
        shot("$tag+02-inicio-foco", 2_500)
        main { hub.store.edit { it.copy(ambient = AmbientKind.LIVING, living = "dunas") } }; shot("$tag+54-dunas", 5_000)
        // As câmeras em mosaico e o reprodutor de músicas.
        main { CameraActivity.open(app) }; shot("$tag+62-mosaico", 10_000); main { Front.now?.finish() }; Thread.sleep(900)
        val music = File("/sdcard/Midia").listFiles().orEmpty().filter { it.extension == "mp3" }.map { it.path }.sorted(); main { PlayerActivity.play(app, FileKind.MUSIC, music, 0) }; shot("$tag+81-musica", 9_000); main { Front.now?.finish() }; Thread.sleep(900)
        // Uma aula em slides, com o apontador sobre o gráfico.
        val talkFile = File("/sdcard/Documents/${d[0]}.html"); talkFile.writeText(aula(d, tag)); main { StageActivity.open(app, talkFile) }; until("a apresentação") { (Front.now as? StageActivity)?.open?.show?.let { it.ready && it.count > 1 } == true }; Thread.sleep(6_500)
        main { (Front.now as? StageActivity)?.open?.let { it.go(1) } }; Thread.sleep(1_800); main { (Front.now as? StageActivity)?.open?.let { it.aim(Aim.DOT); it.point(if (tag == "ar") 0.27f else 0.795f, 0.36f) } }; shot("$tag+apresentacao", 500); main { Front.now?.finish() }; Thread.sleep(900)
        // A tabela do Brasileirão, com os números do dia da captura.
        val repo = hub.football; val cup = Cups.of("serie-a")!!; runBlocking { repo.open(); repo.survey(); repo.current(cup)?.let { repo.load(it) } }; main { repo.heart = null; repo.followed = emptyList(); ToolsActivity.open(app, "football") }; Thread.sleep(3_000)
        for (i in 0..9) { if (leitor.focarTitulo(cup.short)) break; key(KeyEvent.KEYCODE_DPAD_DOWN, gap = 400) }; Thread.sleep(500); key(ok); until("a tabela", 40_000) { repo.current(cup)?.let { repo.season(it)?.tables?.isNotEmpty() } == true }; shot("$tag+futebol", 4_000); main { Front.now?.finish() }; Thread.sleep(900)
        log("$tag: pronto")
    }

    /** Uma apresentação de dois slides num arquivo só, como as que se fazem para uma aula: a capa e um gráfico. */
    private fun aula(d: List<String>, tag: String) = """<!doctype html><html lang="$tag" dir="${if (tag == "ar") "rtl" else "ltr"}"><meta charset="utf-8"><title>${d[0]}</title><style>
        *{margin:0;box-sizing:border-box}body{background:#0d2230;color:#f3efe4;font-family:sans-serif;overflow:hidden}
        section{position:absolute;inset:0;display:none;padding:8vh 7vw;background:radial-gradient(120% 90% at 80% 0,#1f5a6b,#0d2230 65%)}section.active{display:flex;gap:6vw;align-items:center}
        h1{font-size:7.4vw;line-height:1.04;max-width:62vw}h2{font-size:3.5vw;line-height:1.15;margin-bottom:4vh}li{font-size:2.05vw;line-height:1.35;margin:0 0 2.6vh;list-style:none;padding-inline-start:1.4vw;border-inline-start:.35vw solid #f2b35b}p{font-size:2.3vw;opacity:.8;margin-top:3vh}
        .t{flex:1.05}.g{flex:1;height:62vh;display:flex;align-items:flex-end;gap:2vw;border-bottom:.25vw solid #ffffff55}.g i{flex:1;border-radius:.9vw .9vw 0 0;background:linear-gradient(#f2b35b,#d9713f)}
        </style><body><section class="slide active"><div><h1>${d[0]}</h1><p>${d[1]}</p></div></section>
        <section class="slide"><div class="t"><h2>${d[3]}</h2><ul><li>${d[4]}<li>${d[5]}<li>${d[6]}</ul></div><div class="g"><i style="height:38%"></i><i style="height:57%"></i><i style="height:94%"></i><i style="height:71%"></i><i style="height:49%"></i></div></section>
        <script>let n=0;const s=[...document.querySelectorAll('.slide')];function go(i){n=Math.max(0,Math.min(s.length-1,i));s.forEach((e,k)=>e.classList.toggle('active',k==n))}addEventListener('keydown',e=>{if(['ArrowRight',' ','PageDown'].includes(e.key))go(n+1);if(['ArrowLeft','PageUp'].includes(e.key))go(n-1)})</script></body></html>"""

    /** Uma apostila com letra de livro. O texto se acomoda na página em qualquer escrita, também da direita para a esquerda. */
    private fun livro(f: File, chapter: String, text: String, rtl: Boolean) {
        val d = PdfDocument(); val body = (1..5).joinToString("\n\n") { text }
        for (i in 1..180) {
            val p = d.startPage(PdfDocument.PageInfo.Builder(595, 842, i).create()); val c = p.canvas; val t = TextPaint().apply { isAntiAlias = true; color = Color.rgb(30, 30, 30); textSize = 22f; typeface = android.graphics.Typeface.DEFAULT_BOLD }
            fun put(s: String, x: Float, y: Float) { c.save(); c.translate(x, y); StaticLayout.Builder.obtain(s, 0, s.length, t, 475).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(4f, 1f).build().draw(c); c.restore() }
            put(if (i == 1) chapter else f.nameWithoutExtension, 60f, 66f); t.color = Color.rgb(200, 120, 40); c.drawRect(60f, 100f, 535f, 102f, t); t.color = Color.rgb(30, 30, 30); t.typeface = android.graphics.Typeface.SERIF; t.textSize = 12.5f
            c.save(); c.clipRect(0f, 0f, 595f, 780f); put(body, 60f, 116f); c.restore(); c.drawText("$i", if (rtl) 290f else 295f, 805f, t); d.finishPage(p)
        }
        f.parentFile!!.mkdirs(); f.outputStream().use(d::writeTo); d.close()
    }

    private companion object {
        /** A paisagem que vem com o launcher e abre uma TV nova, sempre a mesma em todos os idiomas. O crédito dela está no pé do site. */
        val LAGO = listOf("pkungsleden", "Lago na trilha Kungsleden", "Trougnouf (Benoit Brummer)", "CC BY 4.0", "file:///android_asset/paisagens/mini/kungsleden.webp", "file:///android_asset/paisagens/kungsleden.webp").joinToString("\u001f")
    }
}
