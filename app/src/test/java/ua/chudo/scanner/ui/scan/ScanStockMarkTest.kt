package ua.chudo.scanner.ui.scan

import org.junit.Assert.assertEquals
import org.junit.Test

/** Картка на сканері: кому кількість дозволено — число, іншим — «Є» / «Ні». */
class ScanStockMarkTest {
    @Test fun withCounts() {
        assertEquals("4", scanStockMark(4.0, counts = true))
        assertEquals("0", scanStockMark(0.0, counts = true))
    }

    @Test fun withoutCounts() {
        assertEquals("Є", scanStockMark(4.0, counts = false))
        assertEquals("Ні", scanStockMark(0.0, counts = false))
    }
}
