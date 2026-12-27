package com.fglauncher.app.slides.office

/** Uma cor com transparência. */
class Tone(val r: Int, val g: Int, val b: Int, val a: Double = 1.0) {
    val css: String get() = if (a >= 0.999) "#%02x%02x%02x".format(r, g, b) else "rgba($r,$g,$b,${n(a)})"
    companion object { val BLACK = Tone(0, 0, 0); val WHITE = Tone(255, 255, 255) }
}

/** O que preenche uma forma, um fundo ou uma célula. */
sealed class Fill {
    data object None : Fill()
    class Flat(val tone: Tone) : Fill()
    /** @param angle em graus, no sentido do relógio; nulo quando a cor sai do centro. */
    class Fade(val stops: List<Pair<Double, Tone>>, val angle: Double?, val round: Boolean = false, val cx: Double = 0.5, val cy: Double = 0.5) : Fill()
    /** @param crop quanto se corta de cada lado, de 0 a 1: esquerda, alto, direita, baixo. */
    class Photo(val src: String, val crop: DoubleArray? = null, val alpha: Double = 1.0, /** O tamanho de cada cópia, quando a imagem se repete como azulejo. */ val tile: DoubleArray? = null) : Fill()
    class Weave(val kind: String, val ink: Tone, val paper: Tone) : Fill()

    /** A cor que melhor resume o preenchimento, para uma letra ou uma linha, que aqui têm uma cor só. */
    val main: Tone? get() = when (this) { is Flat -> tone; is Fade -> stops.firstOrNull()?.second; is Weave -> ink; else -> null }
}

class Line(val width: Double, val tone: Tone, val dash: String = "", val cap: String = "", val head: String = "", val tail: String = "", val headSize: Double = 3.0, val tailSize: Double = 3.0)

/** Um traço pronto para o SVG. @param shade como o preenchimento muda neste pedaço: "n" sem, "l" e "ll" mais claro, "d" e "dl" mais escuro. */
class Stroke(val d: String, val shade: String = "", val line: Boolean = true)
class Shape(val strokes: List<Stroke>, val text: DoubleArray? = null, val box: Boolean = false)

class Glow(val dx: Double, val dy: Double, val blur: Double, val tone: Tone)

/** Um pedaço de texto com o mesmo jeito. */
class Bit(
    val text: String, val size: Double, val font: String = "", val bold: Boolean = false, val italic: Boolean = false, val under: Boolean = false, val struck: Boolean = false,
    val tone: Tone? = null, val back: Tone? = null, val gap: Double = 0.0, val raise: Int = 0, val caps: String = "", val go: String = "",
)
class Dot(val text: String, val tone: Tone?, val size: Double, val font: String = "", val picture: String = "")
class Para(
    val bits: List<Bit>, val side: String = "left", val left: Double = 0.0, val first: Double = 0.0, val right: Double = 0.0,
    val before: Double = 0.0, val after: Double = 0.0, /** Vezes a altura da letra; negativo é uma altura fixa em pontos da tela. */ val lines: Double = 1.0, val dot: Dot? = null, val rtl: Boolean = false, val size: Double = 24.0,
)
class Words(
    val paras: List<Para>, val inset: DoubleArray, val stand: String = "top", val center: Boolean = false, val wrap: Boolean = true, val turn: String = "", val cols: Int = 1, val colGap: Double = 0.0,
    /** "shrink": o autor pediu que a letra diminua até caber. */ val fit: String = "",
)

class Cell(val words: Words?, val fill: Fill, val borders: Array<Line?>, val across: Int = 1, val down: Int = 1, val hidden: Boolean = false)
class Grid(val cols: DoubleArray, val rows: DoubleArray, val cells: List<List<Cell>>)

/** Uma peça do slide, já no lugar. As medidas são em pontos de tela de um slide a 96 por polegada. */
data class Item(
    val id: String, val x: Double, val y: Double, val w: Double, val h: Double, val turn: Double = 0.0, val flipX: Boolean = false, val flipY: Boolean = false,
    val shape: Shape? = null, val fill: Fill = Fill.None, val line: Line? = null, val glow: Glow? = null, val words: Words? = null,
    val kids: List<Item>? = null, /** O tamanho que os filhos imaginam ter. */ val inner: DoubleArray? = null,
    val grid: Grid? = null, val raw: String? = null, val video: String = "", val sound: String = "", val go: String = "", val alpha: Double = 1.0,
)

/** Um passo dentro do slide: o que entra ou sai a cada toque. */
class Move(val target: String, val out: Boolean, val fx: String, val way: String, val wait: Int, val time: Int)

class Slide(val back: Fill, val items: List<Item>, val steps: List<List<Move>>, val change: String, val changeTime: Int, val title: String, val notes: String, val dark: Boolean = false)

/** Uma apresentação aberta. Cada slide é lido só quando alguém o pede. */
interface Deck : AutoCloseable {
    val wide: Double
    val high: Double
    val count: Int
    fun slide(i: Int): Slide
    fun title(i: Int): String
    /** Letras que vieram dentro do arquivo: o nome delas e onde estão. */
    val fonts: List<Face> get() = emptyList()
    fun file(path: String): java.io.InputStream?
    fun size(path: String): Long
    /** Já passou por aqui uma figura de um tipo que a TV não desenha, como os EMF e WMF do Windows. */
    val lost: Boolean get() = false
}
class Face(val name: String, val path: String, val bold: Boolean, val italic: Boolean)

/** Um número curto, sempre com ponto, seja qual for o idioma da TV. */
internal fun n(v: Double): String { if (!v.isFinite()) return "0"; val r = Math.round(v * 100); val s = if (r < 0) "-" else ""; val a = Math.abs(r); val f = (a % 100).toInt(); return s + (a / 100) + when { f == 0 -> ""; f % 10 == 0 -> "." + f / 10; f < 10 -> ".0$f"; else -> ".$f" } }
internal fun esc(s: String): String { var plain = true; for (c in s) if (c == '&' || c == '<' || c == '>' || c == '"' || c == '\'' || c < ' ') { plain = false; break }; if (plain) return s; return buildString(s.length + 16) { for (c in s) when (c) { '&' -> append("&amp;"); '<' -> append("&lt;"); '>' -> append("&gt;"); '"' -> append("&quot;"); '\'' -> append("&#39;"); else -> if (c >= ' ' || c == '\n' || c == '\t') append(c) } } }
