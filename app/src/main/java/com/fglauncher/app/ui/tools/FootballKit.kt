package com.fglauncher.app.ui.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fglauncher.app.core.I18n
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import com.fglauncher.app.football.Badges
import com.fglauncher.app.football.Club
import com.fglauncher.app.football.Diff
import com.fglauncher.app.football.Game
import com.fglauncher.app.football.Moment
import com.fglauncher.app.theme.Fg
import com.fglauncher.app.theme.Type
import com.fglauncher.app.ui.kit.Ic
import com.fglauncher.app.ui.kit.Icon
import com.fglauncher.app.ui.kit.Mola
import com.fglauncher.app.ui.kit.Txt
import com.fglauncher.app.ui.kit.body
import com.fglauncher.app.ui.kit.rememberTouch
import com.fglauncher.app.ui.kit.tv
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

/**
 * O distintivo de um clube: um escudo com as cores e as letras dele. É um desenho daqui, igual para todos; os escudos de verdade têm
 * dono. As letras fazem parte do desenho: quem ouve a tela já tem o nome do time ao lado.
 */
@Composable
internal fun Crest(name: String, size: Dp, modifier: Modifier = Modifier, id: String = "") {
    val b = remember(name, id) { Badges.of(name, id) }
    val one = Color(b.one); val two = Color(b.two); val rim = Fg.c.text.copy(alpha = 0.30f)
    val ink = if (one.luminance() > 0.30f) Color(0xFF14161C) else Color.White
    val pen = rememberTextMeasurer(1); val style = Type.small.copy(fontSize = (size.value * 0.27f).sp, lineHeight = (size.value * 0.30f).sp, letterSpacing = 0.sp, color = ink)
    val letters = remember(b.letters, style) { if (size >= 26.dp) pen.measure(b.letters, style) else null }
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val p = Path().apply { moveTo(w * 0.10f, h * 0.06f); lineTo(w * 0.90f, h * 0.06f); lineTo(w * 0.90f, h * 0.52f); cubicTo(w * 0.90f, h * 0.76f, w * 0.68f, h * 0.90f, w * 0.50f, h * 0.98f); cubicTo(w * 0.32f, h * 0.90f, w * 0.10f, h * 0.76f, w * 0.10f, h * 0.52f); close() }
        clipPath(p) { drawRect(one); drawRect(two, Offset(0f, h * 0.60f), Size(w, h * 0.40f)); drawRect(one, Offset(0f, h * 0.70f), Size(w, h * 0.07f)) }
        drawPath(p, rim, style = Stroke((w * 0.035f).coerceAtLeast(1f)))
        if (letters != null) drawText(letters, topLeft = Offset((w - letters.size.width) / 2f, h * 0.335f - letters.size.height / 2f))
    }
}

/** O que uma posição na tabela vale. A cor e o nome são daqui; o texto da fonte serve para reconhecer qual é. */
internal enum class Zone(val tone: Long, val title: String) {
    CHAMPION(0xFFE0B040, k("Campeão")), CONTINENT(0xFF3F8CE8, k("Libertadores")), EARLY(0xFF7AB4F0, k("Pré-Libertadores")), SECOND(0xFF4FB3A5, k("Sul-Americana")), CHAMPIONS(0xFF4A62D8, k("Liga dos Campeões")), EUROPA(0xFFE8803A, k("Liga Europa")), CONFERENCE(0xFF4CB86A, k("Liga Conferência")), NORTH(0xFF4A62D8, k("Copa dos Campeões da CONCACAF")), CENTRAL(0xFF4CB86A, k("Copa Centro-Americana")), CARIBBEAN(0xFF4CB86A, k("Copa do Caribe")),
    UP(0xFF2FA866, k("Acesso")), NEXT(0xFF3F8CE8, k("Próxima fase")), PLAYOFF(0xFF8FA8C8, k("Repescagem")), DOWN(0xFFE05A5A, k("Rebaixamento"));

