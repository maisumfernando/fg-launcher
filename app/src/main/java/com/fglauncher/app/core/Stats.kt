package com.fglauncher.app.core

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * O que está passando na tela agora, em números. Cada campo só existe quando a TV contou: um que faltou fica nulo e some do painel. Nada aqui é
 * estimado, menos o consumo da internet, que vai escrito como estimativa.
 */
data class Stats(
    /** A imagem que o aplicativo entrega: largura, altura e quadros por segundo medidos. */
    val width: Int? = null, val height: Int? = null, val fps: Float? = null,
    /** Quadros que não chegaram à tela na hora, e de quantos. */
    val lost: Int? = null, val shown: Int? = null,
    val range: Range? = null, val video: String? = null, val secure: Boolean = false,
    val sound: Sound? = null,
    /** O painel: o modo em que a TV está de verdade. */
    val panelWidth: Int? = null, val panelHeight: Int? = null, val hertz: Float? = null, val panelRanges: List<String> = emptyList(),
    val output: String? = null, val mbps: Float? = null, val app: String? = null,
) {
    /** Um resumo curto, para o aviso: "4K · 24 fps · HDR10 · HEVC · Dolby Atmos". */
    fun short(): List<String> = listOfNotNull(size(height, width), fps?.let(::rate)?.let { "$it fps" }, range?.short, video, sound?.short)

    companion object {
        /** O nome que se dá a um tamanho de imagem. Um filme de cinema em 4K tem 1600 linhas, e não 2160: vale também a largura. */
        fun size(h: Int?, w: Int?): String? = if (h == null || w == null || h <= 0 || w <= 0) null else when {
            w >= 7000 || h >= 4000 -> "8K"; w >= 3400 || h >= 2000 -> "4K"; w >= 2400 || h >= 1300 -> "1440p"; w >= 1700 || h >= 1000 -> "Full HD"; w >= 1100 || h >= 700 -> "HD"; else -> "SD" }
        /** 23,976 é escrito 24, e 59,94, 60: é assim que as caixas dos filmes dizem. O resto vai como foi medido. */
        val RATES = listOf(24, 25, 30, 48, 50, 60, 100, 120)
        fun rate(f: Float): String = RATES.firstOrNull { abs(f - it) <= it * 0.012f }?.toString() ?: f.roundToInt().toString()
        fun hertz(f: Float): String = if (abs(f - f.roundToInt()) < 0.02f) "${f.roundToInt()}" else "%.2f".format(java.util.Locale.ROOT, f)
    }
}

/** A faixa de brilho e cor da imagem, pelo que o próprio Android diz do sinal. */
enum class Range(val label: String, val short: String?) {
    SDR("SDR", null), PQ("HDR (PQ)", "HDR"), HDR10("HDR10", "HDR10"), HDR10P("HDR10+", "HDR10+"), HLG("HLG", "HLG"), DOLBY("Dolby Vision", "Dolby Vision")
}

/** O som que sai: o formato, quantos canais e a frequência. */
data class Sound(val format: String, val channels: Int?, val khz: Float?, val pass: Boolean) {
    val short: String get() = if (format == "PCM") layout?.let { "PCM $it" } ?: "PCM" else format
    /** Num fluxo que segue inteiro para a soundbar, o Android só vê o embrulho de dois canais: ali o número não diz nada. */
    val layout: String? get() = if (pass) null else when (channels) { 1 -> "mono"; 2 -> "2.0"; 6 -> "5.1"; 8 -> "7.1"; null -> null; else -> "$channels" }
}

/** Uma camada da tela que traz vídeo. [spread] é o pedaço da tela que ela alcança, em largura e altura; nulo quando a TV não conta. [hidden]: ela diz que não alcança pedaço nenhum. */
data class Layer(val name: String, val width: Int?, val height: Int?, val range: Range?, val fps: Float?, val area: Long, val tunnel: Boolean, val spread: Pair<Int, Int>? = null, val hidden: Boolean = false)

/**
 * Lê os relatórios de diagnóstico do Android. O formato muda de versão para versão e de fabricante para fabricante; por isso cada leitura procura
 * só um pedaço conhecido e devolve nulo quando não o reconhece, em vez de arriscar.
 */
object Diag {
    // ---- A tela (SurfaceFlinger) ----

