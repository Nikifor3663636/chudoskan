package ua.chudo.scanner.ui.cart

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.scanner.data.terminalAmount

/** «Сума для термінала» за прототипом: велика сума словами й три кроки. */
class TerminalPayTest {
    @Test fun amountAndWord() {
        assertEquals("739" to "гривень", terminalAmount(73_900))
        assertEquals("1" to "гривня", terminalAmount(100))
        assertEquals("22" to "гривні", terminalAmount(2_200))
        assertEquals("12" to "гривень", terminalAmount(1_200))
        assertEquals("1 686,50" to "гривні", terminalAmount(168_650))
    }

    @Test fun threeSteps() = assertEquals(3, TERMINAL_STEPS.size)
}
