package com.fglauncher.app.data

import android.media.tv.TvInputInfo
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.t

/** Uma entrada da TV na tela. */
data class InputEntry(
    val id: String, val label: String, val hdmi: Boolean, val connected: Boolean,
    /** O sintonizador da própria TV. */ val antenna: Boolean = false,
    /** O aplicativo de onde ela vem, quando isso ajuda a entender. */ val from: String = "",
    /** Os dados crus, para descobrir o que é uma entrada estranha. */ val facts: List<String> = emptyList(),
    /** As entradas de canais que dão no mesmo lugar e viraram esta. */ val joined: List<InputEntry> = emptyList(),
)

/** O que o Android conta de uma entrada, sem depender dele: assim a escolha pode ser conferida num teste. */
data class RawInput(
    val id: String, val label: String, val type: Int, val passthrough: Boolean, val pkg: String, val app: String = "",
    /** Veio com a TV. */ val system: Boolean = true,
    /** Só o fabricante consegue: mexer no sintonizador ou ter a assinatura do sistema. */ val maker: Boolean = false,
    /** Já aparece entre os aplicativos. */ val launcher: Boolean = false,
    /** Escondida nos ajustes da própria TV. */ val hidden: Boolean = false, val connected: Boolean = false,
    /** A tela que abre os canais desta entrada. */ val target: String = "",
)

/**
 * As entradas que são da TV: HDMI, AV, antena e o que o fabricante integra. Um aplicativo comum também pode se registrar
 * como sintonizador, e o do Globoplay faz isso; esses já estão entre os aplicativos e não entram aqui.
 */
object Inputs {
    private val CABLE = setOf(TvInputInfo.TYPE_HDMI, TvInputInfo.TYPE_DVI, TvInputInfo.TYPE_DISPLAY_PORT)
    private val TUNER_HARDWARE = Regex("/HW\\d+$")

    /** Todos os canais, os da antena e os da internet, no aplicativo de TV do aparelho. */
    const val CHANNELS = "canais"

    fun pick(all: List<RawInput>, streaming: (String) -> Boolean): List<InputEntry> {
        val kept = all.filter { own(it, streaming) }
        val list = kept.map { r ->
            val antenna = r.type == TvInputInfo.TYPE_TUNER && TUNER_HARDWARE.containsMatchIn(r.id)
            val cable = r.type in CABLE
            InputEntry(
                r.id, r.label.ifBlank { r.app }, r.type == TvInputInfo.TYPE_HDMI,
                // Fora do HDMI e dos parentes dele, a TV responde "ligado" mesmo sem nada no conector.
                connected = cable && r.connected, antenna = antenna,
                from = if (cable || antenna || !tells(r.label, r.app)) "" else r.app, facts = listOf(r.label, r.id, r.type.toString(), r.target).filter { it.isNotEmpty() },
            )
        }.distinctBy { it.label to it.from }
        // Duas entradas de canais que nada distingue e que abrem a mesma tela parecem repetidas, e na prática são. Sabendo qual é a da antena, ficam as duas.
        val tuners = list.filter { x -> kept.first { it.id == x.id }.let { it.type == TvInputInfo.TYPE_TUNER && it.target.isNotEmpty() } }
        val same = if (tuners.none { it.antenna }) tuners.groupBy { x -> kept.first { it.id == x.id }.target }.values.filter { it.size > 1 } else emptyList()
        val one = same.map { l -> InputEntry(CHANNELS, "TV", hdmi = false, connected = false, facts = l.flatMap { it.facts }, joined = l) }.take(1)
        return (list.filter { x -> one.none { o -> x in o.joined } } + one).sortedWith(compareBy({ !it.hdmi }, { !it.antenna }, { it.joined.isEmpty() }, { it.label.lowercase() }))
    }

    /** Palavras que só dizem que aquilo é um programa. Quem as escreveu foi a fábrica, para ela mesma. */
    private val JARGON = setOf("apk", "app", "application", "aplicativo", "service", "servico", "serviço", "input", "tvinput", "receiver", "server", "client", "module", "plugin", "impl", "system", "android", "tv", "sdk", "lib", "demo", "release", "debug")
    private fun words(s: String) = s.replace(Regex("(?<=[a-z])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])"), " ").lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /**
     * O nome do aplicativo acrescenta algo ao da entrada? "AirplayAPK" embaixo de "AirPlay" só repete, e "com.marca.tvinput" não é nome para se ler:
     * a segunda linha fica para quando ela ajuda a saber de onde a entrada vem.
     */
    fun tells(label: String, app: String): Boolean {
        val a = app.trim(); if (a.isEmpty()) return false
        // Nome de pacote, ou com sublinhado: é de dentro do sistema.
        if (Regex("""[a-z][\w]*(\.[\w]+){1,}|\S*_\S*""", RegexOption.IGNORE_CASE).matches(a)) return false
        val said = words(label).joinToString(""); val news = words(a).filter { it !in JARGON }
        return news.isNotEmpty() && news.joinToString("").let { it !in said && said !in it || said.isEmpty() }
    }

    private fun own(r: RawInput, streaming: (String) -> Boolean): Boolean = when {
        r.hidden || streaming(r.pkg) -> false
        r.passthrough -> true
        r.type != TvInputInfo.TYPE_TUNER || !r.system -> false
        r.maker -> true
        else -> !r.launcher
    }
}

/** Na ordem que a pessoa deixou; as novas vão para o fim. */
fun Config.arranged(all: List<InputEntry>): List<InputEntry> = all.sortedBy { x -> inputsOrder.indexOf(x.id).let { if (it < 0) Int.MAX_VALUE else it } }
fun Config.shown(all: List<InputEntry>): List<InputEntry> = arranged(all).filter { it.id !in inputsHidden }

/** O nome que a pessoa deu, ou o da TV. "TV" sozinho não diz nada: o sintonizador vira antena ou cabo. */
fun Config.nameOf(x: InputEntry): String = names["input:" + x.id] ?: if (x.antenna) t("Antena ou cabo") else x.label
fun Config.detailOf(x: InputEntry): String? = when { x.connected -> t("Ligado"); x.joined.isNotEmpty() -> t("Antena e internet"); else -> x.from.ifEmpty { null } }
