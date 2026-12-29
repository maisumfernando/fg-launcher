package com.fglauncher.app.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fglauncher.app.Hub
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.football.Moment
import com.fglauncher.app.market.Assets
import com.fglauncher.app.market.Kind
import com.fglauncher.app.market.Show
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.tools.Drawer
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Txt

// As cotações fora da tela delas: na tela inicial, nos atalhos, no painel e nos botões.

/** O começo do nome de um ativo entre as ferramentas: "market:coin:90". */
internal const val MARKET = "market:"

/** Um ativo, ou o telão, como se fosse uma ferramenta: pode ir para todo lugar aonde elas vão. */
internal fun marketThing(id: String): Tool? {
    val key = id.removePrefix(MARKET); if (key == WALL) return Tool(id, k("Telão de cotações"), k("A sua lista em letras grandes"), Ic.monitor, 0xFF1F7A5A)
    val a = Assets.of(key) ?: return null
    return Tool(id, a.title, k("Cotações"), when (a.kind) { Kind.COIN, Kind.METAL, Kind.MONEY -> Ic.coin; else -> Ic.chart }, (tone(a).value shr 32).toLong())
}

/** O ativo que um cartão mostra. O das Cotações mostra o primeiro da lista da pessoa. */
private fun shown(hub: Hub, id: String): String? = if (id == "market") hub.market.mine.firstOrNull() else id.removePrefix(MARKET).takeIf { it != WALL }

/** Enquanto o cartão está na tela inicial, o preço dele é conferido, e só com o launcher na frente. */
@Composable
internal fun LiveQuote(hub: Hub, id: String) { val key = shown(hub, id) ?: return; DisposableEffect(key) { hub.market.show(key); onDispose { hub.market.hide(key) } } }

/** O que um cartão das cotações tem a dizer em poucas letras. Um preço parado não diz nada: na tela inicial não há lugar para explicar que ele é velho. */
@Composable
internal fun marketNote(hub: Hub, id: String): String? {
    val key = shown(hub, id) ?: return null; val a = Assets.of(key) ?: return null; val q = hub.market.quotes[key] ?: return null; if (hub.market.stale(a, q)) return null
    val price = Show.main(a, q, true) + (if (a.kind == Kind.RATE) "" else Show.change(a, q)?.let { " $it" }.orEmpty()); return if (id == "market") "${if (a.kind == Kind.COIN) a.symbol else a.title} $price" else price
}

/** O preço embaixo do nome, num atalho. Só o de um ativo que a pessoa pôs ali: o atalho das Cotações, que vem de fábrica, não pergunta nada a ninguém. */
@Composable
internal fun shortcutPrice(hub: Hub, id: String): String? {
    if (!id.startsWith("tool:$MARKET")) return null; val x = id.removePrefix("tool:"); LiveQuote(hub, x)
    val key = shown(hub, x) ?: return null; val a = Assets.of(key) ?: return null; val q = hub.market.quotes[key] ?: return null; return if (hub.market.stale(a, q)) null else Show.main(a, q, true)
}

/** A capa de um ativo na tela inicial: o nome, o preço, quanto mudou e o traço do período. Um preço parado aparece apagado e com a hora. */
@Composable
internal fun MarketCover(hub: Hub, key: String, height: Dp, round: Boolean, rested: Boolean) {
    rememberDrawer(); val a = Assets.of(key) ?: return; val repo = hub.market; val q = repo.quotes[key]; val stale = q != null && repo.stale(a, q); val tone = remember(key) { tone(a) }
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(lerp(tone, Color.Black, 0.30f), lerp(tone, Color.Black, 0.66f))))) {
        val soft = Color.White.copy(alpha = 0.78f); val k = height.value / 78f; val small = Type.small.copy(fontSize = Type.small.fontSize * 0.90f * k.coerceIn(0.8f, 1.5f), lineHeight = Type.small.lineHeight * 0.90f * k.coerceIn(0.8f, 1.5f), fontFeatureSettings = "tnum")
        if (round) { Column(Modifier.fillMaxSize().padding(6.dp), Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { AssetMark(a, height * 0.38f); if (q != null) { Txt(Show.main(a, q, true), small, if (stale) soft else Color.White, lines = 1); if (!stale && a.kind != Kind.RATE) Moved(q.move, small) } }; return@Box }
        Column(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp), Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { AssetMark(a, height * 0.25f); Txt(if (a.kind == Kind.COIN) a.symbol else a.title, small, soft, Modifier.weight(1f), lines = 1, slide = rested) }
            Column {
                Txt(q?.let { Show.main(a, it, true) } ?: "–", Type.heading.copy(fontSize = Type.heading.fontSize * 0.94f * k.coerceIn(0.7f, 1.5f), lineHeight = Type.heading.lineHeight * 0.9f * k.coerceIn(0.7f, 1.5f), fontFeatureSettings = "tnum"), if (stale) soft else Color.White, lines = 1)
                if (q != null) if (stale) Txt(Show.stamp(q, Fg.conf.clock24, Moment.now()), small, soft, lines = 1) else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { // O gráfico fica no espaço que sobra ao lado, e nunca atrás das letras.
                    if (a.kind == Kind.RATE) Txt(since(a, q), small, soft, lines = 1) else Moved(q.move, small)
                    Spark(repo.sparks[key].orEmpty(), Modifier.weight(1f).height(height * 0.21f), neutral = true, ink = Color.White.copy(alpha = 0.72f))
                }
            }
        }
    }
}
/** A variação em branco sobre a capa colorida: verde e vermelho não se leriam em cima de qualquer cor, e a seta já diz o sentido. */
@Composable
private fun Moved(v: Double?, style: androidx.compose.ui.text.TextStyle) { if (v == null) return; Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) { if (kotlin.math.abs(v) >= 0.005) Icon(if (v > 0) Ic.up else Ic.down, (style.fontSize.value * 0.9f).dp, Color.White, true); Txt(Show.move(v), style, Color.White, lines = 1) } }
