package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.data.StoreLine
import ua.chudo.shared.ui.lowStock
import ua.chudo.shared.ui.stockTabs
import ua.chudo.shared.ui.tagsWord

/** Вкладки «Залишків» (веб) за прототипом. */
class StockTabsTest {
    private fun line(code: String, qty: Double) = StoreLine(code, "Товар $code", "", "", qty)

    @Test fun lowStockIsOneOrTwoSmallestFirst() {
        val list = listOf(line("a", 5.0), line("b", 2.0), line("c", 1.0), line("d", 0.0))
        assertEquals(listOf("c", "b"), lowStock(list).map { it.barcode })
    }

    @Test fun tagsWordUkrainian() {
        assertEquals("1 цінник", tagsWord(1))
        assertEquals("3 цінники", tagsWord(3))
        assertEquals("12 цінників", tagsWord(12))
    }

    @Test fun lowTabOnlyWithCounts() {
        assertEquals(listOf("Магазин", "Акції", "Новинки", "Закінчуються"), stockTabs(true).map { it.label })
        assertEquals(listOf("Магазин", "Акції", "Новинки"), stockTabs(false).map { it.label })
    }
}
