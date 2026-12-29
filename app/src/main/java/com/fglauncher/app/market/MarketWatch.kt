package com.fglauncher.app.market

import android.content.Context
import android.os.PowerManager
import androidx.compose.runtime.snapshotFlow
import com.fglauncher.app.Hub
import com.fglauncher.app.tools.Drawer
import com.fglauncher.app.ui.showPriceNow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Quem confere os avisos de preço. Só trabalha com algum aviso ligado e com a tela acesa, no ritmo em que cada fonte muda. */
class MarketWatch(private val hub: Hub) {
    private val repo get() = hub.market
    private var job: Job? = null
    /** Só nos testes: recebe os avisos no lugar da tela. */
    internal var heard: ((Bell, Quote) -> Unit)? = null

    fun start() {
        if (job != null) return
        job = hub.scope.launch { Drawer.open(hub.app); snapshotFlow { repo.bells.map { it.key }.distinct() }.distinctUntilChanged().collectLatest { keys -> if (keys.isNotEmpty()) watch(keys) } }
    }
    private suspend fun watch(keys: List<String>) {
        while (true) {
            if (hub.app.getSystemService(Context.POWER_SERVICE).let { (it as? PowerManager)?.isInteractive == false }) { repo.patience.rest(60_000, eager = true); continue }
            try { check(keys) } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("FG", "avisos de preço", e) }
            repo.patience.rest(repo.wait(keys) * 1000)
        }
    }
    /** Confere os preços e dá os avisos que valem, um de cada vez. Cada aviso toca uma vez e some da lista. */
    internal suspend fun check(keys: List<String> = repo.bells.map { it.key }.distinct()) {
        repo.refresh(keys)
        val rang = rung(repo.bells, repo.quotes.toMap()) { a, q -> repo.stale(a, q) }; if (rang.isEmpty()) return
        repo.bells = repo.bells.filter { b -> rang.none { it.first.id == b.id } }; if (hub.pact.refused) return
        val h = heard; if (h != null) { rang.forEach { (b, q) -> h(b, q) }; return }
        // Noutra tarefa: tirar o aviso da lista recomeça a vigia, e a faixa interrompida no meio ficaria presa na tela.
        hub.scope.launch { for ((b, q) in rang) showPriceNow(hub, b, q) }
    }
    companion object {
        /** Os avisos cujo preço chegou. Um preço parado, ou noutra moeda, não toca nada: seria um alarme com um número velho. */
        internal fun rung(bells: List<Bell>, quotes: Map<String, Quote>, stale: (Asset, Quote) -> Boolean): List<Pair<Bell, Quote>> = bells.mapNotNull { b ->
            val q = quotes[b.key] ?: return@mapNotNull null; val a = Assets.of(b.key) ?: return@mapNotNull null
            if (q.unit != b.unit || stale(a, q)) null else if (if (b.above) q.price >= b.price else q.price <= b.price) b to q else null
        }
    }
}
