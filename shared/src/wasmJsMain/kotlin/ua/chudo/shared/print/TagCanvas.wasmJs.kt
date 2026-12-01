package ua.chudo.shared.print

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Data
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PathEffect
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Typeface

/** Веб: цінник малює Skia (та сама графіка, що під Compose), чорне по прозорому A8 — для друку через AirPrint. */
actual fun newTagCanvas(width: Int, height: Int, fonts: Map<TagFont, ByteArray>): TagCanvas? = SkiaTagCanvas(width, height, fonts)

private class SkiaTagCanvas(override val width: Int, override val height: Int, fontBytes: Map<TagFont, ByteArray>) : TagCanvas {
    // Не `apply`: усередині нього width/height — поля самого Bitmap (0×0), а не розмір цінника.
    private val bitmap = Bitmap().also { it.allocPixels(ImageInfo.makeA8(width, height)) }
    private val canvas = Canvas(bitmap)
    private val typefaces: Map<TagFont, Typeface?> = fontBytes.mapValues { (_, bytes) ->
        FontMgr.default.makeFromData(Data.makeFromBytes(bytes))
    }
    private val fonts = HashMap<Pair<TagFont, Float>, Font>()
    private val ink = Paint().apply { color = 0xFF000000.toInt(); mode = PaintMode.FILL; isAntiAlias = true }
    private val sharp = Paint().apply { color = 0xFF000000.toInt(); mode = PaintMode.FILL; isAntiAlias = false }

    private fun font(f: TagFont, size: Float): Font = fonts.getOrPut(f to size) { Font(typefaces[f], size) }

    override fun rect(l: Float, t: Float, r: Float, b: Float, antiAlias: Boolean) {
        canvas.drawRect(Rect.makeLTRB(l, t, r, b), if (antiAlias) ink else sharp)
    }

    override fun dashedFrame(w: Float, h: Float, stroke: Float, dash: Float) {
        val p = Paint().apply {
            color = 0xFF000000.toInt(); mode = PaintMode.STROKE; strokeWidth = stroke; isAntiAlias = true
            pathEffect = PathEffect.makeDash(floatArrayOf(dash, dash), 0f)
        }
        canvas.drawRect(Rect.makeLTRB(stroke / 2, stroke / 2, w - stroke / 2, h - stroke / 2), p)
    }

    override fun text(s: String, x: Float, baseline: Float, font: TagFont, size: Float, letterSpacingEm: Float) {
        val f = font(font, size)
        if (letterSpacingEm == 0f) { canvas.drawString(s, x, baseline, f, ink); return }
        // Міжлітерний інтервал, як letterSpacing на Android: після кожної літери.
        var cx = x
        s.forEach { ch ->
            val one = ch.toString()
            canvas.drawString(one, cx, baseline, f, ink)
            cx += f.measureTextWidth(one) + letterSpacingEm * size
        }
    }

    override fun measure(s: String, font: TagFont, size: Float, letterSpacingEm: Float): Float {
        val f = font(font, size)
        if (letterSpacingEm == 0f) return f.measureTextWidth(s)
        return s.sumOf { f.measureTextWidth(it.toString()).toDouble() }.toFloat() + s.length * letterSpacingEm * size
    }

    override fun metrics(font: TagFont, size: Float): TagMetrics = font(font, size).metrics.let { TagMetrics(it.ascent, it.descent) }

    override fun save() { canvas.save() }
    override fun restore() { canvas.restore() }
    override fun translate(dx: Float, dy: Float) { canvas.translate(dx, dy) }
    override fun rotate(degrees: Float, px: Float, py: Float) {
        canvas.translate(px, py); canvas.rotate(degrees); canvas.translate(-px, -py)
    }

    override fun toMono(): MonoImage {
        val a = bitmap.readPixels(bitmap.imageInfo, width, 0, 0) ?: ByteArray(width * height)
        return MonoImage.of(width, height) { x, y -> (a[y * width + x].toInt() and 0xFF) >= 128 }
    }
}
