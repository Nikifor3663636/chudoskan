package ua.chudo.shared

import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.ScannerOptions

/** «Сканер і офлайн» на iPhone — як на Android: звук, вібрація й скан підряд увімкнені за замовчуванням. */
class ScannerOptionsTest {
    @Test fun allOnByDefault() {
        val o = ScannerOptions()
        assertTrue(o.sound && o.vibrate && o.continuous)
    }
}