    /** As camadas de vídeo de [pkg], ou de qualquer aplicativo que não seja a interface da TV, da maior para a menor. */
    fun layers(text: String, pkg: String?): List<Layer> = blocks(text).filter { (n, _) -> video(n) && (pkg == null || pkg in n) }.mapNotNull { (n, b) -> layer(n, b) }.sortedWith(compareBy({ it.hidden }, { -it.area }))

    /**
     * O vídeo toma a tela, ou é só uma amostra tocando num quadro da tela de escolha? Um filme largo encosta nos lados, e um programa antigo, no alto e
     * embaixo. Sem a medida, vale como tela cheia.
     */
    fun fills(text: String, l: Layer): Boolean {
        if (l.hidden) return false
        val (w, h) = l.spread ?: return true; val all = REGION.findAll(text).mapNotNull(::reach).toList()
        val sw = all.maxOfOrNull { it.first } ?: return true; val sh = all.maxOf { it.second }
        return w >= sw * 0.9f || h >= sh * 0.9f
    }
    private val REGION = Regex("""Region VisibleRegion[^\n]*\n((?:\s*\[[^\]\n]*]\n?)+)""")
    private val BOX = Regex("""\[\s*(-?\d+),\s*(-?\d+),\s*(-?\d+),\s*(-?\d+)]""")
    /** Largura e altura de uma região, que vem em pedaços quando há algo por cima dela. */
    private fun reach(m: MatchResult): Pair<Int, Int>? = BOX.findAll(m.groupValues[1]).map { b -> b.groupValues.drop(1).map(String::toInt) }.filter { (l, t, r, b) -> r > l && b > t }.toList().takeIf { it.isNotEmpty() }?.let { l -> l.maxOf { it[2] } - l.minOf { it[0] } to l.maxOf { it[3] } - l.minOf { it[1] } }

    fun video(name: String) = "SurfaceView" in name && "Background for" !in name && "Bounds for" !in name && "(BLAST Consumer)" !in name

    private val HEAD = Regex("""^\s*\+\s*(?:\S*Layer\w*|Layer)\s*(?:\(|\[)?(.+?)\)?\s*(?:uid=\d+.*)?$""")
    /** Cada camada começa por "+ BufferStateLayer (nome)" ou, nos mais novos, por "+ Layer (nome)" e vai até a seguinte. */
    private fun blocks(text: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>(); var name: String? = null; val body = StringBuilder()
        fun close() { name?.let { out += it to body.toString() }; body.clear() }
        for (l in text.lineSequence()) {
            val m = if ('+' in l.take(6)) HEAD.find(l) else null
            if (m != null) { close(); name = m.groupValues[1].trim() } else if (name != null) { if (l.isNotBlank() && !l[0].isWhitespace()) { close(); name = null } else body.append(l).append('\n') }
        }
        close(); return out
    }

