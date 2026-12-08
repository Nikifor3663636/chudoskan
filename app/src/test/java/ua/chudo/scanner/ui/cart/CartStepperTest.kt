package ua.chudo.scanner.ui.cart

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Кошик за прототипом: на одиниці «−» стає «Прибрати». */
class CartStepperTest {
    @Test fun trashOnlyAtOne() {
        assertTrue(stepperRemoves(1))
        assertFalse(stepperRemoves(2))
    }
}
