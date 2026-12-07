package ua.chudo.shared.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.core.StockStatus

/** Немає в наявності — ціни в картці не пишемо: свій магазин за 1С, без залишків — сайт. */
class PricesHiddenTest {
    @Test fun ownStockDecides() {
        assertTrue(pricesHidden(0.0, StockStatus.IN_STOCK))
        assertFalse(pricesHidden(3.0, StockStatus.OUT_OF_STOCK))
    }

    @Test fun siteWhenNoOwnStock() {
        assertTrue(pricesHidden(null, StockStatus.OUT_OF_STOCK))
        assertFalse(pricesHidden(null, StockStatus.IN_STOCK))
        assertFalse(pricesHidden(null, StockStatus.UNKNOWN))
    }
}