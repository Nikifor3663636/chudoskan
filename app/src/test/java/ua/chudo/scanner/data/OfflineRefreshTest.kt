package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Офлайн-копія залишків не «зникає»: оновлюється сама, а пошук за штрихкодом не промахується. */
class OfflineRefreshTest {
    private val hour = 60L * 60 * 1000

    @Test fun offIfNeverSaved() = assertFalse(offlineRefreshDue(null, 100 * hour))

    @Test fun freshCopyIsKept() = assertFalse(offlineRefreshDue(10 * hour, 21 * hour))

    @Test fun olderThan12HoursIsRefreshed() {
        assertTrue(offlineRefreshDue(10 * hour, 22 * hour))
        // Прострочена (понад 3 дні) — теж оновлюємо, а не вимикаємо офлайн.
        assertTrue(offlineRefreshDue(0, 100 * hour))
    }

    private fun row(bc: String) = OfflineStockItem(bc, "Товар $bc", "", "", 1.0)

    @Test fun barcodeFoundInSortedCopy() {
        val rows = listOf("4820000000103", "5702016911114", "74299057854").map(::row).sortedBy { it.barcode }
        assertEquals("74299057854", rows.findBarcode("74299057854")?.barcode)
    }

    @Test fun barcodeFoundInOldUnsortedCopy() {
        // Старі копії зберігались у порядку бази — він може не збігатися з порядком рядків у Kotlin.
        val rows = listOf("74299057854", "4820000000103", "5702016911114").map(::row)
        assertEquals("4820000000103", rows.findBarcode("4820000000103")?.barcode)
        assertNull(rows.findBarcode("0000000000000"))
    }
}
