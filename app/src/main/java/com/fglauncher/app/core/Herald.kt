package com.fglauncher.app.core

/**
 * Decide quando o aviso do vídeo aparece, muda e sai. Não pergunta nada ao Android: recebe o que foi visto a cada olhada e responde, e por isso cada
 * caso se confere num teste. As regras são quatro:
 * 1. Um aviso por vídeo, e só com o valor firme: duas leituras seguidas iguais, com os quadros num ritmo que existe.
 * 2. O vídeo que muda de verdade, de 30 para 60 quadros ou de SDR para HDR, avisa de novo.
 * 3. Quem apertou Voltar está saindo: dali em diante, o que se mexer na tela é amostra da lista, até a pessoa escolher outro vídeo.
 * 4. O nome que chega atrasado, a pausa e a espera pela internet não fazem um vídeo novo.
 */
class Herald {
    /** O que o aplicativo conta de si: não conta, está tocando ou está parado. */
    enum class Voice { SILENT, PLAYING, STILL }
    /** Uma olhada. [stats] é nulo quando não há vídeo tomando a tela, e [layer] é a camada em que ele está. */
    class Look(val pkg: String?, val title: String, val voice: Voice, val layer: String?, val stats: Stats?)
    sealed class Say { data object Nothing : Say(); data object Drop : Say(); data class Show(val stats: Stats) : Say() }

    private class Video(val pkg: String, var title: String, val layer: String?, val since: Long) { var told: Stats? = null }
    private var video: Video? = null
    /** O aviso está na tela. */
    var up = false; private set
    private var upAt = 0L; private var freshAt = 0L
    /** A última leitura, quantas vezes ela se repetiu, e os quadros das últimas. */
    private var key = ""; private var same = 0; private val rates = ArrayDeque<Float>()
    /** Desde quando não há vídeo tocando na tela inteira. */
    private var offAt = -1L
    private var leftAt = -1L
    /** Desde o Voltar, o vídeo parou, trocou ou sumiu: a pessoa saiu dele de verdade. */
    private var broke = false
    /** O último aviso dado, para não o repetir quando a pessoa só abriu e fechou um painel por cima do mesmo vídeo. */
    private var last: Video? = null; private var picked = false; private var choseAt = -1L

    /** Já avisou deste vídeo: daqui para a frente, basta olhar de vez em quando. */
    val told: Stats? get() = video?.told
    /** Há um vídeo na tela, e ainda não se avisou dele. */
    val reading: Boolean get() = video != null && video?.told == null && offAt < 0 && leftAt < 0
    val left: Boolean get() = leftAt >= 0
    val layer: String? get() = video?.layer
    /** Desde quando os quadros na tela são deste vídeo: de antes disso, são do anterior ou da amostra que tocava na lista. */
    var from = 0L; private set
    /** Ainda é o vídeo de que se avisou, pelo que o aplicativo diz. */
    fun follows(pkg: String?, title: String) = leftAt < 0 && video?.let { it.told != null && it.pkg == pkg && (title.isEmpty() || title == it.title) } == true

    /** Voltar chegou ao aplicativo. */
    fun back(now: Long) { if (video != null || last != null) { if (leftAt < 0) broke = video == null; leftAt = now } }
    /** Andando pela lista, com as setas, a pessoa ainda não escolheu nada. */
    fun wander(now: Long) { if (leftAt >= 0) leftAt = now }
    /** OK ou tocar, em [pkg]: a pessoa escolheu. */
    fun chosen(now: Long, pkg: String?) { choseAt = now; from = now; if (leftAt >= 0) { video = null; last = null; leftAt = -1 }; if (last?.pkg == pkg && video == null) picked = true }
    /** Dispensado com Voltar, ou outro painel tomou o lugar dele. */
    fun closed() { up = false }

