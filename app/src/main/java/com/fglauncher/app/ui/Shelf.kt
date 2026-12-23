package com.fglauncher.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fglauncher.app.data.Blank
import com.fglauncher.app.data.NoPictures
import com.fglauncher.app.data.Photo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * As imagens de um acervo na tela. Quem troca de acervo antes de o anterior responder só pode ver o que escolheu por
 * último: a resposta atrasada do outro, boa ou ruim, é jogada fora. Antes, ela punha o aviso de erro por cima das imagens
 * que já tinham chegado.
 */
class Shelf(private val ask: suspend (source: String, topic: String, page: Int) -> List<Photo>) {
    enum class State { LOADING, READY, FAILED }

    val photos = mutableStateListOf<Photo>()
    var state by mutableStateOf(State.LOADING); private set
    var why by mutableStateOf<Throwable?>(null); private set
    private var page = 0
    private var ended = false
    private var shown = 0
    private var lost = 0

    /** Quantas miniaturas não carregaram sem que nenhuma tivesse carregado. */
    var blanks by mutableIntStateOf(0); private set

    suspend fun open(source: String, topic: String, rest: suspend () -> Unit = {}) {
        photos.clear(); page = 0; ended = false; shown = 0; lost = 0; blanks = 0; broken.clear(); held = ""; why = null; state = State.LOADING
        rest()
        val got = try { ask(source, topic, 0) } catch (e: CancellationException) { throw e } catch (e: Exception) { currentCoroutineContext().ensureActive(); fail(e); return }
        currentCoroutineContext().ensureActive()
        if (got.isEmpty()) fail(NoPictures()) else { photos += got.distinctBy { it.id }; state = State.READY }
    }

    /** Mais uma página, quando a pessoa chega perto do fim. Uma página que falha não estraga as que já estão na tela. */
    suspend fun more(source: String, topic: String) {
        if (state != State.READY || ended) return
        val next = page + 1
        val got = try { ask(source, topic, next) } catch (e: CancellationException) { throw e } catch (_: Exception) { return }
        currentCoroutineContext().ensureActive()
        page = next
        val known = photos.mapTo(HashSet()) { it.id }
        val new = got.filter { known.add(it.id) }
        if (new.isEmpty()) ended = true else photos += new
    }

    /** A imagem sob o foco: essa não some da tela, mesmo que não carregue. */
    var held = ""
    private val broken = HashSet<String>()

    fun loaded() { shown++; blanks = 0; prune() }
    fun failed(id: String) { lost++; broken += id; if (shown == 0) blanks = lost else prune() }
    /** Uma ou outra que não carrega sai da lista. Enquanto nenhuma carregou, ficam todas: pode ser a rede. */
    private fun prune() { if (broken.isEmpty()) return; photos.removeAll { it.id in broken && it.id != held }; broken.clear() }

    /** A lista está na tela e nenhuma miniatura chegou ainda, nem boa nem ruim: a rede as deixou esperando. */
    val stuck: Boolean get() = state == State.READY && shown == 0

    /** A lista veio, mas as imagens dela não: é o mesmo que não ter vindo nada, e a tela tem de dizer. */
    fun blank() = fail(Blank())

    private fun fail(e: Throwable) { photos.clear(); why = e; state = State.FAILED }
}
