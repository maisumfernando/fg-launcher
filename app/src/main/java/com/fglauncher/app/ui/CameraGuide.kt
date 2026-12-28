package com.fglauncher.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fglauncher.app.Hub
import com.fglauncher.app.camera.Brand
import com.fglauncher.app.camera.Brands
import com.fglauncher.app.camera.Found
import com.fglauncher.app.camera.Guide
import com.fglauncher.app.camera.Onvif
import com.fglauncher.app.camera.Setup
import com.fglauncher.app.core.t
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Busy
import com.fglauncher.app.ui.kit.Button
import com.fglauncher.app.ui.kit.Glass
import com.fglauncher.app.ui.kit.Glyph
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Line
import com.fglauncher.app.ui.kit.LocalEntry
import com.fglauncher.app.ui.kit.LocalModals
import com.fglauncher.app.ui.kit.Meter
import com.fglauncher.app.ui.kit.Modals
import com.fglauncher.app.ui.kit.PeekBud
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.Typing
import com.fglauncher.app.ui.kit.enterAt
import com.fglauncher.app.ui.kit.keepFocus
import com.fglauncher.app.ui.kit.pick
import com.fglauncher.app.ui.kit.type
import com.fglauncher.app.ui.kit.veiled
import kotlinx.coroutines.delay

/** A câmera já está na lista: sobra dar um nome e oferecer a tela inicial. Vale para o guia e para o cadastro direto. */
internal fun welcome(hub: Hub, modals: Modals, done: Setup.Result.Done, tested: Boolean) {
    if (done.more.isNotEmpty()) { hub.toast(t("{0} câmeras adicionadas", done.more.size + 1)); return }
    // Por baixo fica a pergunta dos favoritos: ela aparece quando a do nome fecha, de qualquer jeito.
    offerFavorite(hub, modals, done.camera.id)
    nameCamera(hub, modals, done.camera, if (tested) t("Funcionou. Que nome dar a ela?") else t("Que nome dar à câmera?"))
}

/** O que está na tela do guia. As de [Way.PATH] saem do caminho da marca (ver Guide); as outras são desvios. */
private enum class Way { BRAND, UNSURE, PATH, IP, STUCK, SLEEPER }

/**
 * Adicionar câmera, para quem nunca ouviu falar de IP nem de RTSP: a marca primeiro e uma coisa por tela, com o Voltar desfazendo só o último
 * passo. A busca na rede começa junto, por baixo, para a lista já estar pronta quando for a hora dela. Quem conhece a câmera vai direto ao
 * cadastro de sempre ([AddCamera]), no botão da primeira tela.
 */
