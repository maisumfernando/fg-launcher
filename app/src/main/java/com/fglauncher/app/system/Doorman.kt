package com.fglauncher.app.system

import android.os.SystemClock
import com.fglauncher.app.Hub
import com.fglauncher.app.core.Keymap
import com.fglauncher.app.core.RemoteButton
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Cuida dos aplicativos que a TV abre sozinha quando se aperta um botão de marca. Há dois casos: o botão que nem passa pelo
 * launcher, em que só se vê o aplicativo aparecer; e o que passa, mas a TV abre o aplicativo mesmo assim. Nos dois, o
 * aplicativo da marca sai da frente e entra o que a pessoa escolheu.
 *
 * Quem abre o aplicativo de propósito não é incomodado: se a pessoa acabou de apertar OK ou Voltar, ou se foi o próprio
 * launcher que o abriu, nada acontece.
 */
class Doorman(private val hub: Hub, private val service: HelperService) {
    /** O último aplicativo de verdade na frente. Vazio é o launcher. */
    private var real = ""
    /** A última vez que se apertou algo que abre ou fecha coisas na tela. */
    private var chosen = 0L
    /** A última vez que um botão personalizado fez algo: o que se abre logo depois também foi pedido. */
    private var ran = 0L
    private var before = ""
    private var button: RemoteButton? = null
    private var pressed = 0L
    /** O toque simples deste botão ainda é o de fábrica: o aplicativo da marca pode ficar. */
    private var allowed = false
    /** O que o botão acabou de abrir, para voltar à frente se a TV passar por cima. */
    private var wanted: String? = null
    private var work: Job? = null
    /** O aplicativo que está saindo da frente. Ele ainda pode dar sinal de vida enquanto sai, e isso não é abrir de novo. */
    private var leaving = ""
    private var left = 0L
    /** Quando preenchido, o próximo aplicativo que a TV abrir por um botão é entregue aqui: é assim que se descobre qual é. */
    var caught: ((String) -> Unit)? = null

    fun touched() { chosen = SystemClock.uptimeMillis() }
    fun pressed(b: RemoteButton, stock: Boolean) { button = b; pressed = SystemClock.uptimeMillis(); wanted = null; allowed = stock }
    fun answered(action: String) {
        wanted = action; ran = SystemClock.uptimeMillis()
        // Dois toques, por exemplo: no primeiro, a TV já tinha aberto o aplicativo dela.
        val opens = button?.opens.orEmpty()
        if (opens.isNotEmpty() && real == opens && !action.startsWith("app:") && !action.startsWith("url:") && allowed) dismiss(opens, before, null, run = false)
    }

    /** Uma janela nova apareceu. [mine] é uma tela do launcher; [known], um aplicativo que se abre da tela inicial. */
    fun front(pkg: String, mine: Boolean, known: Boolean) {
        if (mine) { real = ""; return }
        if (!known || pkg == real) return
        val now = SystemClock.uptimeMillis()
        if (pkg == leaving && now - left < 900) return
        before = real; real = pkg
        // O botão chegou ao launcher, e a TV abriu o aplicativo dela por cima.
        val b = button
        if (b != null && now - pressed < 5_000 && chosen < pressed && (b.opens == pkg || b.opens.isEmpty() && !Keys.plain(b.key) && !allowed && unasked(pkg))) {
            if (b.opens.isEmpty()) hub.store.edit { c -> Keymap.keep(c, (c.remotes.firstOrNull { it.same(b) } ?: b).copy(opens = pkg)) }
            if (!allowed && wanted?.startsWith("url:") != true && wanted != "app:$pkg") dismiss(pkg, before, wanted?.takeIf { w -> w.startsWith("app:") }, run = false)
            return
        }
        if (hub.apps.meant(pkg)) return
        // Esperando um botão: o OK que abriu a espera não conta como escolha.
        caught?.let { tell -> Actions.home(hub.app, reset = false); tell(pkg); return }
        if (now - maxOf(chosen, ran) < DELIBERATE) return
        hub.store.now.swaps.firstOrNull { it.app == pkg }?.let { dismiss(it.app, before, it.action, run = true) }
    }

    /** Nada do que o botão pediu abriria este aplicativo: foi a TV. */
    private fun unasked(pkg: String) = !hub.apps.meant(pkg) && wanted.let { w -> w == null || w.startsWith("app:") && w != "app:$pkg" || w.startsWith("five:") || w == "panel" || w == "strip" || w == "screenshot" || w == "black" }

    /** Tira [pkg] da frente. Se [action] abre um aplicativo, ele entra direto; senão, volta-se ao que estava aberto. */
    private fun dismiss(pkg: String, before: String, action: String?, run: Boolean) {
        if (action == "app:$pkg" || action == Keymap.FACTORY) return
        work?.cancel(); leaving = pkg; left = SystemClock.uptimeMillis()
        work = hub.scope.launch {
            val app = action?.takeIf { it.startsWith("app:") }?.removePrefix("app:")
            if (app != null && hub.apps.launch(app, overHome = true)) {
                real = app
                delay(1_500)
                // O outro insistiu e passou à frente: mais uma vez, e só uma.
                if (service.front == pkg) { hub.apps.launch(app, overHome = true); delay(1_200) }
                // Ficou para trás. Encerrado, não toca a vinheta nem reaparece ao apertar Voltar.
                if (service.front != pkg) hub.apps.stop(pkg)
                return@launch
            }
            val stopped = hub.tv.access.value.hasShell && hub.tv.sh("am force-stop $pkg") != null
            // Com um painel por cima, "voltar" fecharia o painel: o que estava aberto volta à frente por outro caminho.
            val quiet = Overs.holding || service.panelOpen
            if (!stopped && !quiet) service.back()
            if (stopped || !quiet) for (i in 0 until 8) { delay(110); if (service.front != pkg) break }
            if (service.front == pkg) { if (before.isEmpty() || !hub.apps.launch(before)) Actions.home(hub.app); delay(500) }
            real = service.front?.takeIf { it != hub.tv.me }.orEmpty()
            // Um aplicativo que a TV abre sozinha ao ligar não pode desligá-la: ela ligaria e desligaria sem parar.
            if (run && action != null) Actions.run(hub, action, alone = hub.dawn.litAgo < 60_000)
        }
    }

    private companion object { const val DELIBERATE = 4_000L }
}