    private fun layer(name: String, b: String): Layer? {
        val size = Regex("""activeBuffer=\[\s*(\d+)x\s*(\d+)""").find(b)?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }?.takeIf { it.first > 1 && it.second > 1 }
        val tunnel = Regex("""sidebandStream=0x0*[1-9a-f]""").containsMatchIn(b)
        // O decodificador trabalha em blocos: 1080 linhas ocupam 1088. O recorte diz o tamanho de verdade.
        val crop = Regex("""\bcrop=\[\s*(\d+),\s*(\d+),\s*(\d+),\s*(\d+)]""").find(b)?.groupValues?.drop(1)?.map { it.toInt() }?.let { (l, t, r, d) -> r - l to d - t }?.takeIf { size != null && it.first in 2..size.first && it.second in 2..size.second && it.first > size.first * 0.9 && it.second > size.second * 0.9 }
        // Um decodificador entrega a imagem em luz e cor separadas. Em vermelho, verde e azul, é um desenho do aplicativo: a lista de vídeos, e não um vídeo.
        if (!tunnel && PAINTED.containsMatchIn(b)) return null
        val real = crop ?: size?.let { it.first to if (it.second == 1088) 1080 else it.second }
        if (real == null && !tunnel) return null
        return Layer(name, real?.first, real?.second, Regex("""dataspace=([^,\n]+)""").find(b)?.groupValues?.get(1)?.let(::range), null, (real?.first ?: 0).toLong() * (real?.second ?: 0), tunnel, REGION.find(b)?.let(::reach), "Region VisibleRegion" in b && REGION.find(b)?.let(::reach) == null)
    }

    private val PAINTED = Regex("""activeBuffer=\[[^\]]*,\s*(?:RGB|BGR|RGBA|RGBX|BGRA)\w*\s*]""")

    /** O nome da faixa vem escrito, como "BT2020_ITU_PQ" ou "BT2020 SMPTE 2084 Limited range". Sem um nome conhecido, não se afirma nada. */
    fun range(dataspace: String): Range? = dataspace.uppercase().let { d -> when { "PQ" in d || "2084" in d -> Range.PQ; "HLG" in d -> Range.HLG; "709" in d || "601" in d || "SRGB" in d || "170M" in d || "SMPTE" in d || "GAMMA" in d -> Range.SDR; else -> null } }

    /** As duas descrições são da mesma camada? O número no fim do nome às vezes só aparece numa delas. */
    fun same(a: String, b: String) = a.trim().substringBeforeLast('#').trimEnd('#', '0', ' ') == b.trim().substringBeforeLast('#').trimEnd('#', '0', ' ')

    class Pace(val layer: String, val shown: Int, val lost: Int, val fps: Float?)
    /** O relatório de ritmo ("--timestats"): por camada, quantos quadros passaram, quantos se perderam e a média por segundo. */
    fun pace(text: String): List<Pace> = text.split(Regex("""(?m)^\s*(?=layerName\s*=)""")).drop(1).mapNotNull { b ->
        fun of(k: String) = Regex("""(?m)^\s*$k\s*=\s*(.+?)\s*$""").find(b)?.groupValues?.get(1)
        val total = of("totalFrames")?.toIntOrNull() ?: return@mapNotNull null
        Pace(of("layerName").orEmpty(), total, of("droppedFrames")?.toIntOrNull() ?: 0, of("averageFPS")?.toFloatOrNull()?.takeIf { it > 0 })
    }

    /**
     * Os quadros por segundo de verdade, pela hora em que cada um chegou à tela ("--latency"). [after], em nanossegundos desde que a TV ligou: a lista
     * guarda dois segundos, e os quadros de antes disso são do vídeo anterior.
     */
    fun fps(latency: String, after: Long = 0): Float? {
        // Só os últimos: os primeiros quadros de um vídeo saem aos trancos, e davam 33 no lugar de 30.
        val at = latency.lineSequence().mapNotNull { l -> l.trim().split(Regex("\\s+")).takeIf { it.size == 3 }?.get(1)?.toLongOrNull() }.filter { it in maxOf(1L, after) until Long.MAX_VALUE }.toList().sorted().takeLast(LAST + 1)
        if (at.size < 16) return null
        beat(at, latency.lineSequence().first().trim().toLongOrNull()?.takeIf { it in 4_000_000L..50_000_000L } ?: 16_666_667L)?.let { return it }
        // O meio da lista de intervalos ignora uma pausa ou um engasgo no caminho; a média dos que se parecem com ele acerta as casas depois da vírgula.
        val gaps = at.zipWithNext { a, b -> b - a }.filter { it > 0 }; val mid = gaps.sorted()[gaps.size / 2]
        // 50 quadros numa tela de 60 repetem um a cada cinco, sempre: aí, os passos dobrados são do vídeo, e contam. Um ou outro solto é atraso, e não conta.
        val double = gaps.count { it >= mid * 1.9 && it <= mid * 2.1 } >= gaps.size * 0.12
        val like = gaps.filter { it < mid * (if (double) 2.1 else 1.9) && it > mid * 0.4 }; if (like.size < 10) return null
        return (1e9 / like.average()).toFloat().takeIf { it in 5f..241f }
    }

    /**
     * O compasso do vídeo. Um quadro que atrasa é seguido de um que vem depressa: a média dos intervalos se engana, e dava 33 no lugar de 30. A hora de
     * cada quadro, não: ela cai sempre perto de uma batida. Vale o ritmo em que quase toda batida tem um quadro, e nenhum fica longe da sua.
     */
    private fun beat(at: List<Long>, vsync: Long): Float? {
        val t = at.takeLast(BEAT); if (t.size < 24) return null
        return (if (vsync > 19_000_000) BEATS + 50 else BEATS).mapNotNull { r ->
            val f = t.map { (it - t[0]) * r / 1e9 }; val turn = 2 * Math.PI
            val phase = Math.atan2(f.sumOf { Math.sin(it * turn) }, f.sumOf { Math.cos(it * turn) }) / turn
            val k = f.map { Math.round(it - phase) }; val own = k.distinct().size; val off = f.indices.sumOf { abs(f[it] - phase - k[it]) } / f.size
            // 50 quadros enchem cinco sextos das batidas de 60, e 25, das de 30: entre dois ritmos que servem, vale o que deixa menos batidas vazias e menos quadros juntos na mesma.
            val kept = own.toDouble() / t.size; val full = own / (k.last() - k.first() + 1.0); val need = if (r > 30) 0.9 else 0.74
            if (kept < need || full < need || off > minOf(0.18, 0.45 * vsync * r / 1e9)) null else r to off + (1 - full) * 0.5 + (1 - kept) * 0.5
        }.minByOrNull { it.second }?.first?.toFloat()
    }

    private const val LAST = 48
    private const val BEAT = 40
    /** 48 e 50 numa tela de 60 não têm compasso: ficam para a conta dos passos dobrados. O 50 só tem na tela de 50. */
    private val BEATS = listOf(24, 25, 30, 60, 100, 120)

    // ---- O decodificador (media.resource_manager) ----

    /** Os decodificadores em uso, pelo nome que a TV lhes dá. */
    fun codecs(text: String): List<String> = Regex("""(?m)Name:\s*(\S+)\s*$""").findAll(text).map { it.groupValues[1] }.filter { it.startsWith("OMX.") || it.startsWith("c2.") }.distinct().toList()

    /** O formato de vídeo de um decodificador, pelo tipo que o Android declara ([mimes]) e, sem ele, pelo nome. */
    fun codec(name: String, mimes: List<String>): String? {
        val all = mimes.ifEmpty { listOf(name) }.joinToString(" ").lowercase()
        return when { "dolby-vision" in all || Regex("""\bdovi|dolby.?vision|\bdvhe|\bdvav""").containsMatchIn(name.lowercase()) -> "Dolby Vision"
            "hevc" in all || "h265" in all -> "HEVC (H.265)"; "av01" in all || "av1" in all -> "AV1"; "vp9" in all || "vnd.on2.vp9" in all -> "VP9"; "vp8" in all -> "VP8"; "avc" in all || "h264" in all -> "H.264"; "mpeg2" in all -> "MPEG-2"; "mp4v" in all || "mpeg4" in all -> "MPEG-4"; else -> null }
    }

    // ---- O som (media.audio_flinger) ----

    /** A saída que está tocando agora. Um formato comprimido (Dolby, DTS) só aparece quando segue inteiro para quem o decodifica. */
    fun sound(text: String): Sound? {
        val outs = text.split(Regex("""(?m)^\s*(?=Output thread )""")).drop(1).map { it.substringBefore("Input thread ") }
        val live = outs.filter { b -> Regex("""Standby:\s*(no|0)\b""").containsMatchIn(b) }
        fun read(b: String): Sound? {
            val hal = Regex("""HAL format:\s*0x[0-9a-fA-F]+\s*\(([A-Z0-9_]+)\)""").find(b)?.groupValues?.get(1) ?: return null
            val ch = Regex("""HAL channel count:\s*(\d+)|(?m)^\s*Channel count:\s*(\d+)""").findAll(b).firstNotNullOfOrNull { m -> m.groupValues.drop(1).firstOrNull { it.isNotEmpty() } }?.toInt()
            val hz = Regex("""Sample rate:\s*(\d+)""").find(b)?.groupValues?.get(1)?.toFloat()
            return format(hal)?.let { (n, pass) -> Sound(n, ch, hz?.div(1000), pass) }
        }
        val all = live.mapNotNull(::read)
        return all.firstOrNull { it.pass } ?: all.maxByOrNull { it.channels ?: 0 }
    }

    fun format(hal: String): Pair<String, Boolean>? = hal.removePrefix("AUDIO_FORMAT_").let { f -> when {
        f.startsWith("PCM") -> "PCM" to false
        f == "E_AC3_JOC" || f == "MAT_2_1" || f == "MAT_2_0" || f.startsWith("AC4") -> (if (f.startsWith("AC4")) "Dolby AC-4" else "Dolby Atmos") to true
        f == "E_AC3" -> "Dolby Digital Plus" to true; f == "AC3" -> "Dolby Digital" to true
        f == "DOLBY_TRUEHD" || f == "MAT" || f == "MAT_1_0" -> "Dolby TrueHD" to true
        f == "DTS_HD" -> "DTS-HD" to true; f.startsWith("DTS") -> "DTS" to true; f == "IEC61937" -> null; else -> null } }
}
