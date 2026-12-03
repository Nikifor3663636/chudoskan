package ua.chudo.shared.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ImageInfo
import ua.chudo.shared.print.MonoImage

actual fun monoBitmap(img: MonoImage): ImageBitmap? {
    val info = ImageInfo.makeN32(img.width, img.height, ColorAlphaType.PREMUL)
    val bitmap = Bitmap()
    if (!bitmap.allocPixels(info) || !bitmap.installPixels(info, monoPixels(img), img.width * 4)) return null
    return bitmap.asComposeImageBitmap()
}
