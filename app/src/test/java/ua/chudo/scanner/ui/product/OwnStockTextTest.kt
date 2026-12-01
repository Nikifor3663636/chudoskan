package ua.chudo.scanner.ui.product

import org.junit.Assert.assertEquals
import org.junit.Test

class OwnStockTextTest {
    @Test fun simpleAvailability() {
        assertEquals("Є в наявності", ownStockText(StockLevel.OK))
        assertEquals("Є в наявності", ownStockText(StockLevel.LOW))
        assertEquals("Немає в наявності", ownStockText(StockLevel.NONE))
    }
}
