package com.fglauncher.app.desk

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.fglauncher.app.Hub
import com.fglauncher.app.core.Http
import com.fglauncher.app.core.Store
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/**
 * Uma paisagem do acervo da mesa. Todas têm licença que permite acompanhar o aplicativo; o autor, a licença e o endereço de
 * origem de cada uma aparecem ao lado dela.
 * @param url vazio quando a foto vem dentro do aplicativo; preenchido, ela é baixada na primeira vez que alguém a escolhe.
 */
@Serializable
data class Picture(val id: String, val name: String, val place: String, val author: String, val license: String, val page: String, val url: String = "")

/** Os papéis de parede da mesa. */
object Pictures {
    /** Os nomes do acervo, que moram em paisagens/lista.json, para entrarem na tradução. */
    @Suppress("unused")
    private val names = listOf(k("Vila de Reine"), k("Espelho em Flakstad"), k("Fiorde de Geiranger"), k("Aurora em Lofoten"), k("Geleira em Svalbard"), k("Lago Hanhijärvi"), k("Aurora em Saana"), k("Ilha no lago Isojärvi"), k("Entardecer em Bisajärvi"), k("Outono em Pallastunturi"), k("Lago na trilha Kungsleden"), k("Outono em Skäralid"), k("Cachoeira Múlafossur"), k("Cachoeira Skógafoss"), k("Ilhas Faroé"))

    private var list: List<Picture>? = null
    fun all(hub: Hub): List<Picture> = list ?: runCatching { hub.app.assets.open("paisagens/lista.json").bufferedReader().use { Store.json.decodeFromString(ListSerializer(Picture.serializer()), it.readText()) } }.getOrDefault(emptyList()).also { list = it }
    fun of(hub: Hub, wall: String) = all(hub).firstOrNull { "pic:" + it.id == wall }

    private fun kept(hub: Hub, p: Picture) = File(File(hub.app.filesDir, "paisagens").apply { mkdirs() }, "${p.id}.jpg")
    /** Já está na TV, e abre na hora. */
    fun here(hub: Hub, p: Picture) = p.url.isEmpty() || kept(hub, p).exists()

    suspend fun fetch(hub: Hub, p: Picture, onPart: (Float) -> Unit = {}): Boolean = here(hub, p) || withContext(Dispatchers.IO) { runCatching { Http.download(p.url, kept(hub, p)) { a, b -> if (b > 0) onPart(a / b.toFloat()) } }.isSuccess }

    suspend fun mini(hub: Hub, p: Picture): ImageBitmap? = withContext(Dispatchers.IO) { runCatching { hub.app.assets.open("paisagens/mini/${p.id}.webp").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 })?.asImageBitmap() } }.getOrNull() }

    /** A imagem no tamanho da tela. Fica só na memória de vídeo, e não também na do aplicativo: numa TV fraca isso conta. */
    suspend fun load(hub: Hub, wall: String, wide: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        if (wall.startsWith("file:")) return@withContext photo(File(wall.substring(5)), wide, best = true)?.let { b -> if (Build.VERSION.SDK_INT >= 28) b.asAndroidBitmap().copy(Bitmap.Config.HARDWARE, false)?.asImageBitmap() ?: b else b }
        val p = of(hub, wall) ?: return@withContext null
        if (!here(hub, p) && !fetch(hub, p)) return@withContext mini(hub, p)
        fun read(o: BitmapFactory.Options) = (if (p.url.isEmpty()) hub.app.assets.open("paisagens/${p.id}.webp") else kept(hub, p).inputStream()).use { BitmapFactory.decodeStream(it, null, o) }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; read(o)
        var s = 1; while (o.outWidth / (s * 2) >= wide) s *= 2
        runCatching { read(BitmapFactory.Options().apply { inSampleSize = s; inPreferredConfig = if (Build.VERSION.SDK_INT >= 28) Bitmap.Config.HARDWARE else Bitmap.Config.ARGB_8888 }) }.getOrNull()?.asImageBitmap()
    }

    /** Guarda a foto escolhida fora da pasta temporária, que o Android esvazia quando quer. Só a de agora fica. */
    suspend fun keep(hub: Hub, f: File): File? = withContext(Dispatchers.IO) { val dir = File(hub.app.filesDir, "fundo-da-mesa").apply { mkdirs() }; val to = File(dir, f.name); runCatching { f.copyTo(to, overwrite = true) }.getOrNull()?.also { dir.listFiles().orEmpty().filter { it != to }.forEach { it.delete() } } }

    /** Usa uma foto da pessoa. Ela é copiada para a TV: o pendrive de onde veio pode sair a qualquer hora. */
    fun own(hub: Hub, desk: Desk, f: File) { hub.scope.launch { val k = keep(hub, f); if (k == null) hub.toast(t("A foto não pôde ser copiada para a TV")) else desk.edit { it.copy(wall = "file:${k.path}", wallNote = "") } } }

    /** A seguinte, entre as que já estão na TV. */
    fun after(hub: Hub, wall: String): String? { val l = all(hub).filter { here(hub, it) }; val i = l.indexOfFirst { "pic:" + it.id == wall }; return if (l.size < 2) null else "pic:" + l[(i + 1) % l.size].id }
}