@Composable
fun CameraGuide(hub: Hub, close: () -> Unit) {
    val modals = LocalModals.current
    val net by hub.net.now.collectAsState()
    var found by remember { mutableStateOf<List<Found>>(emptyList()) }
    var searching by remember { mutableStateOf(true) }
    var part by remember { mutableFloatStateOf(0f) }
    var turn by remember { mutableIntStateOf(0) }
    LaunchedEffect(turn) { searching = true; part = 0f; val old = found; runCatching { Onvif.discover(hub.app, net.ip, { part = it }) { found = Guide.join(old, it) } }; searching = false }

    var way by remember { mutableStateOf(Way.BRAND) }
    var b by remember { mutableStateOf<Brand?>(null) }
    var pick by remember { mutableStateOf<Found?>(null) }
    var early by remember { mutableStateOf(false) }
    var at by remember { mutableIntStateOf(0) }
    var host by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var channel by remember { mutableIntStateOf(1) }
    var fault by remember { mutableStateOf("") }
    var state by remember { mutableStateOf("") }
    val path = remember(b, early) { b?.let { Guide.path(it, early) }.orEmpty() }
    LaunchedEffect(b, host, user, pass, channel) { b?.let { if (host.isNotEmpty() || pass.isNotEmpty()) Setup.draft = Setup.Draft(it.id, host, user, pass, channel) } }

    fun go(n: Int) {
        at = n.coerceIn(0, path.lastIndex.coerceAtLeast(0)); way = Way.PATH
        // Quem acabou de ligar a transmissão no aplicativo só agora tem o que achar: a busca que já terminou recomeça.
        if (path.getOrNull(at)?.stop == Guide.Stop.WHICH && !searching && found.none { it.brand == b?.id }) turn++
    }
    fun next() = go(at + 1)
    fun to(s: Guide.Stop) = path.indexOfFirst { it.stop == s }.let { if (it >= 0) go(it) else go(0) }
    fun start(brand: Brand, f: Found?) {
        val d = Setup.draft?.takeIf { it.brand == brand.id && (f == null || it.host == f.host) }
        b = brand; pick = f; early = f != null; host = f?.host ?: d?.host.orEmpty(); user = d?.user ?: brand.user; pass = d?.password.orEmpty(); channel = d?.channel ?: 1; at = 0; way = Way.PATH
    }
    fun done(r: Setup.Result.Done, tested: Boolean) { Setup.keep(hub, r, pick?.onvif); close(); welcome(hub, modals, r, tested) }
    /** Um passo para trás. Falso na primeira tela, em que o Voltar fecha a janela. */
    fun back(): Boolean {
        when (way) {
            Way.BRAND -> return false
            Way.UNSURE -> way = Way.BRAND
            Way.SLEEPER -> way = Way.PATH
            Way.IP -> way = Way.PATH
            Way.STUCK -> to(Guide.Stop.PASS)
            // O teste em andamento não é um lugar para parar: dele se volta à senha.
            Way.PATH -> if (at == 0) { way = if (early) Way.UNSURE else Way.BRAND } else go(at - 1)
        }
        return true
    }
    val entry = LocalEntry.current
    entry?.back = ::back

    val brand = b
    val now = path.getOrNull(at)
    val help = brand?.steps?.getOrNull(brand.key)?.let { t(it) }.orEmpty()
    // Cada tela é uma peça nova: o foco de uma não sobra na outra.
    key(way, at, brand?.id) {
        when {
            way == Way.BRAND || brand == null && way == Way.PATH -> Page(t("Qual é a marca da câmera?"), t("Costuma ser o nome do aplicativo em que você vê a câmera no celular."), Ic.camera, foot = { _ ->
                Button(t("Preencher pelo celular"), Ic.phone) { modals.open { c2 -> PhoneSheet(hub, c2, "#mais") } }
                Button(t("Fechar")) { close() }
            }) { first ->
                item(key = "?") { Line(t("Não sei a marca"), t("A TV ajuda a descobrir"), Ic.search, requester = first) { way = Way.UNSURE } }
                item(key = "direto") { Line(t("Já sei o IP e a senha"), t("O cadastro direto, numa tela só"), Ic.keyboard) { close(); modals.open { c2 -> AddCamera(hub, c2) } } }
                items(Brands.all.filter { it.id != "other" }, key = { it.id }) { x -> Line(t(x.name), glyph = Ic.camera, value = if (found.any { it.brand == x.id }) t("Achei uma na rede") else null) { start(x, null) } }
            }
            way == Way.UNSURE -> Page(t("Vamos descobrir a marca"), t("Veja o nome do aplicativo da câmera no celular, a caixa ou a etiqueta embaixo dela. Se a TV achar a câmera na rede, escolha-a aqui."), Ic.search, foot = { _ ->
                Button(t("Ver as marcas")) { way = Way.BRAND }
                Button(t("Buscar de novo"), Ic.refresh, enabled = !searching) { turn++ }
            }, spot = found.isNotEmpty()) { first ->
                item(key = "busca") { Search(searching, part, found.size, net.ip.isEmpty()) }
                cameras(found, first) { f -> start(Brands.byId(f.brand ?: "other"), f) }
                item(key = "nada") { Line(t("Continuar sem saber a marca"), t("A TV testa os endereços mais comuns, um por um"), Ic.right, requester = first.takeIf { found.isEmpty() }) { start(Brands.byId("other"), null) } }
            }
            way == Way.SLEEPER -> Page(t("Essa câmera não manda imagem para a TV"), t("Ela economiza energia dormindo, ou só conversa com a internet do fabricante, e nenhum ajuste muda isso. Ela continua funcionando no aplicativo dela, no celular."), Ic.warning, foot = { first ->
                Button(t("Escolher outra marca"), requester = first, primary = true) { way = Way.BRAND }
                Button(t("Fechar")) { close() }
            })
            way == Way.IP -> Page(t("Digite o IP da câmera"), if (brand?.id == "phonecam") help else t("É o endereço dela na sua rede: quatro números separados por pontos, como 192.168.1.50. No aplicativo da câmera, ele fica nas configurações, em Informações do aparelho ou em Rede."), Ic.wifi, foot = { first ->
                Button(t("Continuar"), Ic.check, primary = true, enabled = host.isNotBlank(), requester = first) { next() }
                Button(t("Voltar")) { back() }
                PeekBud()
            }, main = host.isNotBlank()) { first ->
                item { Line(t("IP da câmera"), glyph = Ic.wifi, value = if (host.isBlank()) t("Digitar") else veiled(host), requester = if (host.isBlank()) first else null) { modals.type(t("IP da câmera"), host, t("Exemplo: 192.168.1.50. Também aceita um endereço rtsp:// completo."), Typing.IP) { host = it; pick = null } } }
            }
            way == Way.STUCK && brand != null -> Stuck(brand, fault, help, again = { to(Guide.Stop.TEST) }, retype = { to(Guide.Stop.PASS) }, other = { if (early) { early = false; way = Way.PATH }; at = Guide.path(brand, false).indexOfFirst { it.stop == Guide.Stop.WHICH }; way = Way.PATH; turn++ }, steps = { go(0) }, any = { b = Brands.byId("other"); at = Guide.path(Brands.byId("other"), early).lastIndex; way = Way.PATH }, keep = { done(Setup.Result.Done(Setup.asTold(brand.id, host, user, pass, channel)), false) })
            brand == null || now == null -> Unit
            else -> {
                val count = path.size; val eyebrow = t(brand.name) + " · " + t("Passo {0} de {1}", at + 1, count); val gone = (at + 1f) / count
                when (now.stop) {
                    Guide.Stop.LIMIT -> Page(t("A sua câmera fica ligada na tomada?"), listOfNotNull(t(Guide.BATTERY), brand.steps.getOrNull(brand.limit)?.let { t(it) }).joinToString("\n\n"), Ic.plug, eyebrow, gone, foot = { first ->
                        Button(t("Sim, na tomada"), Ic.check, primary = true, requester = first) { next() }
                        Button(t("Não, é a bateria ou a chip")) { way = Way.SLEEPER }
                        Button(t("Voltar")) { back() }
                    })
                    Guide.Stop.APP -> Page(t(brand.steps[now.step]), t("Faça isso no celular e volte aqui. Não há pressa: esta tela espera."), Ic.phone, eyebrow, gone, big = true, foot = { first ->
                        Button(t("Já fiz"), Ic.check, primary = true, requester = first) { next() }
                        Button(t("Voltar")) { back() }
                    })
                    Guide.Stop.WHICH -> Page(t("Qual destas é a sua câmera?"), null, Ic.search, eyebrow, gone, foot = { _ ->
                        Button(t("Digitar o IP"), Ic.keyboard) { way = Way.IP }
                        Button(t("Buscar de novo"), Ic.refresh, enabled = !searching) { turn++ }
                        Button(t("Voltar")) { back() }
                    }, spot = found.isNotEmpty()) { first ->
                        item(key = "busca") { Search(searching, part, found.size, net.ip.isEmpty()) }
                        cameras(found.sortedBy { if (it.brand == brand.id) 0 else 1 }, first) { f -> pick = f; host = f.host; next() }
                        item(key = "ip") { Line(t("A minha não apareceu"), t("Digite o IP que está no aplicativo da câmera"), Ic.keyboard, requester = first.takeIf { found.isEmpty() }) { way = Way.IP } }
                    }
                    Guide.Stop.USER -> Page(t("Qual é o usuário da câmera?"), if (brand.id == "phonecam") t("Se você não criou usuário nem senha no aplicativo, é só continuar.") else help, Ic.user, eyebrow, gone, foot = { first ->
                        Button(t("Continuar"), Ic.check, primary = true, requester = first) { next() }
                        Button(t("Voltar")) { back() }
                    }, main = user.isNotEmpty() || brand.id == "phonecam") { first ->
                        item { Line(t("Usuário"), glyph = Ic.user, value = user.ifBlank { t("Digitar") }, requester = if (user.isEmpty() && brand.id != "phonecam") first else null) { modals.type(t("Usuário"), user) { user = it } } }
                    }
                    Guide.Stop.PASS -> Page(if (brand.secret == Brands.PASSWORD) t("Digite a senha da câmera") else t(brand.secret), help, Ic.key, eyebrow, gone, foot = { first ->
                        Button(if (brand.channels) t("Continuar") else t("Testar a câmera"), Ic.check, primary = true, requester = first) { next() }
                        Button(t("Voltar")) { back() }
                    }, main = pass.isNotEmpty() || brand.id == "phonecam") { first ->
                        item { Line(t(brand.secret), glyph = Ic.key, value = if (pass.isEmpty()) t("Digitar") else "•".repeat(pass.length.coerceAtMost(12)), requester = if (pass.isEmpty() && brand.id != "phonecam") first else null) { modals.type(t(brand.secret), pass, kind = Typing.SECRET) { pass = it } } }
                        item { Line(t("Usuário"), if (user == brand.user && user.isNotEmpty()) t("Este é o de fábrica. Só mude se você criou outro") else null, Ic.user, user.ifBlank { t("Digitar") }) { modals.type(t("Usuário"), user) { user = it } } }
                    }
                    Guide.Stop.CHANNEL -> Page(t("É uma câmera só ou um gravador?"), t("Gravador é a caixa que junta várias câmeras."), Ic.list, eyebrow, gone, foot = { _ -> Button(t("Voltar")) { back() } }) { first ->
                        item { Line(t("Uma câmera só"), glyph = Ic.camera, requester = first) { channel = 1; next() } }
                        item { Line(t("Gravador: trazer todas as câmeras"), glyph = Ic.grid) { channel = 0; next() } }
                        item { Line(t("Gravador: só uma delas"), t("Você escolhe o número do canal"), Ic.list) { modals.pick(t("Canal"), (1..32).map { it to "$it" }, channel.coerceAtLeast(1)) { channel = it; next() } } }
                    }
                    Guide.Stop.TEST -> {
                        LaunchedEffect(Unit) {
                            state = t("Procurando o vídeo da câmera…")
                            when (val r = Setup.find(brand.id, pick?.name.orEmpty(), host, user, pass, channel, pick?.onvif) { i, n -> state = if (channel == 0 && n == 32) t("Procurando a câmera {0}…", i) else t("Testando {0} de {1}…", i, n) }) {
                                is Setup.Result.Done -> done(r, true)
                                is Setup.Result.Fail -> { fault = r.reason; way = Way.STUCK }
                            }
                        }
                        Page(t("Testando a câmera"), t("Isso leva alguns segundos."), Ic.camera, eyebrow, gone, foot = { first -> Button(t("Cancelar"), requester = first) { back() } }) { _ ->
                            item { Row(Modifier.padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Busy(30.dp); Txt(state, Type.heading) } }
                        }
                    }
                }
            }
        }
    }
}

