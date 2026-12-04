package ua.chudo.scanner.ui.scan

import org.junit.Assert.assertEquals
import org.junit.Test

/** Картка на сканері: замість кількості — лише «Є» / «Ні». */
class ScanStockMarkTest {
    @Test fun inStock() {
        assertEquals("Є", scanStockMark(4.0))
        assertEquals("Є", scanStockMark(1.0))
        assertEquals("Є", scanStockMark(584.0))
    }

    @Test fun none() {
        assertEquals("Ні", scanStockMark(0.0))
        assertEquals("Ні", scanStockMark(-1.0))
    }
}
