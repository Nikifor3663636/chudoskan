package ua.chudo.shared

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.ui.ean13Valid

/** «Ввести код»: помилка контрольної цифри — як на Android. */
class ManualInputTest {
    @Test fun eanCheck() {
        assertTrue(ean13Valid("5702016911114"))
        assertFalse(ean13Valid("4820000000001"))
        assertFalse(ean13Valid("BOC254610"))
    }
}
