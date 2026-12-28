package com.fglauncher.app.core

import kotlinx.serialization.Serializable

/** Uma linha da lista "a seguir" da TV, do jeito que o aplicativo de vídeo a escreveu. */
data class NextRow(
    val id: Long, val pkg: String, val type: Int, val title: String, val detail: String, val art: String?, val intent: String?,
    val length: Long, val position: Long, val engaged: Long, val shown: Boolean,
)

/** Algo que se assistiu nesta TV, lembrado pelo próprio launcher. Fica só aqui. [title] vazio: o aplicativo não disse o que era. */
@Serializable
data class Seen(
    val pkg: String, val title: String, val by: String = "", val art: String? = null, val link: String? = null,
    val at: Long = 0, val length: Long = 0, val position: Long = 0,
) {
    val key: String get() = "$pkg|${Watching.plain(title)}"
}

/** Um cartão de "Continuar assistindo". [progress] nulo: o aplicativo não disse a duração. */
data class WatchCard(
    val key: String, val pkg: String, val title: String, val detail: String, val art: String?, val intent: String?, val link: String?,
    val progress: Float?, val position: Long, val at: Long,
)

/**
 * O que merece estar em "Continuar assistindo". A lista da TV é um mural onde cada aplicativo escreve o que quer: junto do filme que ficou pela
 * metade há sugestões, episódios novos de séries que ninguém abriu e linhas de anos atrás. Aqui só passa o que foi mesmo assistido há pouco.
 */
object Watching {
    const val CONTINUE = 0
    const val NEXT = 1
    const val DAY = 86_400_000L
    /** Depois disto, ninguém está mais no meio. */
    const val KEEP = 30 * DAY
    /** De um aplicativo só não cabem mais do que estes: os outros também têm vez. */
    const val EACH = 4
    const val ALL = 16
    /** Passou daqui, acabou: o resto são os créditos. */
    const val END = 0.95f
    /** O tempo tocando a partir do qual alguém está assistindo, e não passando os olhos, vendo um anúncio ou um vídeo curto. */
    const val ENOUGH = 60_000L
    /** O mesmo, para o aplicativo que não diz o que está passando. */
    const val NAMELESS = 180_000L

