package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ua.chudo.shared.data.InternetPrice
import ua.chudo.shared.data.internetPrice
import ua.chudo.shared.ui.productPrice
import ua.chudo.shared.core.Price

class InternetPriceTest {
    @Test fun sitePriceWinsOverOneC() {
        assertEquals(InternetPrice(2149.0, 2999.0, 28.34), internetPrice(Price(2149.0, 2999.0, 28.34, "UAH"), 255.0))
        assertEquals(InternetPrice(1599.0), internetPrice(Price(1599.0, 1599.0, 0.0, "UAH"), 2299.0))
    }

    @Test fun oneCOnlyWithoutSitePrice() {
        assertEquals(InternetPrice(500.0), internetPrice(null, 500.0))
        assertEquals(InternetPrice(500.0), internetPrice(Price(0.0, 900.0, 0.0, "UAH"), 500.0))
        assertNull(internetPrice(null, 0.0))
        assertNull(internetPrice(null, null))
    }

    @Test fun writtenLikeSite() {
        assertEquals("2 149 грн", productPrice(2149.0))
        assertEquals("649,50 грн", productPrice(649.5))
    }
}
