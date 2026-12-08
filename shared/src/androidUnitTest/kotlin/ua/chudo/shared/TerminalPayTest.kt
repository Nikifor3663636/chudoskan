package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.ui.TERMINAL_STEPS
import ua.chudo.shared.ui.terminalAmount

/** «Сума для термінала» (веб) за прототипом. */
class TerminalPayTest {
    @Test fun amountAndWord() {
        assertEquals("739" to "гривень", terminalAmount(73_900))
        assertEquals("21" to "гривня", terminalAmount(2_100))
        assertEquals("1 686,50" to "гривні", terminalAmount(168_650))
    }

    @Test fun threeSteps() = assertEquals(3, TERMINAL_STEPS.size)
}
