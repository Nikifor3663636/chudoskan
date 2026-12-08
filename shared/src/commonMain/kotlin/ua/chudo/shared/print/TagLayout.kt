package ua.chudo.shared.print

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Шрифти цінників — ті самі, що на Android. */
enum class TagFont { GOLOS_500, GOLOS_600, MONT_700, MONT_800, DIGITS }

/** Метрики шрифту, як Paint.FontMetrics на Android (ascent від'ємний). */
data class TagMetrics(val ascent: Float, val descent: Float)

/**
 * Мінімум операцій малювання, якими користується верстка цінника (як android.graphics.Canvas).
 * Чорне по прозорому; штрихкод — без згладжування.
 */
interface TagCanvas {
    val width: Int
    val height: Int
    fun rect(l: Float, t: Float, r: Float, b: Float, antiAlias: Boolean = true)
    fun dashedFrame(w: Float, h: Float, stroke: Float, dash: Float)
    fun text(s: String, x: Float, baseline: Float, font: TagFont, size: Float, letterSpacingEm: Float = 0f)
    fun measure(s: String, font: TagFont, size: Float, letterSpacingEm: Float = 0f): Float
    fun metrics(font: TagFont, size: Float): TagMetrics
    fun save()
    fun restore()
    fun translate(dx: Float, dy: Float)
    fun rotate(degrees: Float, px: Float, py: Float)
    /** 1-бітна картинка: точка чорна, якщо покриття ≥ 50 %. */
    fun toMono(): MonoImage
}

/** Формати цінників, як на Android ([LabelFormat]); 1 мм макету = 8 px. */
enum class LabelFormat(val wPx: Int, val hPx: Int, val promo: Boolean) {
    Label40x24(320, 192, false),
    Tag68x38(544, 304, false), Tag68x38Promo(544, 304, true),
    TagBig(1184, 840, false), TagBigPromo(1184, 840, true),
    TagBig140(1120, 800, false), TagBig140Promo(1120, 800, true),
    ;

    companion object {
        fun of(t: Template, promo: Boolean): LabelFormat = when (t) {
            Template.LABEL_40x24 -> Label40x24
            Template.TAG_68x38 -> if (promo) Tag68x38Promo else Tag68x38
            Template.BIG -> if (promo) TagBigPromo else TagBig
            Template.BIG_140x100 -> if (promo) TagBig140Promo else TagBig140
        }
    }
}

/**
 * Верстка цінників — перенесена з Android `LabelRenderer` без змін розмірів, щоб цінник з iPhone
 * був такий самий, як з Android. Малює через [TagCanvas].
 */
object TagLayout {
    const val DESIGN_DPI = 203.2f
    const val SHEET_DPI = 300f

    fun moduleFor(dpi: Float): Int = when {
        dpi >= 290f -> 3
        dpi >= 190f -> 2
        else -> max(1, (dpi / 100f).roundToInt())
    }

    fun sizeDots(f: LabelFormat, dpi: Float): Pair<Int, Int> {
        val s = dpi / DESIGN_DPI
        return (f.wPx * s).roundToInt() to (f.hPx * s).roundToInt()
    }

    /** Розмір аркуша A4 у точках. */
    fun pageDots(l: SheetLayout, dpi: Float): Pair<Int, Int> =
        (l.pageWmm * dpi / 25.4f).roundToInt() to (l.pageHmm * dpi / 25.4f).roundToInt()

    /** Лівий верхній кут клітинки — цілі точки, щоб модулі штрихкоду не дробились. */
    fun cellOrigin(l: SheetLayout, index: Int, dpi: Float): Pair<Int, Int> {
        val cell = l.cell(index)
        val x = (l.marginXmm + cell.col * l.cellWmm) * dpi / 25.4f
        val y = (l.marginYmm + cell.row * l.cellHmm) * dpi / 25.4f
        return x.roundToInt() to y.roundToInt()
    }

    /** Аркуш A4: клітинки за сіткою шаблону. */
    fun page(c: TagCanvas, cells: List<LabelItem>, l: SheetLayout, f: LabelFormat, dpi: Float) {
        cells.forEachIndexed { i, item ->
            val (x, y) = cellOrigin(l, i, dpi)
            c.save(); c.translate(x.toFloat(), y.toFloat())
            draw(c, item, f, dpi)
            c.restore()
        }
    }

    fun draw(c: TagCanvas, item: LabelItem, f: LabelFormat, dpi: Float) {
        val k = Scale(dpi / DESIGN_DPI, moduleFor(dpi))
        when (f) {
            LabelFormat.Label40x24 -> label40x24(c, item, k)
            LabelFormat.Tag68x38, LabelFormat.Tag68x38Promo -> tag68x38(c, item, k, f.promo)
            else -> tagBig(c, item, k, f)
        }
    }

