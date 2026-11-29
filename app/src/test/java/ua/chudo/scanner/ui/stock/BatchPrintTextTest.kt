package ua.chudo.scanner.ui.stock

import org.junit.Assert.assertEquals
import org.junit.Test

/** Кнопка «Друк цінників» не прив'язана до етикеток: формат обирається у вікні друку. */
class BatchPrintTextTest {
    @Test fun nothingChosen() = assertEquals("Друкувати цінники", batchPrintText(0))

    @Test fun plurals() {
        assertEquals("Друкувати · 1 товар", batchPrintText(1))
        assertEquals("Друкувати · 3 товари", batchPrintText(3))
        assertEquals("Друкувати · 5 товарів", batchPrintText(5))
        assertEquals("Друкувати · 12 товарів", batchPrintText(12))
        assertEquals("Друкувати · 21 товар", batchPrintText(21))
    }
}
