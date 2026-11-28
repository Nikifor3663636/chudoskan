package ua.chudo.scanner.ui.scan

import org.junit.Assert.assertEquals
import org.junit.Test

class ScanStockToneTest {
    @Test fun stockColourOnScannerFollowsQuantity() {
        assertEquals(ScanStockTone.UNKNOWN, scanStockTone(null))
        assertEquals(ScanStockTone.NONE, scanStockTone(0.0))
        assertEquals(ScanStockTone.NONE, scanStockTone(-1.0))
        assertEquals(ScanStockTone.FEW, scanStockTone(1.0))
        assertEquals(ScanStockTone.FEW, scanStockTone(2.0))
        assertEquals(ScanStockTone.PLENTY, scanStockTone(3.0))
        assertEquals(ScanStockTone.PLENTY, scanStockTone(466.0))
    }
}
