package ua.chudo.scanner.ui.stock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ua.chudo.scanner.ui.home.updatedText
import java.util.Calendar
import java.util.Date

/** «Залишки» й головна: лише «Оновлено», без дати й часу. */
class StockUpdatedTitleTest {
    private val old = Calendar.getInstance().apply { set(2025, Calendar.DECEMBER, 1, 16, 12) }.time

    @Test fun bannerWithoutDate() {
        assertEquals("Оновлено", updatedTitle(Date()))
        assertEquals("Оновлено", updatedTitle(old))
        assertEquals("Залишки ще не завантажено", updatedTitle(null))
    }

    @Test fun homeWithoutDate() {
        assertEquals("Залишки з 1С оновлено", updatedText(old))
        assertNull(updatedText(null))
    }
}
