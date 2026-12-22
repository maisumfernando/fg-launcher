package com.fglauncher.app.theme

import kotlin.math.PI
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Cores em OKLCH: luminosidade, intensidade e matiz com o mesmo peso que o olho dá a elas. É o que permite montar
 * trinta aparências (quinze temas, claro e escuro) com o mesmo contraste entre texto e fundo.
 */
object Oklch {
    /** Devolve 0xAARRGGBB opaco. Se a cor não existir na tela, reduz a intensidade até caber, sem mudar o matiz. */
    fun argb(l: Double, c: Double, h: Double): Int {
        var low = 0.0
        var high = c
        var rgb = linear(l, c, h)
        if (!inGamut(rgb)) {
            repeat(18) {
                val mid = (low + high) / 2
                if (inGamut(linear(l, mid, h))) low = mid else high = mid
            }
            rgb = linear(l, low, h)
        }
        return pack(rgb)
    }

    private fun linear(l: Double, c: Double, h: Double): DoubleArray {
        val a = c * cos(h * PI / 180)
        val b = c * sin(h * PI / 180)
        val lms1 = (l + 0.3963377774 * a + 0.2158037573 * b).pow(3)
        val lms2 = (l - 0.1055613458 * a - 0.0638541728 * b).pow(3)
        val lms3 = (l - 0.0894841775 * a - 1.2914855480 * b).pow(3)
        return doubleArrayOf(
            4.0767416621 * lms1 - 3.3077115913 * lms2 + 0.2309699292 * lms3,
            -1.2684380046 * lms1 + 2.6097574011 * lms2 - 0.3413193965 * lms3,
            -0.0041960863 * lms1 - 0.7034186147 * lms2 + 1.7076147010 * lms3,
        )
    }

    private fun inGamut(rgb: DoubleArray) = rgb.all { it >= -0.0005 && it <= 1.0005 }

    private fun pack(rgb: DoubleArray): Int {
        fun channel(v: Double): Int {
            val x = v.coerceIn(0.0, 1.0)
            val s = if (x <= 0.0031308) 12.92 * x else 1.055 * x.pow(1 / 2.4) - 0.055
            return (s * 255 + 0.5).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (channel(rgb[0]) shl 16) or (channel(rgb[1]) shl 8) or channel(rgb[2])
    }

    /** Matiz e intensidade de uma cor existente, para puxar o tom da capa de um aplicativo. */
    fun of(argb: Int): Triple<Double, Double, Double> {
        fun lin(v: Int): Double { val s = v / 255.0; return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4) }
        val r = lin(argb shr 16 and 255); val g = lin(argb shr 8 and 255); val b = lin(argb and 255)
        val l1 = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val l2 = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val l3 = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        val l = 0.2104542553 * l1 + 0.7936177850 * l2 - 0.0040720468 * l3
        val a = 1.9779984951 * l1 - 2.4285922050 * l2 + 0.4505937099 * l3
        val bb = 0.0259040371 * l1 + 0.7827717662 * l2 - 0.8086757660 * l3
        return Triple(l, kotlin.math.hypot(a, bb), (kotlin.math.atan2(bb, a) * 180 / PI + 360) % 360)
    }

    fun luminance(argb: Int): Double {
        fun lin(v: Int): Double { val s = v / 255.0; return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * lin(argb shr 16 and 255) + 0.7152 * lin(argb shr 8 and 255) + 0.0722 * lin(argb and 255)
    }

    /** Contraste segundo a WCAG, de 1 a 21. */
    fun contrast(a: Int, b: Int): Double {
        val x = luminance(a); val y = luminance(b)
        return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }
}
