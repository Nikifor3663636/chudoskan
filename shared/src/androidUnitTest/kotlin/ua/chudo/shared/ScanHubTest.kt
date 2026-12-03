package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.ui.BEEP_MS
import ua.chudo.shared.ui.BEEP_RATE
import ua.chudo.shared.ui.ScanGate
import ua.chudo.shared.ui.scanBeepSamples
import ua.chudo.shared.ui.scanBeepWav
import ua.chudo.shared.ui.scanStorePrice
import org.junit.Assert.assertNull
import kotlin.math.abs

/** Сканер iPhone / вебу — як на Android: скан підряд без дублів і той самий «пік». */
class ScanHubTest {
    @Test fun sameCodeInFrameAddedOnce() {
        val gate = ScanGate()
        assertTrue(gate.accept("4820000000103", 0))
        assertFalse(gate.accept("4820000000103", 300))
        assertFalse(gate.accept("4820000000103", 900)) // ще в кадрі: останній раз бачили 600 мс тому
    }

    @Test fun sameCodeAgainAfterItLeftTheFrame() {
        val gate = ScanGate()
        assertTrue(gate.accept("4820000000103", 0))
        assertTrue(gate.accept("4820000000103", 1_000))
    }

    @Test fun nextProductAtOnce() {
        val gate = ScanGate()
        assertTrue(gate.accept("4820000000103", 0))
        assertTrue(gate.accept("5702016911114", 100))
    }

    @Test fun beepLoudWithSoftEdges() {
        val beep = scanBeepSamples()
        assertEquals(BEEP_RATE * BEEP_MS / 1000, beep.size)
        assertTrue(beep.maxOf { abs(it.toInt()) } > Short.MAX_VALUE * 0.95)
        assertEquals(0, beep.first().toInt())
    }

    @Test fun wavHeader() {
        val wav = scanBeepWav()
        assertEquals("RIFF", wav.copyOfRange(0, 4).decodeToString())
        assertEquals("WAVE", wav.copyOfRange(8, 12).decodeToString())
        assertEquals("data", wav.copyOfRange(36, 40).decodeToString())
        assertEquals(44 + scanBeepSamples().size * 2, wav.size)
    }

    @Test fun storePriceInCartAndTagModes() {
        assertEquals("У магазині 189 грн", scanStorePrice(189.0, null))
        assertEquals("У магазині 189 грн", scanStorePrice(189.0, 189.0))
        assertEquals("У магазині 189,50 грн · інша, ніж на сайті", scanStorePrice(189.5, 199.0))
        assertNull(scanStorePrice(null, 199.0))
    }
}

class CameraPlacementTest {
    @Test fun browserCameraStaysInWindowSoButtonsAreVisible() {
        org.junit.Assert.assertTrue(ua.chudo.shared.ui.cameraInWindow("Web"))
        org.junit.Assert.assertFalse(ua.chudo.shared.ui.cameraInWindow("iOS"))
        org.junit.Assert.assertFalse(ua.chudo.shared.ui.cameraInWindow("Android"))
    }
}

class ScanCollapsedLineTest {
    @Test fun oneLineWithBothPricesAndStock() {
        ua.chudo.shared.data.StockCounts.visible = true
        val p: (Double) -> String = { ua.chudo.shared.ui.productPrice(it) }
        assertEquals("${p(1999.0)} · у магазині ${p(1899.0)} · 2 шт", ua.chudo.shared.ui.scanCollapsedLine(1999.0, 1899.0, 2.0))
        assertEquals("однакова ціна — один раз", "${p(1999.0)} · 2 шт", ua.chudo.shared.ui.scanCollapsedLine(1999.0, 1999.0, 2.0))
        assertEquals("у магазині 189 грн", ua.chudo.shared.ui.scanCollapsedLine(null, 189.0, null))
        org.junit.Assert.assertNull(ua.chudo.shared.ui.scanCollapsedLine(null, null, null))
    }

    @Test fun hiddenCountsShowOnlyYesNo() {
        ua.chudo.shared.data.StockCounts.visible = false
        try {
            assertEquals("${ua.chudo.shared.ui.productPrice(1999.0)} · є", ua.chudo.shared.ui.scanCollapsedLine(1999.0, null, 2.0))
        } finally {
            ua.chudo.shared.data.StockCounts.visible = true
        }
    }
}
