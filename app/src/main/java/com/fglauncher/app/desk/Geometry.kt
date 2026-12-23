package com.fglauncher.app.desk

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Um retângulo da mesa, nas medidas dela. */
@Serializable
data class Area(val x: Float, val y: Float, val w: Float, val h: Float) {
    val right get() = x + w
    val bottom get() = y + h
    val cx get() = x + w / 2
    val cy get() = y + h / 2
    fun has(px: Float, py: Float) = px >= x && py >= y && px < right && py < bottom
    fun near(o: Area, by: Float = 1.5f) = abs(x - o.x) < by && abs(y - o.y) < by && abs(w - o.w) < by && abs(h - o.h) < by
}

/** Os encaixes de uma janela. */
@Serializable
enum class Zone { FREE, FULL, LEFT, RIGHT, TOP, BOTTOM, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, THIRD_LEFT, THIRD_MIDDLE, THIRD_RIGHT, MIDDLE }

/** A proporção do que a janela mostra. */
@Serializable
enum class Shape(val ratio: Float) { ANY(0f), WIDE(16f / 9), CLASSIC(4f / 3), SQUARE(1f), TALL(9f / 16), PAGE(1f / 1.414f) }

/**
 * As contas das janelas: onde cada uma cabe, onde encaixa e como muda de tamanho. Nada aqui sabe de tela, e por isso tudo é
 * conferido por testes que rodam em segundos.
 */
object Geometry {
    const val MIN_W = 250f
    const val MIN_H = 170f
    /** A altura da barra de título, que não entra na proporção. */
    const val BAR = 36f
    const val GAP = 8f

    const val L = 1
    const val T = 2
    const val R = 4
    const val B = 8

    fun zone(z: Zone, a: Area, gap: Float = GAP): Area {
        val w2 = (a.w - gap) / 2; val h2 = (a.h - gap) / 2; val w3 = (a.w - 2 * gap) / 3
        val rx = a.x + w2 + gap; val by = a.y + h2 + gap
        return when (z) {
            Zone.FREE, Zone.FULL -> a
            Zone.LEFT -> Area(a.x, a.y, w2, a.h)
            Zone.RIGHT -> Area(rx, a.y, w2, a.h)
            Zone.TOP -> Area(a.x, a.y, a.w, h2)
            Zone.BOTTOM -> Area(a.x, by, a.w, h2)
            Zone.TOP_LEFT -> Area(a.x, a.y, w2, h2)
            Zone.TOP_RIGHT -> Area(rx, a.y, w2, h2)
            Zone.BOTTOM_LEFT -> Area(a.x, by, w2, h2)
            Zone.BOTTOM_RIGHT -> Area(rx, by, w2, h2)
            Zone.THIRD_LEFT -> Area(a.x, a.y, w3, a.h)
            Zone.THIRD_MIDDLE -> Area(a.x + w3 + gap, a.y, w3, a.h)
            Zone.THIRD_RIGHT -> Area(a.x + 2 * (w3 + gap), a.y, w3, a.h)
            Zone.MIDDLE -> Area(a.x + a.w * 0.15f, a.y + a.h * 0.07f, a.w * 0.70f, a.h * 0.86f)
        }
    }

    /**
     * Em que encaixe a janela cai quando é solta com o ponteiro neste ponto. As bordas dos lados dividem a tela ao meio, os
     * cantos em quatro, e a de cima toma tudo.
     */
    fun snap(px: Float, py: Float, a: Area, edge: Float = 14f): Zone {
        val corner = a.h * 0.22f
        val left = px <= a.x + edge; val right = px >= a.right - edge; val top = py <= a.y + edge
        return when {
            left && py < a.y + corner -> Zone.TOP_LEFT
            left && py > a.bottom - corner -> Zone.BOTTOM_LEFT
            left -> Zone.LEFT
            right && py < a.y + corner -> Zone.TOP_RIGHT
            right && py > a.bottom - corner -> Zone.BOTTOM_RIGHT
            right -> Zone.RIGHT
            top -> Zone.FULL
            else -> Zone.FREE
        }
    }

