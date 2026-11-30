package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.ui.productCodes
import ua.chudo.shared.ui.productPrice

/** Картка товару на iPhone — ціна й коди як на Android. */
class ProductPartsTest {
    @Test fun priceWithoutZeroKopecks() {
        assertEquals("649 грн", productPrice(649.0))
        assertEquals("1 259,90 грн", productPrice(1259.9))
    }

    @Test fun codesOrder() = assertEquals(
        listOf("Арт. 10954", "Код 1С BOC022446", "5702016911114"),
        productCodes("10954", "5702016911114", "BOC022446"),
    )

    @Test fun emptyCodesSkipped() = assertEquals(listOf("5702016911114"), productCodes("", "5702016911114", null))
}

class GoodsCountTest {
    @org.junit.Test fun plurals() {
        org.junit.Assert.assertEquals("1 товар", ua.chudo.shared.ui.goodsCount(1))
        org.junit.Assert.assertEquals("3 товари", ua.chudo.shared.ui.goodsCount(3))
        org.junit.Assert.assertEquals("12 товарів", ua.chudo.shared.ui.goodsCount(12))
    }
}
