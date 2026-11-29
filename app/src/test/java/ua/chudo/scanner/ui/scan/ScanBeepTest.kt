package ua.chudo.scanner.ui.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** «Пік» сканера: гучний, без клацання на краях. */
class ScanBeepTest {
    private val beep = scanBeepSamples()

    @Test fun lengthIs130ms() = assertEquals(BEEP_RATE * BEEP_MS / 1000, beep.size)

    @Test fun fullVolume() = assertTrue(beep.maxOf { abs(it.toInt()) } > Short.MAX_VALUE * 0.95)

    @Test fun softEdgesNoClick() {
        assertEquals(0, beep.first().toInt())
        assertTrue(abs(beep.last().toInt()) < Short.MAX_VALUE * 0.02)
    }

    @Test fun strongVibration() {
        assertEquals(255, VIBRATE_AMPLITUDE)
        assertTrue(VIBRATE_MS >= 80)
    }
}
