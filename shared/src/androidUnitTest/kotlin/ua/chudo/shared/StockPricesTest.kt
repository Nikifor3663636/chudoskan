package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.StorePriceRow
import ua.chudo.shared.data.StorePrices
import ua.chudo.shared.ui.PRICE_WINDOW
import ua.chudo.shared.ui.priceWindow

/** «Залишки»: ціни магазину пачкою для видимих рядків, а не запит на кожен рядок. */
class StockPricesTest {
    @Test fun asksOnlyUnknownCodesOnce() {
        val known = mapOf("BOC1" to 10.0, "BOC2" to null)
        assertEquals(listOf("BOC3", "BOC4"), StorePrices.missing(listOf(" boc1", "BOC2", "boc3", "BOC3", "", "BOC4"), known))
    }

    @Test fun oneRequestForManyCodes() {
        assertEquals(
            "store_prices?select=code,price&code=in.(\"BOC1\",\"BOC2\")",
            StorePrices.path(listOf("BOC1", "BOC2")) { it },
        )
    }

    @Test fun missingPriceRememberedAsNull() {
        val got = StorePrices.merge(listOf("BOC1", "BOC2"), listOf(StorePriceRow(189.5, "boc1")))
        assertEquals(mapOf("BOC1" to 189.5, "BOC2" to null), got)
        assertTrue("BOC2" in got)
    }

    @Test fun windowAroundVisibleRows() {
        val lines = (0 until 500).toList()
        assertEquals((0 until PRICE_WINDOW * 2).toList(), priceWindow(lines, 0))
        assertEquals(PRICE_WINDOW * 3 - PRICE_WINDOW / 2, priceWindow(lines, 3).first())
        assertEquals(PRICE_WINDOW * 2, priceWindow(lines, 3).size)
        assertEquals(listOf(499), priceWindow(lines, 499 / PRICE_WINDOW + 1).takeLast(1))
        assertTrue(priceWindow(emptyList<Int>(), 5).isEmpty())
    }
}
