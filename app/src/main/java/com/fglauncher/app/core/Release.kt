package com.fglauncher.app.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** O arquivo de uma edição do launcher, e a impressão digital que ele tem de ter. */
@Serializable
data class Parcel(val url: String = "", val sha256: String = "", @SerialName("tamanho") val size: Long = 0)

/** Uma versão publicada, como a página do projeto a descreve em versao.json. */
@Serializable
data class Release(
    @SerialName("codigo") val code: Int = 0,
    @SerialName("nome") val name: String = "",
    @SerialName("data") val date: String = "",
    /** O Android mais antigo em que ela roda. */
    @SerialName("minimo") val sdk: Int = 26,
    /** Quantas TVs em cada cem já podem recebê-la sozinhas. */
    @SerialName("parte") val share: Int = 100,
    /** Tinha um defeito e foi recolhida: ninguém mais a recebe. */
    @SerialName("recolhida") val pulled: Boolean = false,
    @SerialName("novidades") val news: Map<String, List<String>> = emptyMap(),
    @SerialName("arquivos") val files: Map<String, Parcel> = emptyMap(),
)

@Serializable
data class Feed(@SerialName("esquema") val scheme: Int = 1, @SerialName("versoes") val releases: List<Release> = emptyList())

/** Qual versão serve a esta TV, e quando perguntar de novo. Só contas, sem Android, para poder ser conferido sem uma TV. */
object Releases {
    /**
     * Uma versão de teste traz o mesmo nome da que vai ser publicada e um número interno menor: a 1.7 publicada é a 1790, e as de teste foram 1701 a
     * 1703. Sem dizer isso, quem testou lê "há a 1.7" já estando na 1.7.
     */
    fun trial(code: Int): Boolean = code >= 1700 && code % 100 != 90

    /** O launcher só baixa daqui, diga o que disser o arquivo da página. */
    const val HOME = "https://github.com/maisumfernando/fg-launcher/releases/download/"
    private const val HOUR = 3_600_000L

    fun read(text: String): Feed? = runCatching { Store.json.decodeFromString(Feed.serializer(), text) }.getOrNull()?.takeIf { it.scheme == 1 }

    fun sound(p: Parcel?, home: String = HOME) = p != null && p.url.startsWith(home) && ".." !in p.url && Regex("[0-9a-f]{64}").matches(p.sha256)

    /**
     * A mais nova que serve. [slot] é o número de 0 a 99 que esta TV sorteou para si e que nunca sai dela: numa liberação aos poucos,
     * só as de número baixo recebem primeiro. Quem pede para verificar ([asked]) não espera a vez.
     */
    fun pick(feed: Feed, mine: Int, sdk: Int, edition: String, slot: Int, asked: Boolean, home: String = HOME): Release? =
        feed.releases.filter { it.code > mine && !it.pulled && it.sdk <= sdk && sound(it.files[edition], home) && (asked || turn(slot, it.code) < it.share) }.maxByOrNull { it.code }

    /** O lugar desta TV na fila de uma versão. Muda a cada uma, para não serem sempre as mesmas casas a receber primeiro. */
    fun turn(slot: Int, code: Int): Int = Math.floorMod(slot * 37 + code * 61, 100)

    /** Uma vez por dia, mais ou menos: a hora certa varia de TV para TV, e uma falha é tentada de novo mais cedo. */
    fun due(last: Long, now: Long, failed: Boolean, slot: Int): Boolean = last <= 0 || now < last || now - last > if (failed) 3 * HOUR else 20 * HOUR + slot * HOUR / 12

    fun news(r: Release, tag: String): List<String> = r.news[tag] ?: r.news.entries.firstOrNull { it.key.substringBefore('-') == tag.substringBefore('-') }?.value ?: r.news["en-US"] ?: r.news.values.firstOrNull().orEmpty()
}