    private class Scale(val s: Float, val module: Int) {
        fun d(px: Float) = px * s
        fun i(px: Float) = (px * s).roundToInt()
    }

    /**
     * Ліва межа штрихів етикетки 40×24: символ разом з першою цифрою (~13 px макету ліворуч від штрихів) — по центру.
     */
    /** Модуль штрихкоду етикетки 40×24: найбільший цілий, з яким уміщаються тихі зони (Godex 203 dpi — 2, 300 dpi — 4). */
    internal fun labelModule(s: Float): Int = max(1, (320f * s / (Ean13.MODULES + LABEL_QUIET_LEFT + LABEL_QUIET_RIGHT)).toInt())

    /** Тихі зони EAN-13 за стандартом (у модулях): без них каса не читає штрихкод, що впритул до краю етикетки. */
    internal const val LABEL_QUIET_LEFT = 11
    internal const val LABEL_QUIET_RIGHT = 7

    internal fun labelBarsX(w: Float, module: Int, s: Float): Int = ((w - Ean13.MODULES * module + 13f * s) / 2).roundToInt()

    /** Верх рамки вертикального штрихкоду довжиною [len] — по центру висоти цінника [h]. */
    internal fun centeredTop(h: Float, len: Int): Int = ((h - len) / 2).roundToInt()

    /**
     * Середина етикетки 40×24, як «Принтер етикеток» у 1С: ліва колонка — бренд і «арт.…»,
     * права — «ТМ бренд, назва» до 3 рядків. [fitsRight] — чи влазить рядок у праву колонку.
     */
    internal fun labelColumns(item: LabelItem, fitsRight: (String) -> Boolean): Pair<List<String>, List<String>> {
        val left = labelLeft(item)
        val title = item.title().trim()
        return left to if (title.isEmpty()) emptyList() else wrap(title, LABEL_LINES, fitsRight)
    }

    /** Ліва колонка: перший рядок — бренд, другий — «арт.…». Без окремого бренду — з назви 1С «ТМ #Sbabam, …». */
    internal fun labelLeft(item: LabelItem): List<String> {
        val brand = item.brand.trim().ifEmpty { brandFromName(item.name) }
        val article = item.article.trim()
        if (article.isNotEmpty()) return listOf(brand, "арт.$article")
        return listOfNotNull(brand.takeIf { it.isNotEmpty() })
    }

    /** «ТМ #Sbabam, Колекційна фігурка…» → «#Sbabam»; інакше порожньо. */
    internal fun brandFromName(name: String): String =
        Regex("""^\s*ТМ\s+([^,]{1,40}),""").find(name)?.groupValues?.get(1)?.trim().orEmpty()

    /** Макет 40×24 (px, 8 на мм): колонки тексту й ціна — як у 1С. */
    internal const val LABEL_LINES = 3
    internal const val LABEL_LEFT_X = 12f
    internal const val LABEL_LEFT_W = 96f
    internal const val LABEL_RIGHT_X = 112f
    internal const val LABEL_RIGHT_W = 196f

    private fun label40x24(c: TagCanvas, item: LabelItem, scale: Scale) {
        // Штрихкод по центру з тихими зонами за стандартом: модуль 2 точки на Godex 203 dpi (3 — впритул до краю, каса не читала).
        val k = Scale(scale.s, labelModule(scale.s))
        val w = k.d(320f)
        Ean13.normalize(item.barcode)?.let { code -> labelEan(c, code, k, barsX = labelBarsX(w, k.module, k.s), top = k.i(15f), barH = k.i(62f)) }
        // Середина: бренд і артикул ліворуч, «ТМ бренд, назва» праворуч, рядки через 16 px, від одного верху.
        val small = k.d(14f)
        val line = k.d(16f)
        val top = k.d(99f)
        val leftW = k.d(LABEL_LEFT_W)
        // Немає ні бренду, ні артикула — назва на всю ширину від лівого краю.
        val alone = labelLeft(item).isEmpty()
        val rightX = if (alone) k.d(LABEL_LEFT_X) else k.d(LABEL_RIGHT_X)
        val rightW = if (alone) w - k.d(LABEL_LEFT_X + 8f) else k.d(LABEL_RIGHT_W)
        val (left, right) = labelColumns(item) { c.measure(it, TagFont.GOLOS_500, small) <= rightW }
        left.forEachIndexed { i, raw ->
            c.text(fit(c, raw, TagFont.GOLOS_500, small, leftW), k.d(LABEL_LEFT_X), baseline(c, TagFont.GOLOS_500, small, top + i * line, line), TagFont.GOLOS_500, small)
        }
        right.forEachIndexed { i, raw ->
            c.text(fit(c, raw, TagFont.GOLOS_500, small, rightW), rightX, baseline(c, TagFont.GOLOS_500, small, top + i * line, line), TagFont.GOLOS_500, small)
        }
        // Низ: «145,00» жирним і «грн» — по центру, спільна базова лінія.
        val v = item.price ?: return
        val s = PriceFormat.label(v)
        val ps = k.d(26f)
        val us = k.d(22f)
        val gap = k.d(14f)
        val total = c.measure(s, TagFont.MONT_700, ps) + gap + c.measure("грн", TagFont.GOLOS_500, us)
        val x = (w - total) / 2
        val base = k.d(178f)
        c.text(s, x, base, TagFont.MONT_700, ps)
        c.text("грн", x + c.measure(s, TagFont.MONT_700, ps) + gap, base, TagFont.GOLOS_500, us)
    }

