package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import ua.chudo.shared.data.OfflineSnapshot
import ua.chudo.shared.data.STOCK_UPDATED
import ua.chudo.shared.ui.offlineNote

/** Сканер, картка й офлайн на вебі: «Залишки оновлено» без дати, часу, кількості й «1С». */
class ScanStampTest {
    @Test fun noDate() = assertEquals("Залишки оновлено", STOCK_UPDATED)

    @Test fun offlineNoteHasNoDateOrCount() {
        val note = offlineNote(OfflineSnapshot("odesa_1", "22", updatedAt = 1_764_600_000_000, savedAt = 1_764_600_000_000, rows = emptyList()))
        assertEquals("Без мережі · залишки магазину збережено на телефоні", note)
        assertFalse(note.any(Char::isDigit))
        assertFalse("1С" in note)
    }
}
