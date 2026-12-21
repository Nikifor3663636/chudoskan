package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Кошик: сума до копійки, повторний скан, акції, рядки без ціни. */
class CartTest {
    private fun line(bc: String, price: Long?, qty: Int = 1, regular: Long? = null, inShop: Double? = null) =
        CartLine(bc, "Товар $bc", priceKop = price, regularKop = regular, qty = qty, inShop = inShop)

    @Test fun kopecksWithoutFloatErrors() {
        assertEquals(19990L, Cart.kop(199.9))
        assertEquals(10L, Cart.kop(0.1))
        // 0,1 + 0,2 у Double — 0,30000000000000004; у копійках — рівно 30.
        assertEquals(30L, Cart.kop(0.1)!! + Cart.kop(0.2)!!)
        assertNull(Cart.kop(null))
        assertNull(Cart.kop(0.0))
        assertNull(Cart.kop(Double.NaN))
    }

    @Test fun totalUnitsAndUnpriced() {
        val lines = listOf(line("1", 19990, qty = 2), line("2", 4550), line("3", null))
        assertEquals(19990L * 2 + 4550, Cart.total(lines))
        assertEquals(4, Cart.units(lines))
        assertEquals(1, Cart.unpriced(lines))
        assertEquals("445,30 ₴", Cart.money(Cart.total(lines)))
        assertEquals("1 234,50 ₴", Cart.money(123450))
        assertEquals("649 ₴", Cart.money(64900))
        assertEquals("15 885 ₴", Cart.money(1588500))
    }

    @Test fun sameBarcodeAddsQuantityNewGoesOnTop() {
        var (lines, isNew) = Cart.add(emptyList(), "482")
        assertTrue(isNew)
        assertTrue(lines.single().loading)
        lines = lines.map { it.copy(loading = false, priceKop = 100) }
        Cart.add(lines, "482").let { (l, n) -> assertFalse(n); assertEquals(2, l.single().qty) }
        Cart.add(lines, "999").let { (l, n) -> assertTrue(n); assertEquals(listOf("999", "482"), l.map { it.barcode }) }
    }

    @Test fun quantityZeroRemovesAndIsCapped() {
        val lines = listOf(line("1", 100), line("2", 200))
        assertEquals(listOf("2"), Cart.setQty(lines, "1", 0).map { it.barcode })
        assertEquals(Cart.MAX_QTY, Cart.setQty(lines, "1", 5000).first().qty)
    }

    @Test fun promoSavingsAndOverStock() {
        val lines = listOf(line("1", 15000, qty = 2, regular = 20000), line("2", 5000))
        assertEquals(10000L, Cart.savings(lines))
        assertTrue(Cart.overStock(line("3", 100, qty = 3, inShop = 2.0)))
        assertFalse(Cart.overStock(line("3", 100, qty = 2, inShop = 2.0)))
        assertFalse(Cart.overStock(line("3", 100, qty = 9, inShop = null)))
    }

    @Test fun productWithoutBarcodeGoesInByItsSiteKey() {
        val line = CartLine(Cart.SITE + "lego-city", "LEGO City", article = "60510", priceKop = 97300)
        val once = Cart.addKnown(emptyList(), line.copy(qty = 7, loading = true))
        org.junit.Assert.assertEquals(1, once.single().qty)
        org.junit.Assert.assertFalse(once.single().loading)
        val twice = Cart.addKnown(once, line)
        org.junit.Assert.assertEquals(2, twice.single().qty)
        org.junit.Assert.assertTrue(Cart.isSiteKey(twice.single().barcode))
        val saved = Cart.internalCode
        Cart.internalCode = { null }
        try { org.junit.Assert.assertEquals("60510", Cart.cashierCode(twice.single())) } finally { Cart.internalCode = saved }
        org.junit.Assert.assertEquals("4820000000103", Cart.cashierCode(CartLine("4820000000103", "М’яч")))
    }

    // Товар з сайту без штрихкоду: касі — внутрішній EAN-13 з артикулу (ядро на Rust) і підказка «пробийте за артикулом».
    @Test fun siteProductGetsInternalBarcodeForCashier() {
        val saved = Cart.internalCode
        try {
            Cart.internalCode = { article -> if (article == "NV0038") "2981821629183" else null }
            val site = CartLine(Cart.SITE + "nv", "Прилад нічного бачення", article = "NV0038")
            assertEquals("2981821629183", Cart.cashierCode(site))
            assertTrue(Cart.needsArticle(site))
            // Ядро не дало коду — як раніше: артикул, без артикулу — код 1С.
            assertEquals("X-1", Cart.cashierCode(site.copy(article = "X-1")))
            assertEquals("BOC000001", Cart.cashierCode(site.copy(article = "", code1C = "BOC000001")))
            assertFalse(Cart.needsArticle(site.copy(article = "")))
            // Справжній штрихкод не чіпаємо.
            val real = CartLine("4820000000103", "М’яч", article = "NV0038")
            assertEquals("4820000000103", Cart.cashierCode(real))
            assertFalse(Cart.needsArticle(real))
        } finally {
            Cart.internalCode = saved
        }
    }
    // Товар з сайту без штрихкоду: справжній штрихкод з довідника номенклатури 1С — касі замість внутрішнього 29….
    @Test fun nomenclatureEanForCashier() {
        val rows = listOf("BOC347080" to listOf("x", "4820000000109"), "BOC347081" to listOf("4820000000116"))
        assertEquals("4820000000109", Cart.eanFrom(rows, "boc347080"))
        assertNull("кілька товарів з артикулом і без коду — не вгадуємо", Cart.eanFrom(rows, ""))
        assertEquals("4820000000116", Cart.eanFrom(rows.drop(1), ""))
        assertNull("лише неправильні штрихкоди", Cart.eanFrom(listOf("BOC1" to listOf("4820000000100")), ""))
        val site = CartLine(Cart.SITE + "tiki", "Кальмаріні", article = "158-21-UA-R", ean = "4820000000109")
        assertEquals("4820000000109", Cart.cashierCode(site))
        assertFalse(Cart.needsArticle(site))
    }

    /** Каса пробиває ціну магазину. Немає її — рядок без ціни, без підстановки ціни сайту. */
    @Test fun storePriceOnly() {
        assertEquals(89900L to null, Cart.prices(899.0))
        assertEquals(null to null, Cart.prices(null))
        assertEquals(null to null, Cart.prices(0.0))
        val priced = line("1", Cart.prices(899.0).first)
        val missing = line("2", Cart.prices(null).first)
        assertEquals(89900L, Cart.total(listOf(priced, missing)))
        assertEquals(1, Cart.unpriced(listOf(priced, missing)))
    }
}