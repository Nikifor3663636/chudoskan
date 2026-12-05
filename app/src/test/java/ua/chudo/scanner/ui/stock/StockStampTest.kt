package ua.chudo.scanner.ui.stock

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Date

/** «Наявність у мережі»: «Дані 1С оновлено» без дати й часу. */
class StockStampTest {
    @Test fun noDate() {
        assertEquals("Залишки оновлено", stockStamp(Date()))
        assertEquals("Дані залишків", stockStamp(null))
    }
}
