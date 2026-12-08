package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.ui.pairKey

/** Панель коду підключення ПК: до шести цифр, «⌫» стирає. */
class PairKeyTest {
    @Test fun keys() {
        assertEquals("1", pairKey("", '1'))
        assertEquals("12345", pairKey("123456", '⌫'))
        assertEquals("123456", pairKey("123456", '7'))
        assertEquals("", pairKey("", '⌫'))
    }
}
