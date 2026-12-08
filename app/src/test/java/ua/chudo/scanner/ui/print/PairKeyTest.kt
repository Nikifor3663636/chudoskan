package ua.chudo.scanner.ui.print

import org.junit.Assert.assertEquals
import org.junit.Test


/** Панель коду підключення ПК: до шести цифр, «⌫» стирає. */
class PairKeyTest {
    @Test fun keys() {
        assertEquals("1", pairKey("", '1'))
        assertEquals("12345", pairKey("123456", '⌫'))
        assertEquals("123456", pairKey("123456", '7'))
        assertEquals("", pairKey("", '⌫'))
    }
}