    companion object {
        fun of(text: String): Zone? {
            val s = Club.key(text); if (s.isBlank()) return null
            return when {
                "relegation play" in s || "play-in" in s -> PLAYOFF
                // "Advance to the Playoffs": é a fase seguinte do próprio campeonato, com o nome que ela tiver.
                s.startsWith("advance to") && "qualification" !in s || "championship playoff" in s && "copa" !in s -> NEXT
                "centroamericana" in s -> CENTRAL
                "caribena" in s || "club shield" in s -> CARIBBEAN
                "concacaf" in s -> NORTH
                // Em espanhol: o último lugar avisa do risco, mas ainda não é o rebaixamento.
                "ultimo lugar" in s || "riesgo" in s -> null
                "repechaje" in s -> PLAYOFF
                "rebaix" in s || "descenso" in s || "relegat" in s -> DOWN
                "eliminad" in s || "eliminated" in s -> null
                ("champions" in s || "liga dos campeoes" in s) && "libertadores" !in s -> if ("fase de liga" in s || "fase de grupos" in s || "league phase" in s || "league stage" in s || "group stage" in s) CHAMPIONS else if ("play" in s || "qualific" in s || "qualifying" in s || "round" in s) PLAYOFF else CHAMPIONS
                "europa league" in s || "liga europa" in s -> EUROPA
                ("conference" in s || "conferencia" in s) && !s.startsWith("lider") -> CONFERENCE
                "vice" !in s && "campeao" in s && "libertadores" !in s -> CHAMPION
                "libertadores" in s -> if ("preliminar" in s || "segunda fase" in s || "terceira fase" in s || "primeira fase" in s || "pre-" in s || "first stage" in s || "second stage" in s || "third stage" in s || "play-off" in s) EARLY else CONTINENT
                "sul-americana" in s || "sudamericana" in s -> if ("playoff" in s) PLAYOFF else SECOND
                "promo" in s || "acesso" in s || "serie a de" in s || "serie b de" in s || "serie c de" in s && "copa" !in s -> UP
                "playoff" in s || "play-off" in s || "repescagem" in s || "partida extra" in s -> PLAYOFF
                "final" in s || "fase" in s || "classific" in s || "round of" in s || "advance" in s || "avanc" in s || "qualif" in s || "knockout" in s || s.startsWith("lider") -> NEXT
                else -> null
            }
        }
    }
}

/** A fase do jogo no idioma da pessoa. O que é nome próprio, como "Taça Guanabara", fica como é. */
@Composable
internal fun phaseText(phase: String): String = remember(phase, I18n.current) { phaseWords(phase) }

internal fun phaseWords(phase: String): String = phase.split(" · ").filter { it.isNotEmpty() }.joinToString(" · ") { p ->
    val n = p.takeWhile(Char::isDigit)
    when {
        n.isNotEmpty() && p == "${n}ª rodada" -> t("{0}ª rodada", n)
        n.isNotEmpty() && p == "${n}ª fase" -> t("{0}ª fase", n)
        p.startsWith("Grupo ") && p.length < 10 -> t("Grupo {0}", p.drop(6))
        p in WORDS -> t(p)
        else -> p
    }
}

private val WORDS = setOf(k("16 avos de final"), k("Oitavas de final"), k("Quartas de final"), k("Semifinais"), k("Disputa do 3º lugar"), k("Final"), k("Playoffs"), k("Mata-mata"), k("Fase de grupos"), k("Fase de liga"), k("Fase final"), k("Classificação"), k("Classificação geral"), k("Amistosos"), k("Repescagem"), k("Pré-Libertadores"), k("Disputa do título"), k("Vaga na Sul-Americana"), k("Disputa contra o rebaixamento"),
    k("Quadrangular"), k("Triangular"), k("Conferência Leste"), k("Conferência Oeste"), k("Final da 2ª fase"))

/** Há quanto tempo, em poucas letras. */
internal fun ago(at: Long, now: Long = Moment.now()): String { val s = (now - at).coerceAtLeast(0); return when { s < 90 -> t("agora mesmo"); s < 3600 -> t("há {0} min", s / 60); s < 48 * 3600 -> t("há {0} h", s / 3600); else -> t("há {0} dias", s / 86_400) } }

/** O dia e a hora de um jogo, na hora desta TV. Hoje, amanhã e ontem têm nome. */
@Composable
internal fun gameTime(g: Game, long: Boolean = false): String { val h24 = Fg.conf.clock24; return remember(g, h24, I18n.current, Moment.today()) { gameWords(g, h24, long) } }

internal fun gameWords(g: Game, h24: Boolean, long: Boolean = false): String {
    val locale = I18n.locale; val zone = ZoneId.systemDefault()
    val date = if (g.at > 0) Instant.ofEpochSecond(g.at).atZone(zone).toLocalDate() else g.date ?: return ""
    val today = Moment.today(); val stamp = Date(date.atStartOfDay(zone).toInstant().toEpochMilli())
    val near = date.year == today.year || Math.abs(date.toEpochDay() - today.toEpochDay()) < 150
    val day = when (date.toEpochDay() - today.toEpochDay()) { 0L -> t("Hoje"); 1L -> t("Amanhã"); -1L -> t("Ontem")
        else -> SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, if (!near) "dMMMyyyy" else if (long) "EEEEdMMMM" else "EEEdMMM"), locale).format(stamp) }
    return if (g.at <= 0) day else day + ", " + SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, if (h24) "Hm" else "hm"), locale).format(Date(g.at * 1000))
}

private val WON = Color(0xFF1F8148); private val DRAWN = Color(0xFF667085); private val LOST = Color(0xFFC63C43)

