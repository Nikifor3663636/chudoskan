package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Ціна на сайті з товару копії сайту — для «Залишків», коли ціни магазину немає. */
class SiteFinalPriceTest {
    @Test fun finalPriceFromSummary() {
        val s = """{"id":1,"price_range":{"minimum_price":{"regular_price":{"value":2599,"currency":"UAH"},"final_price":{"value":1999.5,"currency":"UAH"}}}}"""
        assertEquals(1999.5, siteFinalPrice(s)!!, 0.001)
    }

    @Test fun noPriceOrZero() {
        assertNull(siteFinalPrice("""{"id":2}"""))
        assertNull(siteFinalPrice("""{"price_range":{"minimum_price":{"final_price":{"value":0,"currency":"UAH"}}}}"""))
    }
}
