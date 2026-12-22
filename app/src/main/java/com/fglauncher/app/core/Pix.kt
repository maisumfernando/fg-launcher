package com.fglauncher.app.core

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** O apoio ao canal: a chave Pix e o "copia e cola" no formato BR Code do Banco Central. */
object Pix {
    const val KEY = "fjgs@outlook.com"
    private const val NAME = "Fernando Godinho"
    private const val CITY = "BRASIL"

    /** [cents] nulo deixa o valor em aberto, para a pessoa escolher no aplicativo do banco. */
    fun payload(cents: Int? = null): String {
        val account = field("00", "br.gov.bcb.pix") + field("01", KEY)
        val body = buildString {
            append(field("00", "01"))
            append(field("26", account))
            append(field("52", "0000"))
            append(field("53", "986"))
            if (cents != null) append(field("54", "%d.%02d".format(java.util.Locale.US, cents / 100, cents % 100)))
            append(field("58", "BR"))
            append(field("59", NAME))
            append(field("60", CITY))
            append(field("62", field("05", "***")))
            append("6304")
        }
        return body + "%04X".format(crc16(body))
    }

    private fun field(id: String, value: String) = id + "%02d".format(value.length) + value

    /** CRC-16/CCITT-FALSE, exigido pelo padrão EMV. */
    fun crc16(text: String): Int {
        var crc = 0xFFFF
        for (b in text.toByteArray(Charsets.UTF_8)) {
            crc = crc xor ((b.toInt() and 0xFF) shl 8)
            repeat(8) { crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1 }
            crc = crc and 0xFFFF
        }
        return crc
    }
}

/** Matriz de um código QR, sem margem: quem desenha cuida da área de silêncio. */
class QrMatrix(text: String) {
    private val bits = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.CHARACTER_SET to "UTF-8"))
    val size: Int get() = bits.width
    operator fun get(x: Int, y: Int): Boolean = bits.get(x, y)
}
