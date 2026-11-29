package ua.chudo.shared.ui

import androidx.compose.ui.graphics.ImageBitmap
import ua.chudo.shared.print.MonoImage

/** Цінник у 1 біт → картинка для екрана: чорне непрозоре, решта прозоре (папір — фон під картинкою). */
expect fun monoBitmap(img: MonoImage): ImageBitmap?

/** Пікселі RGBA/BGRA: чорні — 0,0,0,255; білі — прозорі. Порядок каналів не важливий. */
internal fun monoPixels(img: MonoImage): ByteArray {
    val out = ByteArray(img.width * img.height * 4)
    for (y in 0 until img.height) for (x in 0 until img.width) {
        if (img.isBlack(x, y)) out[(y * img.width + x) * 4 + 3] = 0xFF.toByte()
    }
    return out
}