    private fun labelEan(c: TagCanvas, code: String, k: Scale, barsX: Int, top: Int, barH: Int) {
        val m = k.module
        val guardExtra = k.i(5f)
        val x0 = barsX - Ean13.QUIET * m
        for (r in Ean13.bars(code, m)) {
            val index = r.first / m - Ean13.QUIET
            val guard = index < 3 || index in 45..49 || index >= 92
            c.rect((x0 + r.first).toFloat(), top.toFloat(), (x0 + r.last + 1).toFloat(), (top + barH + if (guard) guardExtra else 0).toFloat(), antiAlias = false)
        }
        val ds = k.d(13f)
        val base = top + barH + k.d(13f)
        centered(c, code.substring(0, 1), barsX - k.d(9f), base, TagFont.GOLOS_500, ds)
        for (j in 1..12) {
            val module = if (j <= 6) 3 + (j - 1) * 7 else 50 + (j - 7) * 7
            centered(c, code.substring(j, j + 1), barsX + (module + 3.5f) * m, base, TagFont.GOLOS_500, ds)
        }
    }

    private fun tag68x38(c: TagCanvas, item: LabelItem, k: Scale, promo: Boolean) {
        val w = k.d(544f)
        val h = k.d(304f)
        val b = k.d(2f)
        c.dashedFrame(w, h, k.d(2f), k.d(6f))
        val nameSize = k.d(25f)
        block(
            c, item.title(), TagFont.GOLOS_500, nameSize, b + k.d(10f), b + k.d(10f),
            k.d(460f), nameSize * 1.18f, 3,
        )
        val bw = 48f
        val barX = (w - b - k.d(10f + bw)).roundToInt()
        val barcodeLeft = ean13Box(c, item.barcode, k, barX, centeredTop(h, k.i(196f)), k.i(bw), k.i(196f), vertical = true)
        footer(c, item, k, w, h, b, left = 10f, right = 10f, bottom = 14f, leftSize = 15f, rightSize = 12f)
        val priceLeft = b + k.d(12f)
        val priceBottom = h - b - k.d(39f)
        if (promo) oldPrice(c, item, b + k.d(49f), b + k.d(101f), TagFont.MONT_700, k.d(63f), 0f, k.d(-44f), k.d(38f), k.d(31f), k.d(2.5f), -12f, cross = true)
        price(
            c, item, priceLeft, priceBottom, maxRight = (barcodeLeft ?: (w - b - k.d(14f)).roundToInt()) - k.d(8f),
            wholeSize = k.d(118f), wholeLh = 0.9f, spacingPx = k.d(-4f), kopSize = k.d(42f),
            unitSize = k.d(40f), gap = k.d(7f), padTop = k.d(5f), alignRight = promo && item.canPromo,
        )
    }

