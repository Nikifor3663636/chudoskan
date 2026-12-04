package ua.chudo.scanner.ui.stock

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.Date

/** Плашка «Залишків»: лише «Оновлено …» з датою, без часу. */
class StockUpdatedTitleTest {
    @Test fun dateWithoutTime() {
        assertEquals("Оновлено сьогодні", updatedTitle(Date()))
        val old = Calendar.getInstance().apply { set(2025, Calendar.DECEMBER, 1, 16, 12) }.time
        assertEquals("Оновлено 01.12", updatedTitle(old))
        assertEquals("Залишки ще не завантажено", updatedTitle(null))
    }
}
