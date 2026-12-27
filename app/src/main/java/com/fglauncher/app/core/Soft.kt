package com.fglauncher.app.core

import android.graphics.Bitmap

/**
 * Lê os pontos de uma imagem, mesmo da que mora na placa de vídeo. A cópia que isso pede pode ter o tamanho da tela inteira, oito megabytes, e é
 * devolvida na hora: à espera da limpeza do Android, várias se juntavam na abertura.
 */
inline fun <T> Bitmap.soft(use: (Bitmap) -> T): T {
    val plain = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this
    try { return use(plain) } finally { if (plain !== this) plain.recycle() }
}
