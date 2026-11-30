package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StockCountsTest {
    private val fmt: (Double) -> String = { it.toLong().toString() }

    @Test fun withCountsShowsNumber() {
        assertEquals("12 шт", stockLabel(12.0, true, fmt))
        assertEquals("немає", stockLabel(0.0, true, fmt))
        assertEquals("12", stockBig(12.0, true, fmt))
    }

    @Test fun withoutCountsOnlyPresence() {
        assertEquals("є", stockLabel(6645.0, false, fmt))
        assertEquals("є", stockLabel(1.0, false, fmt))
        assertEquals("немає", stockLabel(0.0, false, fmt))
        assertEquals("Є", stockBig(3.0, false, fmt))
        assertEquals("Ні", stockBig(0.0, false, fmt))
    }

    @Test fun fallbackOnlyForAdminsWhoAlwaysSeeCounts() {
        val e = Employee("u", "Оля", "", "", "", "22", approved = true)
        assertFalse(stockCountsFallback(e))
        assertFalse(stockCountsFallback(e.copy(admin = true)))
        assertTrue(stockCountsFallback(e.copy(stockAdmin = true)))
        assertTrue(stockCountsFallback(e.copy(superAdmin = true)))
    }
}