    fun plain(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    private val CODE = Regex("(?:amzn\\d?[.:]|urn:|tt\\d{6,}|[a-z]+://).*|[0-9a-f]{8}-[0-9a-f-]{20,}|\\d{5,}|[A-Za-z0-9_-]{18,}")

    /** O nome do vídeo, se é mesmo um nome: há aplicativos que põem ali um código interno, o nome deles ou uma palavra qualquer. */
    fun named(title: String?, app: String): String {
        val t = title.orEmpty().trim()
        return if (t.length < 2 || CODE.matches(t) || plain(t).let { it.isEmpty() || it == plain(app) || it in EMPTY }) "" else t
    }
    private val EMPTY = setOf("ok", "null", "unknown", "untitled", "video", "title", "loading", "ad", "advertisement", "anuncio", "publicidade")

    fun over(position: Long, length: Long) = length > 0 && position.toFloat() / length >= END

    /** Esta linha da TV é algo que a pessoa começou a ver há pouco? */
    fun counts(r: NextRow, now: Long): Boolean = r.shown && r.title.isNotBlank() && r.intent != null && (r.type == CONTINUE || r.type == NEXT) &&
        r.engaged in (now - KEEP)..(now + DAY) && !(r.type == CONTINUE && over(r.position, r.length))

    /**
     * Junta o que os aplicativos escreveram na TV com o que o launcher viu tocar. O que veio do aplicativo vale mais, porque ele sabe voltar ao ponto certo.
     * @param off aplicativos que a pessoa tirou da fileira.
     * @param gone cartões que ela tirou, e quando: voltam se ela assistir de novo.
     */
    fun merge(rows: List<NextRow>, seen: List<Seen>, off: Set<String>, gone: Map<String, Long>, now: Long, here: (String) -> Boolean, label: (String) -> String): List<WatchCard> {
        val told = rows.filter { counts(it, now) }.sortedByDescending { it.engaged }.distinctBy { it.pkg + "|" + plain(it.title) }
            .map { WatchCard("${it.pkg}|${plain(it.title)}", it.pkg, it.title, it.detail, it.art, it.intent, null, if (it.length > 0) (it.position.toFloat() / it.length).coerceIn(0f, 1f) else null, it.position, it.engaged) }
        val byApp = told.groupBy { it.pkg }
        val kept = seen.filter { it.at in (now - KEEP)..(now + DAY) && !over(it.position, it.length) }.sortedByDescending { it.at }
        val mine = kept.filter { s ->
            val others = byApp[s.pkg].orEmpty()
            // O aplicativo já contou isto: pelo nome, que pode ser o da série num lugar e o do episódio no outro, ou por ter sido na mesma hora.
            val said = others.any { o -> s.title.isNotEmpty() && (same(o.title, s.title) || same(o.detail, s.title) || same(o.title, s.by)) || kotlin.math.abs(o.at - s.at) < 10 * 60_000L }
            // Sem nome, o cartão é só a porta de volta ao aplicativo: basta um, e só se não houver nada melhor e mais novo dele.
            !said && (s.title.isNotEmpty() || others.none { it.at >= s.at } && kept.none { it.pkg == s.pkg && it.title.isNotEmpty() && it.at >= s.at })
        }.distinctBy { it.key }.map { s -> WatchCard(s.key, s.pkg, s.title.ifEmpty { label(s.pkg) }, if (s.title.isEmpty()) "" else s.by, s.art, null, s.link, if (s.length > 0) (s.position.toFloat() / s.length).coerceIn(0f, 1f) else null, s.position, s.at) }
        val count = HashMap<String, Int>()
        return (told + mine).filter { it.pkg !in off && here(it.pkg) && (gone[it.key] ?: 0) < it.at }.sortedByDescending { it.at }.filter { c -> (count.merge(c.pkg, 1, Int::plus) ?: 1) <= EACH }.take(ALL)
    }

    private fun same(a: String, b: String): Boolean { val x = plain(a); val y = plain(b); return x.length > 2 && y.length > 2 && (x == y || x.length > 5 && y.contains(x) || y.length > 5 && x.contains(y)) }

    /** O endereço do vídeo, quando a imagem dele conta qual é. */
    fun link(pkg: String, art: String?): String? = if ("youtube" !in pkg) null else Regex("ytimg\\.com/(?:an_webp/|vi_webp/|vi/)([\\w-]{11})/").find(art.orEmpty())?.let { "https://www.youtube.com/watch?v=${it.groupValues[1]}" }

    /** "12:34" ou "1:02:03". */
    fun clock(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(java.util.Locale.ROOT, s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(java.util.Locale.ROOT, s / 60, s % 60) }
}

/**
 * Quem está assistindo a quê, a partir do que os aplicativos contam ao Android enquanto tocam. Conta só o tempo tocando de verdade: um anúncio, um vídeo
 * curto ou a amostra que toca sozinha na lista não entram. Sem relógio próprio: o tempo é sempre o de quem chama.
 */
class Viewer {
    /** Um instante do que está passando. */
    data class Take(val pkg: String, val title: String, val by: String, val playing: Boolean, val position: Long, val length: Long, val art: String?) {
        val key get() = Seen(pkg, title).key
    }

    /** O que guardar e o que esquecer, porque chegou ao fim. */
    class News(val keep: Seen?, val drop: String?)

    var take: Take? = null
        private set
    /** Até que instante a conta está feita. */
    private var at = 0L
    private var played = 0L

    private fun advance(now: Long) {
        take?.takeIf { it.playing }?.let { t -> val d = (now - at).coerceAtLeast(0); played += d; take = t.copy(position = t.position + d) }
        at = now
    }

    /**
     * @param now um relógio que só anda para a frente, em milissegundos; @param wall a hora de verdade.
     * @param idle há quanto tempo ninguém aperta nada: um vídeo que dá lugar a outro sozinho chegou ao fim.
     */
    fun see(t: Take?, now: Long, wall: Long, idle: Long): News {
        advance(now); val old = take
        if (old != null && t != null && old.key == t.key) {
            // Há quem só diga a duração, a imagem ou a posição de vez em quando.
            take = t.copy(length = if (t.length > 0) t.length else old.length, art = t.art ?: old.art, position = if (t.position > 0) t.position else old.position)
            return news(wall)
        }
        val last = when {
            old == null -> News(null, null)
            t != null && t.pkg == old.pkg && t.title.isNotEmpty() && old.title.isNotEmpty() && old.length <= 0 && idle > 12_000 -> News(null, old.key)
            else -> news(wall)
        }
        take = t; played = 0
        return last
    }

    /** De tempos em tempos, com o vídeo tocando: a posição andou. */
    fun tick(now: Long, wall: Long): News { advance(now); return news(wall) }

    private fun news(wall: Long): News {
        val t = take ?: return News(null, null)
        if (Watching.over(t.position, t.length)) return News(null, t.key)
        // Um vídeo de menos de minuto e meio não é algo que se retoma.
        if (played < (if (t.title.isEmpty()) Watching.NAMELESS else Watching.ENOUGH) || t.length in 1..90_000) return News(null, null)
        return News(Seen(t.pkg, t.title, t.by, t.art, Watching.link(t.pkg, t.art), wall, t.length, t.position), null)
    }
}