    private fun tagBig(c: TagCanvas, item: LabelItem, k: Scale, f: LabelFormat) {
        val promo = f.promo
        val w = k.d(f.wPx.toFloat())
        val h = k.d(f.hPx.toFloat())
        val vy = f.hPx / 840f
        val b = k.d(2f)
        c.dashedFrame(w, h, k.d(2f), k.d(6f))
        val nameSize = k.d(44f)
        block(c, item.title(), TagFont.GOLOS_500, nameSize, b + k.d(40f), b + k.d(28f), w - k.d(1184f - 1010f), nameSize * 1.25f, 3)
        ean13Box(c, item.barcode, k, (w - b - k.d(40f + 72f)).roundToInt(), centeredTop(h, k.i(236f)), k.i(72f), k.i(236f), vertical = true)
        footer(c, item, k, w, h, b, left = 44f, right = 40f, bottom = 26f, leftSize = 24f, rightSize = 22f)
        if (promo) oldPrice(c, item, b + k.d(40f), b + k.d(270f * vy), TagFont.MONT_700, k.d(132f), -3f / 132f, k.d(-14f), k.d(30f), k.d(62f), k.d(6f), -11f)
        price(
            c, item, b + k.d(34f), h - b - k.d(84f), maxRight = w - b - k.d(40f),
            wholeSize = k.d(if (promo) 250f else 270f), wholeLh = 0.86f, spacingPx = k.d(-8f),
            kopSize = k.d(if (promo) 96f else 100f), unitSize = k.d(if (promo) 88f else 92f), gap = k.d(14f), padTop = k.d(6f),
        )
    }

    private fun footer(c: TagCanvas, item: LabelItem, k: Scale, w: Float, h: Float, b: Float, left: Float, right: Float, bottom: Float, leftSize: Float, rightSize: Float) {
        val ls = k.d(leftSize)
        val rs = k.d(rightSize)
        val caption = "Ціна за одиницю товару"
        val rightX = w - b - k.d(right) - c.measure(caption, TagFont.GOLOS_500, rs)
        c.text(caption, rightX, h - b - k.d(bottom) - c.metrics(TagFont.GOLOS_500, rs).descent, TagFont.GOLOS_500, rs)
        val codes = listOf(item.code, item.article).filter { it.isNotEmpty() }.joinToString(", ")
        if (codes.isNotEmpty()) {
            val x = b + k.d(left)
            c.text(fit(c, codes, TagFont.GOLOS_500, ls, rightX - x - k.d(12f)), x, h - b - k.d(bottom) - c.metrics(TagFont.GOLOS_500, ls).descent, TagFont.GOLOS_500, ls)
        }
    }

    private fun price(
        c: TagCanvas, item: LabelItem, left: Float, bottom: Float, maxRight: Float,
        wholeSize: Float, wholeLh: Float, spacingPx: Float, kopSize: Float, unitSize: Float, gap: Float, padTop: Float, alignRight: Boolean = false,
    ) {
        val v = item.price ?: return
        val (whole, kop) = PriceFormat.tag(v)
        val spacing = spacingPx / wholeSize
        fun measure(scale: Float): Float {
            val col = max(c.measure(kop, TagFont.MONT_800, kopSize * scale), c.measure("грн", TagFont.MONT_700, unitSize * scale))
            return c.measure(whole, TagFont.MONT_800, wholeSize * scale, spacing) + gap * scale + col
        }
        val scale = min(1f, (maxRight - left) / measure(1f))
        val x = if (alignRight) maxRight - measure(scale) else left
        val ws = wholeSize * scale
        val ks = kopSize * scale
        val us = unitSize * scale
        val lineH = ws * wholeLh
        val colH = padTop * scale + ks + us
        val top = bottom - max(lineH, colH)
        c.text(whole, x, baseline(c, TagFont.MONT_800, ws, top, lineH), TagFont.MONT_800, ws, spacing)
        val colX = x + c.measure(whole, TagFont.MONT_800, ws, spacing) + gap * scale
        val colW = max(c.measure(kop, TagFont.MONT_800, ks), c.measure("грн", TagFont.MONT_700, us))
        val kopTop = top + padTop * scale
        c.text(kop, colX + (colW - c.measure(kop, TagFont.MONT_800, ks)) / 2, baseline(c, TagFont.MONT_800, ks, kopTop, ks), TagFont.MONT_800, ks)
        c.text("грн", colX + (colW - c.measure("грн", TagFont.MONT_700, us)) / 2, baseline(c, TagFont.MONT_700, us, kopTop + ks, us), TagFont.MONT_700, us)
    }

    private fun oldPrice(
        c: TagCanvas, item: LabelItem, x: Float, top: Float, font: TagFont, size: Float, spacing: Float,
        lineFrom: Float, lineOver: Float, lineTop: Float, lineH: Float, angle: Float, cross: Boolean = false,
    ) {
        if (!item.canPromo) return
        val s = PriceFormat.tag(item.oldPrice ?: return).first
        c.text(s, x, baseline(c, font, size, top, size), font, size, spacing)
        val x0 = x + lineFrom
        val x1 = x + c.measure(s, font, size, spacing) + lineOver
        val cy = top + lineTop + lineH / 2
        c.save(); c.rotate(angle, (x0 + x1) / 2, cy)
        c.rect(x0, cy - lineH / 2, x1, cy + lineH / 2)
        c.restore()
        if (cross) {
            c.save(); c.rotate(-angle, (x0 + x1) / 2, cy)
            c.rect(x0, cy - lineH / 2, x1, cy + lineH / 2)
            c.restore()
        }
    }

