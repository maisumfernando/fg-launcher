package com.fglauncher.app.slides.office

/** As letras que vão dentro de um .pptx chegam numa embalagem antiga da Microsoft. Aqui sai a letra de dentro dela, quando não está comprimida. */
object Eot {
    fun open(b: ByteArray): ByteArray? {
        fun u32(i: Int) = (b[i].toInt() and 255) or (b[i + 1].toInt() and 255 shl 8) or (b[i + 2].toInt() and 255 shl 16) or (b[i + 3].toInt() and 255 shl 24)
        if (b.size < 100) return null
        if (font(b, 0)) return b
        val whole = u32(0); val size = u32(4); val flags = u32(12)
        if (whole != b.size || size !in 100..whole || flags and 4 != 0) return null
        val out = b.copyOfRange(whole - size, whole)
        if (flags and 0x10000000 != 0) for (i in out.indices) out[i] = (out[i].toInt() xor 0x50).toByte()
        return out.takeIf { font(it, 0) }
    }
    private fun font(b: ByteArray, i: Int) = b[i].toInt() == 0 && b[i + 1].toInt() == 1 && b[i + 2].toInt() == 0 || String(b, i, 4, Charsets.ISO_8859_1).let { it == "OTTO" || it == "true" }
}