/** Bolinhas dos últimos jogos: vitória, empate e derrota, com a letra dentro para quem não distingue as cores. Um desenho só, porque a tabela inteira pode tê-las. */
@Composable
internal fun FormDots(form: List<Int>, size: Dp = 17.dp) {
    if (form.isEmpty()) return
    val pen = rememberTextMeasurer(3); val style = Type.small.copy(fontSize = (size.value * 0.56f).sp, lineHeight = (size.value * 0.7f).sp, color = Color.White)
    val words = remember(style, I18n.current) { listOf(t("D"), t("E"), t("V")).map { pen.measure(it.take(3), style, softWrap = false, maxLines = 1) } }
    val gap = 4.dp
    Canvas(Modifier.width(size * form.size + gap * (form.size - 1)).height(size)) {
        val d = size.toPx(); val step = d + gap.toPx()
        form.forEachIndexed { i, f ->
            // Da direita para a esquerda, o primeiro jogo fica do lado em que se começa a ler.
            val x = (if (layoutDirection == LayoutDirection.Rtl) form.size - 1 - i else i) * step; val w = words[f.coerceIn(-1, 1) + 1]
            drawCircle(if (f > 0) WON else if (f == 0) DRAWN else LOST, d / 2, Offset(x + d / 2, d / 2))
            // Uma palavra comprida, em alguns idiomas, não cabe na bolinha: aí fica só a cor.
            if (w.size.width <= d * 0.9f) drawText(w, topLeft = Offset(x + (d - w.size.width) / 2, (d - w.size.height) / 2))
        }
    }
}

/** Uma partida numa linha: o dia, os dois times e o placar. */
@Composable
internal fun GameRow(g: Game, note: String? = null, requester: FocusRequester? = null, mine: (Club) -> Boolean = { false }, onClick: () -> Unit) {
    val touch = rememberTouch(); val c = Fg.c; val heat = touch.heat
    val now = Moment.now(); val partial = Diff.running(g, now) && g.homeGoals != null
    Row(Modifier.fillMaxWidth().height(52.dp).body(touch, 16.dp, c.glassLow, sink = 0.012f).tv(touch, 16.dp, fill = true, requester = requester, onClick = onClick).padding(horizontal = 14.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
        Column(Modifier.width(162.dp)) {
            Txt(gameTime(g).ifEmpty { t("Sem data") }, Type.label, if (g.live || partial) c.accent else c.text, lines = 1, slide = touch.rested, heat = heat, hot = c.onAccent)
            Txt(note ?: phaseText(g.phase), Type.small, c.muted, lines = 1, slide = touch.rested, heat = heat, hot = c.onAccentSoft)
        }
        Side(g.home, true, g.homeGoals?.let { h -> g.awayGoals?.let { a -> h > a } } == true, mine(g.home), heat, Modifier.weight(1f))
        Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Txt(if (g.homeGoals != null) "${g.homeGoals} × ${g.awayGoals}" else if (g.note.isNotEmpty()) t("Adiado") else "×", if (g.note.isNotEmpty()) Type.small else Type.heading, if (g.homeGoals != null) c.text else c.muted, lines = 1, heat = heat, hot = c.onAccent)
            if (g.live) Txt(if (g.clock == "HT") t("Intervalo") else g.clock, Type.small, c.accent, lines = 1, heat = heat, hot = c.onAccent)
            else if (partial) Txt(t("Parcial"), Type.small, c.accent, lines = 1, heat = heat, hot = c.onAccent)
            else if (g.shootHome != null) Txt("(${g.shootHome} × ${g.shootAway})", Type.small, c.muted, lines = 1, heat = heat, hot = c.onAccentSoft)
        }
        Side(g.away, false, g.homeGoals?.let { h -> g.awayGoals?.let { a -> a > h } } == true, mine(g.away), heat, Modifier.weight(1f))
    }
}

@Composable
private fun Side(club: Club, home: Boolean, won: Boolean, mine: Boolean, heat: Mola, modifier: Modifier) {
    val c = Fg.c
    Row(modifier, Arrangement.spacedBy(10.dp, if (home) Alignment.End else Alignment.Start), Alignment.CenterVertically) {
        val name = @Composable { Txt(club.name, if (won || mine) Type.label else Type.text, if (mine) c.accent else c.text, Modifier.weight(1f, false), lines = 1, align = if (home) TextAlign.End else TextAlign.Start, heat = heat, hot = c.onAccent) }
        if (home) name()
        Crest(club.name, 30.dp, id = club.id)
        if (!home) name()
    }
}

/** A cor de um campeonato, ajustada para ler bem no claro e no escuro. */
@Composable
internal fun toneOf(tone: Long): Color = Color(tone).let { if (Fg.c.dark) it else lerp(it, Color.Black, 0.18f) }

/** Um quadradinho com o símbolo, na cor do campeonato. */
@Composable
internal fun CupMark(tone: Long, size: Dp = 34.dp) = Box(Modifier.size(size).clip(RoundedCornerShape(30)).background(toneOf(tone)), Alignment.Center) { Icon(Ic.trophy, size * 0.58f, Color.White, true) }