    private fun ean13Box(c: TagCanvas, raw: String, k: Scale, x: Int, y: Int, w: Int, h: Int, vertical: Boolean): Int? {
        val code = Ean13.normalize(raw) ?: return null
        val len = if (vertical) h else w
        val thick = if (vertical) w else h
        var module = k.module
        if (Ean13.lengthDots(module) > len * 1.15f) module = Ean13.moduleFor(len)
        val full = Ean13.lengthDots(module)
        val along = (if (vertical) y else x) + (len - full) / 2
        if (vertical) ean(c, code, x, along, full, thick, vertical = true, module = module)
        else ean(c, code, along, y, full, thick, vertical = false, module = module)
        return x
    }

    private fun ean(c: TagCanvas, code: String, x: Int, y: Int, length: Int, thick: Int, vertical: Boolean, module: Int) {
        val digitH = max(9f * module / 2f, min(thick * 0.3f, module * 10f))
        val fs = min(digitH * 1.12f, module * 95f / 13f * 1.5f)
        val barH = (thick - digitH - module * 1.2f).roundToInt()
        for (r in Ean13.bars(code, module)) {
            if (vertical) c.rect(x.toFloat(), (y + length - (r.last + 1)).toFloat(), (x + barH).toFloat(), (y + length - r.first).toFloat(), antiAlias = false)
            else c.rect((x + r.first).toFloat(), y.toFloat(), (x + r.last + 1).toFloat(), (y + barH).toFloat(), antiAlias = false)
        }
        val cw = Ean13.MODULES * module / 13f
        val rowTop = thick - digitH
        val base = baseline(c, TagFont.DIGITS, fs, rowTop, digitH)
        for (j in 0 until 13) {
            val u = (Ean13.QUIET * module) + j * cw + cw / 2
            val ch = code.substring(j, j + 1)
            if (vertical) {
                val px = x + 0f
                val py = y + length - u
                c.save(); c.rotate(-90f, px, py)
                centered(c, ch, px, py + base, TagFont.DIGITS, fs)
                c.restore()
            } else {
                centered(c, ch, x + u, y + base, TagFont.DIGITS, fs)
            }
        }
    }

    private fun centered(c: TagCanvas, s: String, cx: Float, base: Float, font: TagFont, size: Float) =
        c.text(s, cx - c.measure(s, font, size) / 2, base, font, size)

    /** Текст у рамку шириною [w] з міжрядковим [lineHeight] (як CSS), до [maxLines] рядків з «…». */
    private fun block(c: TagCanvas, s: String, font: TagFont, size: Float, x: Float, y: Float, w: Float, lineHeight: Float, maxLines: Int) {
        if (s.isBlank() || w < 1) return
        wrap(s, maxLines) { c.measure(it, font, size) <= w }.forEachIndexed { i, line ->
            val text = if (i == maxLines - 1 && line.endsWith("…")) fit(c, line, font, size, w) else line
            c.text(text, x, baseline(c, font, size, y + i * lineHeight, lineHeight), font, size)
        }
    }

    /** Перенесення по словах; що не влізло в [maxLines] — «…» в останньому рядку. */
    internal fun wrap(s: String, maxLines: Int, fits: (String) -> Boolean): List<String> {
        val words = s.trim().split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = ""
        var i = 0
        while (i < words.size) {
            val candidate = if (current.isEmpty()) words[i] else "$current ${words[i]}"
            if (fits(candidate) || current.isEmpty()) {
                current = candidate; i++
            } else {
                lines += current; current = ""
                if (lines.size == maxLines) break
            }
        }
        if (current.isNotEmpty() && lines.size < maxLines) lines += current
        if (i < words.size && lines.isNotEmpty()) lines[lines.lastIndex] = lines.last() + "…"
        return lines
    }

    private fun fit(c: TagCanvas, s: String, font: TagFont, size: Float, w: Float): String {
        if (c.measure(s, font, size) <= w) return s
        var t = s.removeSuffix("…")
        while (t.isNotEmpty() && c.measure("$t…", font, size) > w) t = t.dropLast(1)
        return "$t…"
    }

    private fun baseline(c: TagCanvas, font: TagFont, size: Float, top: Float, lineH: Float): Float {
        val m = c.metrics(font, size)
        return top + (lineH - (m.descent - m.ascent)) / 2 - m.ascent
    }
}