/** As câmeras achadas. A primeira pega o foco quando ele ainda não tem dono. */
private fun LazyListScope.cameras(found: List<Found>, first: FocusRequester?, onPick: (Found) -> Unit) = items(found, key = { it.host }) { f ->
    val brand = f.brand?.let { t(Brands.byId(it).name) }
    Line(f.name.ifBlank { brand ?: t("Câmera") }, listOfNotNull(brand?.let { t("Parece ser {0}", it) }, veiled(f.host)).joinToString(" · "), Ic.camera, if (Fg.conf.cameras.any { it.host.startsWith(f.host) }) t("Já adicionada") else null, requester = first?.takeIf { f.host == found.first().host }) { onPick(f) }
}

/** Não deu certo: o que aconteceu, o que conferir e a saída mais provável já com o foco. */
@Composable
private fun Stuck(b: Brand, fault: String, help: String, again: () -> Unit, retype: () -> Unit, other: () -> Unit, steps: () -> Unit, any: () -> Unit, keep: () -> Unit) = when (fault) {
    Setup.WRONG -> Page(t("A câmera recusou a senha"), t("Ela está na rede e respondeu: só o usuário ou a senha não bateu.") + "\n\n" + help, Ic.lock, foot = { first ->
        Button(t("Digitar de novo"), Ic.key, primary = true, requester = first) { retype() }
        Button(t("Rever os passos")) { steps() }
        Button(t("Salvar assim mesmo")) { keep() }
    })
    Setup.AWAY -> Page(t("A câmera não respondeu"), listOfNotNull(t("1. Veja se ela está ligada e com a luz acesa."), t("2. Ela e a TV precisam estar no mesmo Wi-Fi. O de visitas não serve."), if (b.todo.isEmpty()) null else t("3. Confira se a transmissão foi mesmo ligada no aplicativo da câmera. Se essa opção não existe no seu modelo, ele só funciona no aplicativo do fabricante.")).joinToString("\n"), Ic.wifi, foot = { first ->
        Button(t("Tentar de novo"), Ic.refresh, primary = true, requester = first) { again() }
        Button(t("Escolher outra câmera")) { other() }
        Button(t("Rever os passos")) { steps() }
        Button(t("Salvar assim mesmo")) { keep() }
    })
    else -> Page(t("A câmera respondeu, mas não reconheci a imagem dela"), if (b.id == "other") t("Nenhum endereço conhecido serviu. Veja no aplicativo ou no manual se ela tem RTSP ou ONVIF: sem um dos dois, só o aplicativo do fabricante mostra a imagem.") else t("Muitas câmeras são vendidas com um nome e feitas por outra marca. A TV pode testar os endereços de todas."), Ic.camera, foot = { first ->
        if (b.id == "other") Button(t("Tentar de novo"), Ic.refresh, primary = true, requester = first) { again() } else Button(t("Testar os de todas as marcas"), Ic.search, primary = true, requester = first) { any() }
        Button(t("Rever os passos")) { steps() }
        Button(t("Salvar assim mesmo")) { keep() }
    })
}

