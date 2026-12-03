package ua.chudo.shared.print

import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Браузер не відкриває TCP 9100 — друкуємо через системне вікно (AirPrint на iPhone). */
actual suspend fun sendToPrinter(ip: String, port: Int, bytes: ByteArray): Unit =
    throw PrintException("У браузері друк іде через вікно друку iPhone (AirPrint)")

actual val printsViaSystemDialog: Boolean = true

/** Аркуш у PNG (відтінки сірого, 300 dpi): чорне — 0, біле — 255. */
fun monoToPng(img: MonoImage): ByteArray {
    val w = img.width
    val h = img.height
    val px = ByteArray(w * h) { i -> if (img.isBlack(i % w, i / w)) 0 else -1 }
    val info = ImageInfo(w, h, ColorType.GRAY_8, ColorAlphaType.OPAQUE)
    val image = Image.makeRaster(info, px, w)
    return requireNotNull(image.encodeToData(EncodedImageFormat.PNG)) { "Не вдалося підготувати аркуш" }.bytes
}

@OptIn(ExperimentalEncodingApi::class)
actual suspend fun prepareSystemPrint(pages: List<MonoImage>) {
    jsPreparePrint(pages.joinToString(",") { Base64.encode(monoToPng(it)) })
}

actual fun openSystemPrint() = jsOpenPrint()

/**
 * Аркуші — у прихований блок сторінки; у режимі друку видно лише їх (A4, без полів браузера).
 * Так друк з Safari на iPhone працює надійніше, ніж з iframe.
 */
@JsName("cw_jsPreparePrint")
private external fun jsPreparePrint(joined: String)

@JsName("cw_jsOpenPrint")
private external fun jsOpenPrint()
