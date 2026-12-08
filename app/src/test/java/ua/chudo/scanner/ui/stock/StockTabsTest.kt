package ua.chudo.scanner.ui.stock

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.scanner.data.NetItem
import ua.chudo.scanner.data.StoreItem

/** Вкладки «Залишків» за прототипом: «Закінчуються», підпис пакета, хто бачить вкладки. */
class StockTabsTest {
    private fun item(code: String, qty: Double) = StoreItem(code, NetItem("Товар $code", "", "", emptyMap()), qty)

    @Test fun lowStockIsOneOrTwoSmallestFirst() {
        val list = listOf(item("a", 5.0), item("b", 2.0), item("c", 1.0), item("d", 0.0), item("e", 3.0))
        assertEquals(listOf("c", "b"), lowStock(list).map { it.barcode })
    }

    @Test fun tagsWordUkrainian() {
        assertEquals("1 цінник", tagsWord(1))
        assertEquals("2 цінники", tagsWord(2))
        assertEquals("5 цінників", tagsWord(5))
        assertEquals("11 цінників", tagsWord(11))
        assertEquals("21 цінник", tagsWord(21))
        assertEquals("24 цінники", tagsWord(24))
    }

    @Test fun lowTabOnlyWithCounts() {
        assertEquals(listOf("Магазин", "Акції", "Новинки", "Закінчуються"), stockTabs(true).map { it.label })
        assertEquals(listOf("Магазин", "Акції", "Новинки"), stockTabs(false).map { it.label })
    }
}
