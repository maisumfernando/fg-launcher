package com.fglauncher.app.market

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fglauncher.app.football.Moment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.YearMonth
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Os fundos de investimento. A CVM publica um arquivo por mês, com uns 10 MB, em que estão todos os fundos do Brasil: a TV o lê enquanto
 * ele chega e guarda só as linhas dos fundos seguidos. A CVM não fica sabendo quais são. Quem não segue nenhum nunca baixa nada.
 */
class Funds(private val repo: MarketRepo) {
    @Serializable private data class Month(val at: List<Long> = emptyList(), val quota: List<Double> = emptyList(), val worth: Double = 0.0, val people: Int = 0, val read: Long = 0)
    private val json = Json { ignoreUnknownKeys = true }

    /** Os fundos com mais gente, para a busca: vêm dentro do launcher, um por linha, "cnpj|classe|nome". */
    var shelf: () -> String = { "" }
    private var list by mutableStateOf<List<Asset>>(emptyList())
    fun all(): List<Asset> = list
    /** Lê a lista de fundos, uma vez, longe da tela: são mais de três mil linhas. */
    suspend fun open() { if (list.isEmpty()) list = withContext(Dispatchers.IO) { runCatching { shelf().lineSequence().mapNotNull { l -> val p = l.split('|'); if (p.size < 3) null else Asset(Kind.FUND, p[0], sign(p[1]), p[2]) }.toList() }.getOrDefault(emptyList()) } }
    private fun sign(kind: String) = when (kind) { "A" -> "Ações"; "M" -> "Multi"; "C" -> "Câmbio"; else -> "RF" }
    /** Um arquivo grande está chegando. */
    var loading by mutableStateOf(false)
        private set

    private fun file(cnpj: String, m: YearMonth) = File(repo.place, "f-$cnpj-$m.json")
    private fun read(cnpj: String, m: YearMonth): Month? = runCatching { json.decodeFromString(Month.serializer(), file(cnpj, m).readText()) }.getOrNull()
    private fun today() = YearMonth.from(Moment.today())
    /** O mês corrente ganha dias novos; os que já passaram ficam prontos uma semana depois de acabar. */
    private fun fresh(x: Month?, m: YearMonth): Boolean = x != null && (Moment.now() - x.read < 10 * 3600 || x.read > m.plusMonths(1).atDay(8).stamp())

    /** Garante no disco as cotas dos fundos em um mês. Verdadeiro se há o que mostrar. */
    private suspend fun month(m: YearMonth, wanted: Set<String>): Boolean {
        val left = withContext(Dispatchers.IO) { wanted.filter { !fresh(read(it, m), m) } }.toSet(); if (left.isEmpty()) return true
        loading = true
        try {
            val url = "https://dados.cvm.gov.br/dados/FI/DOC/INF_DIARIO/DADOS/inf_diario_fi_%04d%02d.zip".format(Locale.ROOT, m.year, m.monthValue)
            val rows = repo.asking(Source.CVM, 240_000) { var got = emptyList<FundRead.Row>(); repo.stream(url) { s -> calm { ZipInputStream(s).use { z -> while (true) { val e = z.nextEntry ?: break; if (e.name.endsWith(".csv")) got = got + FundRead.rows(z, left) } } } }; got } ?: return false
            withContext(Dispatchers.IO) { for (id in left) { val l = rows.filter { it.cnpj == id }.sortedBy { it.at }; val x = Month(l.map { it.at }, l.map { it.quota }, l.lastOrNull()?.worth ?: 0.0, l.lastOrNull()?.people ?: 0, Moment.now()); runCatching { file(id, m).writeText(json.encodeToString(Month.serializer(), x)) } } }
            return true
        } finally { loading = false }
    }
    /** A leitura corre por baixo do resto: numa TV lenta, ela não pode disputar a vez com a tela. */
    private fun calm(what: () -> Unit) {
        val t = runCatching { android.os.Process.getThreadPriority(android.os.Process.myTid()).also { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) } }.getOrNull()
        try { what() } finally { if (t != null) runCatching { android.os.Process.setThreadPriority(t) } }
    }

    private suspend fun rows(cnpj: String, months: List<YearMonth>): Pair<List<Bar>, Month?> = withContext(Dispatchers.IO) { val all = months.sorted().mapNotNull { read(cnpj, it) }; all.flatMap { m -> m.at.mapIndexed { i, t -> Bar(t, m.quota[i]) } } to all.lastOrNull { it.at.isNotEmpty() } }
    /** Os meses que cobrem um período, do mais novo para o mais velho. */
    private fun months(days: Int): List<YearMonth> { val end = today(); val first = YearMonth.from(Moment.today().minusDays(days.toLong())); return generateSequence(end) { it.minusMonths(1) }.takeWhile { it >= first }.toList() }

    internal suspend fun refresh(keys: Set<String>) {
        val ids = keys.filter { it.startsWith("fund:") }.map { it.substringAfter(':') }.toSet(); if (ids.isEmpty()) return
        val missing = ids.any { repo.quotes["fund:$it"] == null }; if (!missing && !repo.isReady("fundos")) return
        if (missing && !repo.isReady("fundos falta")) return
        // No começo do mês, o arquivo dele ainda não existe ou tem um dia só: a cota de ontem está no do mês passado.
        val now = today(); val both = Moment.today().dayOfMonth <= 5; val ok = month(now, ids); val before = if (both || !ok) month(now.minusMonths(1), ids) else true
        repo.settled("fundos", ok || before, 6 * 3600, 900); repo.settled("fundos falta", ok || before, 1800, 300)
        for (id in ids) { val (l, m) = rows(id, listOf(now, now.minusMonths(1))); val last = l.lastOrNull() ?: continue; val prior = l.getOrNull(l.size - 2); repo.quotes["fund:$id"] = Quote(last.close, "BRL", prior?.let { (last.close / it.close - 1) * 100 }, last.at, true, cap = m?.worth ?: 0.0, supply = (m?.people ?: 0).toDouble()); repo.sparks["fund:$id"] = l.map { it.close } }
        repo.changed()
    }
    internal suspend fun history(cnpj: String, span: Span): List<Bar>? {
        val need = months(span.days); var any = false; for (m in need) any = month(m, setOf(cnpj)) || any; if (!any) return null
        val from = Moment.today().minusDays(span.days.toLong()).stamp(); return rows(cnpj, need).first.filter { it.at >= from }
    }
}
