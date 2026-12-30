package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ua.chudo.shared.auth.ProductHighlight

class HighlightPriceTest {
    private fun item(price: Double?, old: Double?) = ProductHighlight(kind = "new", barcode = "", article = "A", name = "Т", sitePrice = price, siteOldPrice = old)

    @Test fun discountAsOnSite() {
        assertEquals(3895.0, item(3199.0, 3895.0).oldPrice!!, 0.0)
        assertEquals(17, item(3199.0, 3895.0).discount.toInt())
    }

    @Test fun noDiscount() {
        for (p in listOf(item(1045.0, null), item(1045.0, 1045.0), item(1045.0, 900.0), item(null, 900.0), item(null, null))) {
            assertNull(p.oldPrice)
            assertEquals(0.0, p.discount, 0.0)
        }
    }
}
