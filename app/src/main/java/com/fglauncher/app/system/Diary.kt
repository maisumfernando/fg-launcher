package com.fglauncher.app.system

import android.os.Build
import android.os.Debug
import android.os.SystemClock
import com.fglauncher.app.BuildConfig
import com.fglauncher.app.Hub
import com.fglauncher.app.MainActivity
import com.fglauncher.app.core.skyWall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * O diário dos engasgos: a que horas a interface perdeu quadros, quantos, e o que mais o launcher fazia naquele instante. Só existe nos arquivos de
 * teste, que o dono do projeto experimenta na TV dele antes de uma versão sair; nas versões publicadas ele não anota nada. Mora na memória do
 * launcher e só vira arquivo, junto das capturas, quando a pessoa pede a medida da fluidez. Não sai da TV sozinho.
 */
object Diary {
    /** Os arquivos de teste têm número de 01 a 89 depois da versão; as publicadas, de 90 em diante. */
    val on: Boolean = BuildConfig.DEBUG || BuildConfig.VERSION_CODE % 100 < 90

    private class Mark(val at: Long, val what: String)
    private val marks = ArrayDeque<Mark>()
    private val falls = ArrayDeque<String>()
    private val rounds = ArrayDeque<String>()
    private val causes = HashMap<String, Int>()
    private val hour = SimpleDateFormat("HH:mm:ss", Locale.ROOT)
    private var cleaned = 0L
    private var cpu = 0L

    /** O mesmo relógio dos quadros. É o do Java, e não o do Android, porque a rede e o resto também são provados fora da TV. */
    private fun now() = System.nanoTime() / 1_000_000
    /** Há quantos minutos o launcher está ligado. */
    private fun age() = (SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()) / 60_000

    /** O launcher começou algo que pode pesar. */
    fun mark(what: String) { if (on) synchronized(marks) { marks += Mark(now(), what); while (marks.size > 48) marks.removeFirst() } }

    private fun cleanings() = runCatching { Debug.getRuntimeStat("art.gc.gc-count").toLong() }.getOrDefault(0)

    /** Um quadro de uma animação, com o tempo desde o anterior. Chamado na linha da interface. */
    fun frame(gap: Long, due: Long, first: Boolean) {
        if (!on) return
        val spent = SystemClock.currentThreadTimeMillis(); val mine = spent - cpu; cpu = spent
        if (first || gap < due * 5 / 2) return
        val now = now(); val from = now - gap / 1_000_000 - 700; val gc = cleanings()
        val near = synchronized(marks) { marks.filter { it.at >= from }.map { "${it.what} há ${now - it.at}" } } + listOfNotNull("limpeza da memória".takeIf { gc != cleaned && cleaned != 0L })
        cleaned = gc
        val lost = (gap / due).toInt()
        for (w in near.map { it.substringBefore(" há ") }.distinct().ifEmpty { listOf("nada anotado") }) causes[w] = (causes[w] ?: 0) + lost
        // O tempo da própria linha diz de quem foi a demora: dela, fazendo contas, ou da espera pela placa de vídeo e pelo processador.
        falls += "${hour.format(Date())} ${gap / 1_000_000} ms, a interface trabalhou $mine; ${MainActivity.current?.where?.name?.lowercase() ?: "fora da tela inicial"}, tecla há ${Fluid.since()} ms${if (Rhythm.walking) ", no passeio" else ""}: ${near.joinToString("; ").ifEmpty { "nada anotado" }}"
        while (falls.size > 260) falls.removeFirst()
    }

    /** A conta de meio minuto de movimento: mostra se a TV fica mais lenta com as horas de uso. */
    fun round(came: Int, missing: Float, worst: Float) {
        if (!on) return
        rounds += "${hour.format(Date())}, ligado há ${age()} min: faltaram ${"%.1f".format(Locale.ROOT, missing)}% de $came, pior ${worst.toInt()} ms"
        while (rounds.size > 200) rounds.removeFirst()
    }

    /** Põe o diário num arquivo de texto, junto das capturas. */
    suspend fun save(hub: Hub): File? = if (!on) null else {
        val c = hub.store.now; val a = hub.app; val seen = synchronized(marks) { marks.map { it.what }.toList() }
        val down = causes.entries.sortedByDescending { it.value }.joinToString("\n") { "${it.value} quadros: ${it.key}" }; val all = falls.toList(); val half = rounds.toList(); val walk = Rhythm.last
        withContext(Dispatchers.IO) {
            runCatching {
                fun notes(n: String) = a.getSharedPreferences(n, android.content.Context.MODE_PRIVATE).all.filterKeys { it in setOf("largura", "forca", "leve", "fundo", "compilado") }.toString()
                val ready = runCatching { androidx.profileinstaller.ProfileVerifier.writeProfileVerification(a).let { "${it.profileInstallResultCode}, compilado com a lista: ${it.isCompiledWithProfile}, na fila: ${it.hasProfileEnqueuedForCompilation()}" } }.getOrElse { it.toString() }
                val memory = Debug.MemoryInfo().also(Debug::getMemoryInfo)
                val look = "tema ${c.theme}, vidro ${c.glass}/${c.glassBlur}, fundo ${c.ambient} ${c.living} anda ${c.wallMoves}, tempo ${c.skyWall}/${c.skyMoves}, foto ${c.photoSource} a cada ${c.photoTurn} s, nitidez ${c.sharpness}, taxa ${c.rate}, movimento ${c.motion}, reflexo ${c.tintFromApp}, câmeras ${c.cameras.size} ao vivo ${c.cameraLive}, fileiras ${c.rows.count { it.visible }}, assistente ${HelperService.instance != null}"
                File(Actions.shots(a), "fluidez-${System.currentTimeMillis()}.txt").apply { writeText(listOf(
                    "FG Launcher ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}", com.fglauncher.app.desk.Pace.facts(hub), look,
                    "placa ${notes("placa")}, fundo ${notes("fluidez")}, código: $ready", "memória: ${memory.totalPss / 1024} MB, ${memory.memoryStats}", "ligado há ${age()} min; a TV, há ${SystemClock.elapsedRealtime() / 60_000} min",
                    "", "== O passeio", walk?.toString() ?: "não foi feito", "", "== O que rodava quando faltaram quadros", down, "", "== De meio em meio minuto de movimento", half.joinToString("\n"), "", "== Os engasgos", all.joinToString("\n"), "", "== As últimas marcas", seen.joinToString("; "), "",
                ).joinToString("\n")) }
            }.onFailure { android.util.Log.w("FG", "diário", it) }.getOrNull()
        }
    }
}