/**
 * Uma tela do guia: em que passo se está, uma frase grande, a explicação e os botões. Com [list], o foco começa na linha que pegou o pedido; sem
 * ela, ou com [main], no botão principal. Quando [spot] muda, o foco é pedido de novo. Pedir o foco uma vez não basta numa TV lenta: a tela pode ainda não existir.
 */
@Composable
private fun Page(title: String, text: String?, glyph: Glyph, eyebrow: String = "", gone: Float = 0f, big: Boolean = false, main: Boolean = false, spot: Boolean = false, foot: @Composable (FocusRequester) -> Unit, list: (LazyListScope.(FocusRequester) -> Unit)? = null) = Glass(Modifier.width(720.dp).height(480.dp)) {
    val first = remember { FocusRequester() }; val row = remember { FocusRequester() }; val lines = remember { FocusRequester() }
    var held by remember { mutableStateOf(false) }
    // Digitada a senha, ou achada a câmera, o foco vai sozinho para o que se faz em seguida.
    LaunchedEffect(main, spot) { delay(60); var n = 0; var sent = false; while (!(sent && held) && n++ < 25) { sent = runCatching { first.requestFocus() }.isSuccess || sent; delay(60) } }
    val scroll = rememberLazyListState()
    Column(Modifier.padding(28.dp).onFocusChanged { held = it.hasFocus }) {
        if (eyebrow.isNotEmpty()) { Txt(eyebrow, Type.small, Fg.c.accent, lines = 1); Meter(gone, Modifier.padding(top = 8.dp, bottom = 16.dp).fillMaxWidth()) }
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(glyph, 30.dp, Fg.c.accent, true)
            Txt(title, if (big) Type.title.copy(fontSize = 22.sp, lineHeight = 31.sp) else Type.title, lines = if (big) 7 else 3)
        }
        if (!text.isNullOrBlank()) Txt(text, Type.text.copy(fontSize = 16.sp, lineHeight = 23.sp), Fg.c.muted, Modifier.padding(top = 10.dp))
        if (list != null) LazyColumn(Modifier.weight(1f).padding(top = 12.dp).keepFocus(), scroll, verticalArrangement = Arrangement.spacedBy(2.dp)) { list(if (main) lines else first) } else Spacer(Modifier.weight(1f))
        Row(Modifier.padding(top = 14.dp).keepFocus(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { foot(if (list != null && !main) row else first) }
    }
}
