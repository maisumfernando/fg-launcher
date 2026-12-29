package com.fglauncher.app.market

import android.content.Context
import android.os.PowerManager
import androidx.compose.runtime.snapshotFlow
import com.fglauncher.app.Hub
import com.fglauncher.app.tools.Drawer
import com.fglauncher.app.ui.showPriceNow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
            if (hub.app.getSystemService(Context.POWER_SERVICE).let { (it as? PowerManager)?.isInteractive == false }) { delay(60_000); continue }
            try { check(keys) } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("FG", "avisos de preço", e) }
            delay(repo.wait(keys) * 1000)
        }
    }
    /** Confere os preços e dá os avisos que valem, um de cada vez. Cada aviso toca uma vez e some da lista. */
    internal suspend fun check(keys: List<String> = repo.bells.map { it.key }.distinct()) {
        repo.refresh(keys)
        for ((b, q) in rung(repo.bells, repo.quotes.toMap()) { a, q -> repo.stale(a, q) }) {
            repo.bells = repo.bells.filter { it.id != b.id }; if (hub.pact.refused) continue
            val h = heard; if (h != null) h(b, q) else showPriceNow(hub, b, q)
        }
    }
    companion object {
        /** Os avisos cujo preço chegou. Um preço parado, ou noutra moeda, não toca nada: seria um alarme com um número velho. */
        internal fun rung(bells: List<Bell>, quotes: Map<String, Quote>, stale: (Asset, Quote) -> Boolean): List<Pair<Bell, Quote>> = bells.mapNotNull { b ->
            val q = quotes[b.key] ?: return@mapNotNull null; val a = Assets.of(b.key) ?: return@mapNotNull null
            if (q.unit != b.unit || stale(a, q)) null else if (if (b.above) q.price >= b.price else q.price <= b.price) b to q else null
        }
    }
}
