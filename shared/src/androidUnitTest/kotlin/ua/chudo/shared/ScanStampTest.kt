package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.data.STOCK_UPDATED

/** Сканер і картка на вебі: «Залишки з 1С оновлено» без дати й часу. */
class ScanStampTest {
    @Test fun noDate() = assertEquals("Залишки з 1С оновлено", STOCK_UPDATED)
}
