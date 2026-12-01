package ua.chudo.shared.print

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Верстка цінника з Android: на «записувальному» полотні — що й де малюється. */
class TagLayoutTest {
    /** Кожна літера — 0,6 кегля завширшки; метрики як у типового шрифту. */
    private class RecordingCanvas(override val width: Int = 2480, override val height: Int = 3508) : TagCanvas {
        val texts = mutableListOf<String>()
        var rects = 0
        var frames = 0
        override fun rect(l: Float, t: Float, r: Float, b: Float, antiAlias: Boolean) { rects++ }
        override fun dashedFrame(w: Float, h: Float, stroke: Float, dash: Float) { frames++ }
        override fun text(s: String, x: Float, baseline: Float, font: TagFont, size: Float, letterSpacingEm: Float) { texts += s }
        override fun measure(s: String, font: TagFont, size: Float, letterSpacingEm: Float) = s.length * size * 0.6f
        override fun metrics(font: TagFont, size: Float) = TagMetrics(-0.9f * size, 0.25f * size)
        override fun save() = Unit
        override fun restore() = Unit
        override fun translate(dx: Float, dy: Float) = Unit
        override fun rotate(degrees: Float, px: Float, py: Float) = Unit
        override fun toMono() = MonoImage.of(1, 1) { _, _ -> false }
    }

    private val lego = LabelItem("5702016911114", "10954", "BOC022446", "", "LEGO Duplo Потяг із цифрами", 649.0, 969.0)

    @Test fun tag68x38DrawsNamePriceBarcodeCodes() {
        val c = RecordingCanvas()
        TagLayout.draw(c, lego, LabelFormat.Tag68x38, TagLayout.SHEET_DPI)
        assertEquals(1, c.frames)
        assertTrue("ціна", "649" in c.texts && "грн" in c.texts)
        assertTrue("коди 1С", "BOC022446, 10954" in c.texts)
        assertTrue("підпис", "Ціна за одиницю товару" in c.texts)
        assertTrue("13 цифр штрихкоду", c.texts.count { it.length == 1 && it[0].isDigit() } >= 13)
        assertTrue("штрихи", c.rects > 20)
    }

    @Test fun promoAddsOldPrice() {
        val c = RecordingCanvas()
        TagLayout.draw(c, lego, LabelFormat.Tag68x38Promo, TagLayout.SHEET_DPI)
        assertTrue("969" in c.texts)
    }

    @Test fun sheetOfTwentyCells() {
        val c = RecordingCanvas(3508, 2480)
        val layout = requireNotNull(Template.TAG_68x38.layout(landscape = true))
        TagLayout.page(c, List(layout.perPage) { lego }, layout, LabelFormat.Tag68x38, TagLayout.SHEET_DPI)
        assertEquals(20, c.frames)
    }

    @Test fun label40x24BarcodeIsCentered() {
        for ((dpi, s) in listOf(TagLayout.DESIGN_DPI to 1f, TagLayout.SHEET_DPI to TagLayout.SHEET_DPI / TagLayout.DESIGN_DPI)) {
            val m = TagLayout.moduleFor(dpi)
            val w = 320f * s
            val barsX = TagLayout.labelBarsX(w, m, s)
            val left = barsX - 13f * s
            val right = barsX + Ean13.MODULES * m
            assertTrue("dpi $dpi: поля ${left} і ${w - right}", kotlin.math.abs(left - (w - right)) <= 1.5f)
        }
    }

    @Test fun verticalBarcodeCenteredOnTagHeight() {
        assertEquals(54, TagLayout.centeredTop(304f, 196))
        assertEquals(302, TagLayout.centeredTop(840f, 236))
        assertEquals(282, TagLayout.centeredTop(800f, 236))
    }

    @Test fun label40x24TitleThenArticle() {
        val item = LabelItem(article = "40812", name = "Конструктор LEGO Seasons and Occasions Прикраси зі сніговиком (40812)")
        val lines = TagLayout.labelLines(item) { it.length <= 40 }
        assertEquals(3, lines.size)
        assertEquals("арт.40812", lines.last())
        val c = RecordingCanvas()
        TagLayout.draw(c, item.copy(barcode = "5702017831008", price = 503.0), LabelFormat.Label40x24, TagLayout.DESIGN_DPI)
        assertTrue("арт.40812" in c.texts && "грн" in c.texts)
    }

    @Test fun nameWrapsToThreeLinesWithEllipsis() {
        val lines = TagLayout.wrap("один два три чотири пять шість сім", 3) { it.length <= 9 }
        assertEquals(3, lines.size)
        assertTrue(lines.last().endsWith("…"))
    }
}
