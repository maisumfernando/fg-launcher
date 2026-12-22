package com.fglauncher.app.cine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin

/**
 * Reconhece a microfonia: o microfone do celular capta a caixa da TV, o som volta, e um tom só cresce até virar apito. Numa voz
 * ou numa música, a força se espalha por muitos tons; no apito, quase toda ela fica num, parado no mesmo lugar.
 */
class Howl(private val rate: Int = 48_000) {
    private val re = FloatArray(N)
    private val im = FloatArray(N)
    private var filled = 0
    private var last = -1
    private var streak = 0

    /** @param stereo som intercalado, esquerda e direita. @return verdadeiro quando já é apito. */
    fun hears(stereo: ShortArray, count: Int = stereo.size): Boolean {
        var i = 0
        while (i + 1 < count) {
            re[filled] = (stereo[i] + stereo[i + 1]) / 65_536f
            i += 2
            if (++filled == N) { filled = 0; if (judge()) return true }
        }
        return false
    }

    fun forget() { filled = 0; streak = 0; last = -1 }

    private fun judge(): Boolean {
        var energy = 0f
        for (k in 0 until N) { energy += re[k] * re[k]; re[k] *= window[k]; im[k] = 0f }
        val level = 10 * log10(energy / N + 1e-12f)
        if (level < QUIET_DB) { streak = 0; return false }
        fft()
        var total = 0f; var top = 0f; var at = 0
        for (k in 2 until N / 2) { val p = re[k] * re[k] + im[k] * im[k]; total += p; if (p > top) { top = p; at = k } }
        // A janela espalha um tom puro por três faixas vizinhas: contam as três.
        var peak = 0f
        for (k in maxOf(2, at - 1)..minOf(N / 2 - 1, at + 1)) peak += re[k] * re[k] + im[k] * im[k]
        val hz = at * rate.toFloat() / N
        val alone = peak > total * ALONE && hz in 250f..9_000f
        streak = if (alone && (last < 0 || kotlin.math.abs(at - last) <= 1)) streak + 1 else if (alone) 1 else 0
        last = if (alone) at else -1
        return streak >= STREAK
    }

    private fun fft() {
        var j = 0
        for (i in 1 until N) {
            var bit = N shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j or bit
            if (i < j) { val r = re[i]; re[i] = re[j]; re[j] = r }
        }
        var size = 2
        while (size <= N) {
            val step = N / size
            for (from in 0 until N step size) for (k in 0 until size / 2) {
                val c = cosine[k * step]; val s = -sine[k * step]
                val a = from + k; val b = a + size / 2
                val r = re[b] * c - im[b] * s; val m = re[b] * s + im[b] * c
                re[b] = re[a] - r; im[b] = im[a] - m; re[a] += r; im[a] += m
            }
            size *= 2
        }
    }

    private companion object {
        const val N = 1_024
        const val QUIET_DB = -34f
        const val ALONE = 0.86f
        /** Uns quatro décimos de segundo no mesmo tom. */
        const val STREAK = 18
        val window = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / N)).toFloat() }
        val cosine = FloatArray(N / 2) { cos(2 * PI * it / N).toFloat() }
        val sine = FloatArray(N / 2) { sin(2 * PI * it / N).toFloat() }
    }
}
