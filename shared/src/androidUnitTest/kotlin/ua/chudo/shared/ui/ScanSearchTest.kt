package ua.chudo.shared.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.OfflineItem

/** Сканер без режимів: поле внизу — і код, і пошук; «Цінник» — прямо з картки товару. */
class ScanSearchTest {
    @Test fun barcodeOpensCardOnScanner() {
        assertTrue(looksLikeBarcode("2000999177385"))
        assertTrue(looksLikeBarcode("48231159"))
        assertFalse(looksLikeBarcode("LSW-HA33"))
        assertFalse(looksLikeBarcode("5785"))
    }

    @Test fun tagFromCardPrefers1C() {
        val s = ScanSummary("Ролики 2E Lumi", "lumi", null, "LSW-HA33-GREEN", null, null, null)
        val off = OfflineItem("2000999177385", "Ролики 2E Lumi (33-36)", "LSW-HA33-GREEN", "00123", 2.0)
        assertEquals(TagCandidate("2000999177385", "Ролики 2E Lumi (33-36)", "00123", "LSW-HA33-GREEN"), scanTagCandidate("2000999177385", s, off))
        assertEquals(TagCandidate("2000999177385", "Ролики 2E Lumi", "", "LSW-HA33-GREEN"), scanTagCandidate("2000999177385", s, null))
    }
}
