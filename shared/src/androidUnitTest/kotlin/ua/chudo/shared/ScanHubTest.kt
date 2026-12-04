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

class ScanFieldTest {
    @Test fun goodsCountUkrainian() {
        assertEquals("1 товар", ua.chudo.shared.ui.goodsCount(1))
        assertEquals("4 товари", ua.chudo.shared.ui.goodsCount(4))
        assertEquals("5 товарів", ua.chudo.shared.ui.goodsCount(5))
        assertEquals("11 товарів", ua.chudo.shared.ui.goodsCount(11))
        assertEquals("21 товар", ua.chudo.shared.ui.goodsCount(21))
        assertEquals("112 товарів", ua.chudo.shared.ui.goodsCount(112))
    }

    @Test fun typedDigitsAreBarcodeNamesAreSearch() {
        assertTrue(ua.chudo.shared.ui.typedBarcode("2000999177385"))
        assertTrue(ua.chudo.shared.ui.typedBarcode("48231159"))
        assertFalse("короткий — артикул", ua.chudo.shared.ui.typedBarcode("39217"))
        assertFalse(ua.chudo.shared.ui.typedBarcode("ролики lumi"))
        assertFalse(ua.chudo.shared.ui.typedBarcode("LSW-HA33-GREEN"))
    }
}

class CameraPlacementTest {
    @Test fun browserCameraStaysInWindowSoButtonsAreVisible() {
        org.junit.Assert.assertTrue(ua.chudo.shared.ui.cameraInWindow("Web"))
        org.junit.Assert.assertFalse(ua.chudo.shared.ui.cameraInWindow("iOS"))
        org.junit.Assert.assertFalse(ua.chudo.shared.ui.cameraInWindow("Android"))
    }
}

class ScanSheetHideTest {
    @Test fun pullDownPastThresholdOrFlingHides() {
        assertEquals(true, ua.chudo.shared.ui.sheetShouldHide(300f, 0f, 250f))
        assertEquals(false, ua.chudo.shared.ui.sheetShouldHide(100f, 0f, 250f))
        assertEquals("швидкий змах вниз", true, ua.chudo.shared.ui.sheetShouldHide(40f, 2000f, 250f))
        assertEquals("без руху вниз — лишається", false, ua.chudo.shared.ui.sheetShouldHide(0f, 2000f, 250f))
    }

    @Test fun hiddenCodeIsHeldShortly() {
        val hold = ua.chudo.shared.ui.HiddenCodeHold(3000)
        hold.hide("482", now = 1000)
        assertEquals(true, hold.blocks("482", 2000))
        assertEquals("інший код — одразу", false, hold.blocks("483", 2000))
        assertEquals("минуло 3 с", false, hold.blocks("482", 4000))
    }

    @Test fun recentShowsArticleOrBarcode() {
        assertEquals("арт. 5785", ua.chudo.shared.ui.recentSubtitle(ua.chudo.shared.data.RecentScan("482", "Лего", "5785")))
        assertEquals("482", ua.chudo.shared.ui.recentSubtitle(ua.chudo.shared.data.RecentScan("482", "Лего")))
    }
}
