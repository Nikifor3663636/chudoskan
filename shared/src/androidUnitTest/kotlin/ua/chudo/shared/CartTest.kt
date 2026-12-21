package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.Cart
import ua.chudo.shared.data.CartLine

class CartTest {
    private fun line(bc: String, price: Long?, qty: Int = 1, regular: Long? = null, inShop: Double? = null) =
        CartLine(bc, "Товар $bc", priceKop = price, regularKop = regular, qty = qty, inShop = inShop)

    @Test fun addSameBarcodeIncrementsNewGoesOnTop() {
        val (one, new1) = Cart.add(emptyList(), "111")
        assertTrue(new1)
        assertTrue(one.single().loading)
        val (two, new2) = Cart.add(one, "111")
        assertFalse(new2)
        assertEquals(2, two.single().qty)
        assertEquals(listOf("222", "111"), Cart.add(two, "222").first.map { it.barcode })
    }

    @Test fun qtyBoundsAndRemove() {
        val l = listOf(line("1", 100))
        assertEquals(Cart.MAX_QTY, Cart.setQty(l, "1", 5000).single().qty)
        assertTrue(Cart.setQty(l, "1", 0).isEmpty())
    }

    @Test fun totalsSavingsAndUnpriced() {
        val l = listOf(line("1", 64900, qty = 2, regular = 79900), line("2", null), line("3", 1050))
        assertEquals(64900L * 2 + 1050, Cart.total(l))
        assertEquals(15000L * 2, Cart.savings(l))
        assertEquals(1, Cart.unpriced(l))
        assertEquals(4, Cart.units(l))
    }

    @Test fun moneyFormat() {
        assertEquals("649 грн", Cart.money(64900))
        assertEquals("1 234,50 грн", Cart.money(123450))
        assertEquals("0,05 грн", Cart.money(5))
        assertEquals(64900L, Cart.kop(649.0))
        assertNull(Cart.kop(0.0))
    }

    @Test fun terminalNeedsEveryLinePriced() {
        assertEquals(2000L, Cart.terminalAmount(listOf(line("1", 1000, qty = 2))))
        assertNull(Cart.terminalAmount(listOf(line("1", 1000), line("2", null))))
        assertNull(Cart.terminalAmount(listOf(line("1", 1000).copy(loading = true))))
        assertNull(Cart.terminalAmount(emptyList()))
        assertNull(Cart.terminalAmount(listOf(line("1", Long.MAX_VALUE / 2, qty = 3))))
    }

    @Test fun overStockAndCashierCode() {
        assertTrue(Cart.overStock(line("1", 100, qty = 3, inShop = 2.0)))
        assertFalse(Cart.overStock(line("1", 100, qty = 3)))
        assertEquals("60337", Cart.cashierCode(CartLine(Cart.SITE + "lego", "Лего", article = "60337")))
        assertEquals("4820", Cart.cashierCode(line("4820", 1)))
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
        assertNull(Cart.terminalAmount(listOf(priced, missing)))
    }
}