package ua.chudo.shared

import ua.chudo.shared.auth.PriceBounds
import ua.chudo.shared.auth.PriceRange
import org.junit.Assert.assertEquals
import org.junit.Test

class PriceRangeTest {
    private val all = 105..18305

    @Test fun fromFields() {
        assertEquals(PriceRange(300, 1000), PriceRange.of("300", "1000", all))
        assertEquals(PriceRange(300, 1000), PriceRange.of("1000", "300", all))
        assertEquals(PriceRange(), PriceRange.of("105", "18305", all))
        assertEquals(PriceRange(), PriceRange.of("", "", all))
        assertEquals(PriceRange(to = 500), PriceRange.of("1", "500", all))
        assertEquals(PriceRange(from = 500), PriceRange.of("500", "999999", all))
    }

    @Test fun labels() {
        assertEquals(listOf("Ціна", "від 300 ₴", "до 500 ₴", "300–500 ₴"),
            listOf(PriceRange(), PriceRange(from = 300), PriceRange(to = 500), PriceRange(300, 500)).map { it.label })
    }

    @Test fun bounds() {
        assertEquals(104..18306, PriceBounds(104.5, 18305.01).whole())
        assertEquals(null, PriceBounds().whole())
        assertEquals(null, PriceBounds(100.0, 100.0).whole())
    }
}