    fun see(now: Long, l: Look): Say {
        val pkg = l.pkg
        if (pkg == null || video?.let { it.pkg != pkg } == true) { video = null; still(); offAt = -1; leftAt = -1; if (pkg == null || up) return drop() }
        if (leftAt >= 0) {
            val v = video; if (v == null || l.stats == null || l.voice == Voice.STILL || l.layer != v.layer || l.title != v.title) broke = true
            // O Voltar que só fechou os botões do vídeo não é uma saída: ele continua o mesmo, na mesma camada.
            if (now - leftAt > if (broke) QUIET else STAYED) leftAt = -1
        }
        if (leftAt >= 0) { still(); if (l.stats == null) gone(now); return drop() }
        if (l.stats == null || l.voice == Voice.STILL) {
            still(); if (offAt < 0) offAt = now; from = now
            if (l.stats == null) gone(now)
            return if (now - offAt >= LAPSE) drop() else expire(now)
        }
        offAt = -1
        val v = follow(now, pkg, l)
        read(l.stats)
        val firm = settled(now - v.since) ?: return expire(now)
        val old = v.told
        if (old == null) {
            v.told = firm
            // O mesmo vídeo, de volta de um painel: a pessoa já leu isto.
            val again = last?.let { it.pkg == pkg && !picked && (if (v.title.isEmpty() && it.title.isEmpty()) it.layer == v.layer else it.title == v.title) && it.told?.let(::sign) == sign(firm) } == true
            last = v; picked = false
            return if (again) expire(now) else show(now, firm)
        }
        // Um ritmo que se perde no caminho, numa troca ou num engasgo, não apaga o que já se sabia.
        if (sign(old) == sign(firm) || steady(old.fps) != null && steady(firm.fps) == null) return expire(now)
        // À vista, o aviso se corrige no lugar. Depois de sair, só volta pelo que a pessoa nota: os quadros e o brilho, e não uma subida de resolução.
        val real = old.range != firm.range || steady(old.fps) != null && steady(firm.fps) != null && steady(old.fps) != steady(firm.fps)
        v.told = firm
        return if (up || real) show(now, firm) else Say.Nothing
    }

    private fun still() { key = ""; same = 0; rates.clear() }
    private var goneAt = -1L
    /** Sem camada de vídeo por um tempo, este vídeo acabou: o próximo é outro, mesmo com o mesmo nome. */
    private fun gone(now: Long) { if (goneAt < 0 || now - goneAt > 10_000) goneAt = now; if (now - goneAt >= AWAY) { video = null; goneAt = -1 } }

    private fun follow(now: Long, pkg: String, l: Look): Video {
        goneAt = -1; val v = video
        val other = v == null || (if (l.title.isEmpty() || v.title.isEmpty()) v.title.isEmpty() && l.title.isEmpty() && v.layer != l.layer else l.title != v.title && (now - v.since > LATE || choseAt > v.since))
        if (other) { still(); if (v != null) from = now; return Video(pkg, l.title, l.layer, now).also { video = it } }
        if (l.title.isNotEmpty()) v!!.title = l.title
        return v!!
    }

    private fun read(s: Stats) { val k = sign(s); if (k == key) same++ else { key = k; same = 1; rates.clear() }; seen = s; s.fps?.let { rates += it; if (rates.size > 4) rates.removeFirst() } }
    private var seen = Stats()

    /** O que se pode dizer agora, com [age] de vídeo; nulo enquanto a leitura não firma. */
    private fun settled(age: Long): Stats? {
        val s = seen
        if (same < 2 || age < SOON) return null
        if (steady(s.fps) != null) return s
        // Sem o ritmo, que há TVs que não contam, vale o resto. Com um ritmo que não é de vídeo nenhum, espera-se mais: é o começo, ou a TV não dá conta.
        if (s.fps == null) return if (age >= BLIND) s else null
        val mean = rates.average().toFloat(); val still = rates.size >= 3 && rates.max() - rates.min() <= mean * 0.07f
        return if (age >= BLIND && still) s.copy(fps = mean) else if (age >= VAGUE) s.copy(fps = null) else null
    }

    private fun show(now: Long, s: Stats): Say { if (!up) upAt = now; up = true; freshAt = now; return Say.Show(s) }
    private fun drop(): Say = if (up) { up = false; Say.Drop } else Say.Nothing
    private fun expire(now: Long): Say = if (up && (now - freshAt > STAY || now - upAt > MOST)) drop() else Say.Nothing

    companion object {
        /** O ritmo com o nome dele, ou nulo quando não é o de vídeo nenhum. */
        fun steady(f: Float?): Int? = f?.let { Stats.rate(it).toInt().takeIf { r -> r in Stats.RATES && kotlin.math.abs(it - r) <= r * 0.012f } }
        private fun sign(s: Stats) = listOf(Stats.size(s.height, s.width), s.range, s.video, if (s.fps == null) "-" else steady(s.fps) ?: "~").joinToString("|")
        /** O mais cedo que um aviso sai, depois de o vídeo ser visto; sem ritmo nenhum; e com um ritmo que não firma. */
        private const val SOON = 1_400L
        private const val BLIND = 2_800L
        private const val VAGUE = 4_500L
        /** Quanto ele fica, e o máximo quando o vídeo vai mudando à vista. */
        const val STAY = 5_500L
        private const val MOST = 15_000L
        /** Uma parada mais curta do que isto é a internet, e não o fim. */
        private const val LAPSE = 900L
        private const val AWAY = 1_500L
        /** Um nome que troca logo no começo é o do vídeo anterior, que ainda estava lá. */
        private const val LATE = 6_000L
        private const val QUIET = 600_000L
        private const val STAYED = 4_000L
    }
}