    /** O encaixe seguinte, pelas setas do teclado: a mesma seta duas vezes vai mais longe, e a contrária desfaz. */
    fun step(from: Zone, dx: Int, dy: Int): Zone? = when {
        dx < 0 -> when (from) { Zone.RIGHT -> Zone.FREE; Zone.TOP_RIGHT -> Zone.TOP_LEFT; Zone.BOTTOM_RIGHT -> Zone.BOTTOM_LEFT; Zone.LEFT -> Zone.THIRD_LEFT; else -> Zone.LEFT }
        dx > 0 -> when (from) { Zone.LEFT -> Zone.FREE; Zone.TOP_LEFT -> Zone.TOP_RIGHT; Zone.BOTTOM_LEFT -> Zone.BOTTOM_RIGHT; Zone.RIGHT -> Zone.THIRD_RIGHT; else -> Zone.RIGHT }
        dy < 0 -> when (from) { Zone.LEFT -> Zone.TOP_LEFT; Zone.RIGHT -> Zone.TOP_RIGHT; Zone.BOTTOM_LEFT -> Zone.LEFT; Zone.BOTTOM_RIGHT -> Zone.RIGHT; else -> Zone.FULL }
        dy > 0 -> when (from) { Zone.LEFT -> Zone.BOTTOM_LEFT; Zone.RIGHT -> Zone.BOTTOM_RIGHT; Zone.TOP_LEFT -> Zone.LEFT; Zone.TOP_RIGHT -> Zone.RIGHT; Zone.FREE -> null; else -> Zone.FREE }
        else -> from
    }

    /** Mantém a janela à mão: a barra de título nunca some da tela, e sobra sempre um pedaço dela para puxar. */
    fun keep(b: Area, a: Area): Area {
        val w = b.w.coerceIn(min(MIN_W, a.w), a.w); val h = b.h.coerceIn(min(MIN_H, a.h), a.h)
        val grip = min(110f, w)
        return Area(b.x.coerceIn(a.x - w + grip, max(a.x - w + grip, a.right - grip)), b.y.coerceIn(a.y, max(a.y, a.bottom - BAR)), w, h)
    }

    /** A janela inteira dentro da mesa. */
    fun inside(b: Area, a: Area): Area {
        val w = b.w.coerceAtMost(a.w); val h = b.h.coerceAtMost(a.h)
        // Com a janela do tamanho da mesa, a conta pode sobrar um fio para menos.
        return Area(b.x.coerceIn(a.x, max(a.x, a.right - w)), b.y.coerceIn(a.y, max(a.y, a.bottom - h)), w, h)
    }

    /**
     * Muda o tamanho puxando uma borda ou um canto. O lado oposto fica parado. Com uma proporção escolhida, a outra medida
     * acompanha; ela vale para o conteúdo, sem contar a barra.
     */
    fun resize(b: Area, edge: Int, dx: Float, dy: Float, a: Area, shape: Shape = Shape.ANY, bar: Float = BAR): Area {
        var l = b.x; var t = b.y; var r = b.right; var o = b.bottom
        if (edge and L != 0) l = (l + dx).coerceIn(a.x, max(a.x, r - MIN_W))
        if (edge and R != 0) r = (r + dx).coerceIn(min(a.right, l + MIN_W), a.right)
        if (edge and T != 0) t = (t + dy).coerceIn(a.y, max(a.y, o - MIN_H))
        if (edge and B != 0) o = (o + dy).coerceIn(min(a.bottom, t + MIN_H), a.bottom)
        if (shape == Shape.ANY) return Area(l, t, r - l, o - t)
        val sides = edge and (L or R) != 0
        var w = r - l; var h = o - t
        if (sides && (edge and (T or B) == 0 || w / shape.ratio + bar >= h)) h = w / shape.ratio + bar else w = (h - bar) * shape.ratio
        // Se não couber, encolhe até caber, na mesma proporção.
        val roomW = if (edge and L != 0) r - a.x else a.right - l
        val roomH = if (edge and T != 0) o - a.y else a.bottom - t
        if (h > roomH) { h = roomH; w = (h - bar) * shape.ratio }
        if (w > roomW) { w = roomW; h = w / shape.ratio + bar }
        return Area(if (edge and L != 0) r - w else l, if (edge and T != 0) o - h else t, w, h)
    }

    /** A maior janela desta proporção com a mesma área de antes, no mesmo centro e dentro da mesa. */
    fun shaped(b: Area, shape: Shape, a: Area, bar: Float = BAR): Area {
        if (shape == Shape.ANY) return b
        val area = b.w * (b.h - bar).coerceAtLeast(1f)
        var w = sqrt(area * shape.ratio).coerceAtLeast(MIN_W); var h = w / shape.ratio + bar
        if (h < MIN_H) { h = MIN_H; w = (h - bar) * shape.ratio }
        if (h > a.h) { h = a.h; w = (h - bar) * shape.ratio }
        if (w > a.w) { w = a.w; h = w / shape.ratio + bar }
        return inside(Area(b.cx - w / 2, b.cy - h / 2, w, h), a)
    }

