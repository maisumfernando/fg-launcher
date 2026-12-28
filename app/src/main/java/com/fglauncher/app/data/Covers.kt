package com.fglauncher.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import com.fglauncher.app.core.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * As capas que a pessoa escolhe para os aplicativos, cada uma numa cópia pequena e só dela. Até a 1.6 ficava guardado apenas o caminho da foto: apagada
 * a foto, ou enviada outra com o mesmo nome, a capa continuava na tela pela memória e sumia quando a TV reiniciava.
 */
class Covers(app: Context, private val store: Store) {
    private val folder = File(app.filesDir, "capas")
    /** As imagens enviadas só para servir de capa, sem virar papel de parede. */
    val sent = File(app.filesDir, "capas-enviadas")
    private val inbox = File(app.getExternalFilesDir(null) ?: app.filesDir, "recebidos")
    /** O aplicativo que espera a imagem que está vindo do celular. */
    @Volatile var awaiting: String? = null

    /** Tudo o que pode ser capa: o que veio para isso, os papéis de parede e as imagens que estão em Recebidos. A mais nova primeiro. */
    fun choices(photos: File): List<File> = (listOf(sent, photos).flatMap { it.listFiles().orEmpty().toList() } + inbox.listFiles().orEmpty().filter { it.extension.lowercase() in IMAGES }).filter { it.isFile }.sortedByDescending { it.lastModified() }.take(200)

    /** O nome da cópia diz de que foto ela veio: a lista sabe qual está em uso, e outra foto com o mesmo nome é outra capa. */
    private fun spot(pkg: String, photo: File) = File(folder, "$pkg~${Integer.toHexString("${photo.name}|${photo.length()}|${photo.lastModified()}".hashCode())}.webp")

    /** A foto de que saiu a capa em uso, se ela ainda está na TV. */
    fun source(pkg: String, photos: List<File>): File? = store.now.covers[pkg]?.let { now -> photos.firstOrNull { it.path == now || spot(pkg, it).path == now } }

    /** Põe a foto como capa, ou volta à original quando ela é nula. Falso: a imagem não abriu, e nada mudou. */
    suspend fun wear(pkg: String, photo: File?): Boolean = withContext(Dispatchers.IO) {
        val copy = photo?.let { keep(pkg, it) ?: return@withContext false }
        store.edit { it.copy(covers = if (copy == null) it.covers - pkg else it.covers + (pkg to copy.path)) }
        // Gravado na hora: há quem troque a capa e desligue a TV na tomada para conferir.
        store.flush(); true
    }

    /** As capas de quem vem da 1.6, ou de uma configuração importada, ganham a cópia delas enquanto a foto ainda existe. Sem a foto, vale a original. */
    suspend fun settle() = withContext(Dispatchers.IO) {
        for ((pkg, path) in store.now.covers.filterValues { File(it).parentFile != folder }) {
            val photo = File(path); val copy = if (photo.exists()) keep(pkg, photo) ?: continue else null
            store.edit { if (it.covers[pkg] != path) it else it.copy(covers = if (copy == null) it.covers - pkg else it.covers + (pkg to copy.path)) }
        }
        // As que saíram de uso ficam um tempo, para uma cópia antiga das configurações ainda as encontrar. São pequenas, mas não se juntam para sempre.
        val used = store.now.covers.values.toSet()
        folder.listFiles().orEmpty().filter { it.path !in used }.sortedByDescending { it.lastModified() }.drop(60).forEach { it.delete() }
    }

    private fun keep(pkg: String, photo: File): File? = runCatching {
        val to = spot(pkg, photo); if (to.length() > 0) return to
        val b = read(photo, 640, 640) ?: return null
        folder.mkdirs(); val part = File(folder, "chegando")
        @Suppress("DEPRECATION") part.outputStream().use { o -> check(b.compress(Bitmap.CompressFormat.WEBP, 92, o)); o.flush(); runCatching { o.fd.sync() } }
        check(part.renameTo(to)); to
    }.getOrNull()

    companion object {
        private val IMAGES = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif")
        /** A imagem já perto do tamanho pedido, e de pé: uma foto de celular aberta inteira ocupa dezenas de megas, e deitada, se a posição dela não for lida. */
        fun read(f: File, w: Int, h: Int): Bitmap? = (if (Build.VERSION.SDK_INT >= 28) runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { d, info, _ ->
                val k = maxOf(w / info.size.width.toFloat(), h / info.size.height.toFloat()).coerceAtMost(minOf(1f, 2048f / maxOf(info.size.width, info.size.height)))
                d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1)); d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }.getOrNull() else null) ?: runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
            var s = 1; while (o.outWidth / (s * 2) >= w && o.outHeight / (s * 2) >= h || maxOf(o.outWidth, o.outHeight) / s > 2048) s *= 2
            BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
        }.getOrNull()

        /** O meio da imagem, no formato do cartão. */
        fun cut(b: Bitmap, w: Int, h: Int): Bitmap {
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val k = maxOf(w / b.width.toFloat(), h / b.height.toFloat()); val x = (w - b.width * k) / 2; val y = (h - b.height * k) / 2
            Canvas(out).drawBitmap(b, null, RectF(x, y, x + b.width * k, y + b.height * k), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)); return out
        }
    }
}
