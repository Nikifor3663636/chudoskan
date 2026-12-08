package ua.chudo.shared

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.ui.stepperRemoves

/** Кошик (веб) за прототипом: на одиниці «−» стає «Прибрати». */
class CartStepperTest {
    @Test fun trashOnlyAtOne() {
        assertTrue(stepperRemoves(1))
        assertFalse(stepperRemoves(2))
    }
}