    /** Onde abrir a próxima janela: no meio, e cada uma um degrau abaixo da anterior, para nenhuma cobrir a barra da outra. */
    fun next(w: Float, h: Float, a: Area, taken: List<Area>): Area {
        val ww = w.coerceAtMost(a.w * 0.94f); val hh = h.coerceAtMost(a.h * 0.94f)
        val first = Area(a.x + (a.w - ww) / 2, a.y + (a.h - hh) * 0.4f, ww, hh)
        val step = 30f
        for (i in 0..14) {
            val k = (i % 8) * step - (i / 8) * step * 4
            val b = inside(Area(first.x + k, first.y + k, ww, hh), a)
            if (taken.none { abs(it.x - b.x) < 12 && abs(it.y - b.y) < 12 }) return b
        }
        return first
    }

    /** Divide a mesa entre as janelas, sem sobra e sem sobreposição. */
    fun tile(n: Int, a: Area, gap: Float = GAP): List<Area> {
        if (n <= 0) return emptyList()
        if (n == 1) return listOf(a)
        if (n == 3) return listOf(zone(Zone.LEFT, a, gap), zone(Zone.TOP_RIGHT, a, gap), zone(Zone.BOTTOM_RIGHT, a, gap))
        val cols = if (n == 2) 2 else ceil(sqrt(n * a.w / a.h / 1.5)).toInt().coerceIn(2, 4)
        val rows = ceil(n / cols.toFloat()).toInt()
        val h = (a.h - gap * (rows - 1)) / rows
        return (0 until n).map { i ->
            val row = i / cols
            // A última fileira, quando tem menos janelas, reparte a largura entre elas.
            val here = if (row == rows - 1) n - row * cols else cols
            val w = (a.w - gap * (here - 1)) / here
            Area(a.x + (i % cols) * (w + gap), a.y + row * (h + gap), w, h)
        }
    }

    /** Todas as janelas em miniatura, lado a lado, do maior tamanho em que cabem. [head] é a folga para o nome de cada uma. */
    fun overview(all: List<Area>, a: Area, gap: Float = 26f, head: Float = 30f): List<Area> {
        if (all.isEmpty()) return emptyList()
        var best = 0f; var cols = 1
        for (c in 1..all.size) {
            val rows = ceil(all.size / c.toFloat()).toInt()
            val cw = (a.w - gap * (c - 1)) / c; val ch = (a.h - gap * (rows - 1)) / rows - head
            val s = all.minOf { min(cw / it.w, ch / it.h) }
            if (s > best) { best = s; cols = c }
        }
        val rows = ceil(all.size / cols.toFloat()).toInt()
        val cw = (a.w - gap * (cols - 1)) / cols; val ch = (a.h - gap * (rows - 1)) / rows - head
        return all.mapIndexed { i, b ->
            val row = i / cols; val here = if (row == rows - 1) all.size - row * cols else cols
            val left = a.x + (a.w - here * cw - (here - 1) * gap) / 2
            val s = min(min(cw / b.w, ch / b.h), 0.8f)
            val w = b.w * s; val h = b.h * s
            Area(left + (i % cols) * (cw + gap) + (cw - w) / 2, a.y + row * (ch + head + gap) + head + (ch - h) / 2, w, h)
        }
    }

    /** Leva as janelas de uma mesa para outra de tamanho diferente, quando a pessoa muda o tamanho da interface. */
    fun move(b: Area, from: Area, to: Area): Area {
        if (from.w <= 0 || from.h <= 0) return keep(b, to)
        val kx = to.w / from.w; val ky = to.h / from.h
        return keep(Area(to.x + (b.x - from.x) * kx, to.y + (b.y - from.y) * ky, b.w * kx, b.h * ky), to)
    }
}

/** Quantas janelas e quantas páginas vivas esta TV aguenta, pela memória que ela tem. */
data class Limits(val windows: Int, val pages: Int) {
    companion object {
        fun of(totalMb: Int) = when {
            totalMb < 1_600 -> Limits(4, 1)
            totalMb < 2_600 -> Limits(6, 2)
            totalMb < 3_600 -> Limits(8, 4)
            else -> Limits(12, 6)
        }
    }
}
