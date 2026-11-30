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
}
