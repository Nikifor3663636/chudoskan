package ua.chudo.shared

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.ScannerOptions

/** «Сканер і офлайн» на iPhone — як на Android: звук вимкнений, вібрація й скан підряд увімкнені за замовчуванням. */
class ScannerOptionsTest {
    @Test fun sameDefaultsAsAndroid() {
        val o = ScannerOptions()
        assertFalse(o.sound)
        assertTrue(o.vibrate && o.continuous)
    }
}
