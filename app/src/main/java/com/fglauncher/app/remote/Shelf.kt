package com.fglauncher.app.remote

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.fglauncher.app.Hub
import com.fglauncher.app.core.AmbientKind
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.soft
import com.fglauncher.app.system.Notices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.ByteArrayOutputStream
import java.io.File

/** O que a página do celular pede para se vestir: capas, a capa do disco, o papel de parede da TV em miniatura e o arranjo que a pessoa fez dos botões. */
internal object Shelf {
    /** A imagem pedida, pequena e já comprimida. Só o celular que está com a página aberta pede, uma vez cada. */
    suspend fun picture(hub: Hub, q: Map<String, String>): ByteArray? = withContext(Dispatchers.Default) {
        runCatching {
            when {
                q["app"] != null -> { val pkg = q.getValue("app"); if (hub.apps.all.value.none { it.pkg == pkg }) null else hub.apps.art(pkg)?.let { a -> if (q["larga"] == "1") cover(a.banner, a.icon, a.color) else a.icon?.let { fit(it, 144, 144) } ?: cover(a.banner, null, a.color) } }
                q["disco"] != null -> Notices.playing.value?.art?.let { fit(it, 480, 480) }
                q["parede"] != null -> if (hub.store.now.ambient != AmbientKind.PHOTO) null else hub.photos.now.value?.let { p -> hub.photos.bitmap(p, 480, 270)?.let { b -> fit(b, 480, 270).also { b.recycle() } } }
                else -> null
            }
        }.getOrNull()
    }

    /** A arte larga do aplicativo ou, para quem não tem uma, o ícone no meio da cor dele: no celular, todos ficam do mesmo tamanho. */
    private fun cover(banner: Bitmap?, icon: Bitmap?, color: Int): ByteArray {
        if (banner != null) return fit(banner, 320, 180)
        val b = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(color)
        icon?.soft { i -> c.drawBitmap(i, null, RectF(112f, 42f, 208f, 138f), Paint(Paint.FILTER_BITMAP_FLAG)) }
        return pack(b).also { b.recycle() }
    }

    /** Reduz e corta para caber, sem deformar. */
    private fun fit(b: Bitmap, w: Int, h: Int): ByteArray = b.soft { s ->
        val k = minOf(1f, maxOf(w / s.width.toFloat(), h / s.height.toFloat())); val cw = minOf(s.width, (w / k).toInt()); val ch = minOf(s.height, (h / k).toInt())
        val out = Bitmap.createBitmap((cw * k).toInt().coerceAtLeast(1), (ch * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val x = (s.width - cw) / 2; val y = (s.height - ch) / 2
        Canvas(out).drawBitmap(s, Rect(x, y, x + cw, y + ch), Rect(0, 0, out.width, out.height), Paint(Paint.FILTER_BITMAP_FLAG))
        pack(out).also { out.recycle() }
    }

    @Suppress("DEPRECATION")
    private fun pack(b: Bitmap): ByteArray = ByteArrayOutputStream(24 * 1_024).also { b.compress(Bitmap.CompressFormat.WEBP, 78, it) }.toByteArray()

    // ---- O arranjo de cada celular ----

    /**
     * O navegador guarda o arranjo dos botões pelo endereço da TV, e o endereço muda quando o roteador quer. Por isso a TV guarda uma cópia, só dela, para
     * cada tipo de celular da casa. [who] é o tamanho da tela e o sistema, e nada mais.
     */
    fun kept(hub: Hub, who: String): String? = read(hub)[tag(who)]?.let { (it as? JsonPrimitive)?.contentOrNull }

    @Synchronized fun keep(hub: Hub, who: String, text: String): Boolean {
        val key = tag(who); if (key.isEmpty() || text.length > 24_000) return false
        val ok = runCatching { Store.json.parseToJsonElement(text) is JsonObject }.getOrDefault(false); if (!ok) return false
        // Os mais recentes ficam no fim: passando de doze, sai o mais antigo.
        val all = LinkedHashMap(read(hub)); all.remove(key); all[key] = JsonPrimitive(text); while (all.size > 12) all.remove(all.keys.first())
        return runCatching { val f = file(hub); val part = File(f.path + ".novo"); part.writeText(JsonObject(all).toString()); check(part.renameTo(f)) }.isSuccess
    }

    private fun tag(who: String) = who.filter { it.isLetterOrDigit() || it in "x.-" }.take(40)
    private fun file(hub: Hub) = File(hub.app.filesDir, "celulares.json")
    private fun read(hub: Hub): Map<String, kotlinx.serialization.json.JsonElement> = runCatching { Store.json.parseToJsonElement(file(hub).readText()) as JsonObject }.getOrDefault(JsonObject(emptyMap()))

    // ---- Endereços ----

    /** O endereço que a pessoa colou, completo, ou nulo se não é uma página da internet. "globo.com" vira "https://globo.com"; "sair" não vira nada. */
    fun link(text: String): String? {
        val v = Regex("""https?://\S+""", RegexOption.IGNORE_CASE).find(text)?.value ?: text.trim().takeIf { Regex("""[\w-]+(\.[\w-]+)+([/?#:]\S*)?""").matches(it) && !it.substringBefore('/').substringAfterLast('.').all(Char::isDigit) }?.let { "https://$it" } ?: return null
        return runCatching { java.net.URI(v.take(2_000)) }.getOrNull()?.takeIf { it.scheme.lowercase() in setOf("http", "https") && !it.host.isNullOrEmpty() }?.toString()
    }
}
