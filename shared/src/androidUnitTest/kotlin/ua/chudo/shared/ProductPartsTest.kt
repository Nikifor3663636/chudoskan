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

    // Під назвою — лише артикул; код 1С і штрихкод — тільки на цінниках.
    @Test fun onlyArticleUnderName() = assertEquals(listOf("Арт. 10954"), productCodes("10954", "5702016911114", "BOC022446"))

    @Test fun noArticleNoCodes() = assertEquals(emptyList<String>(), productCodes("", "5702016911114", "BOC022446"))

    @Test fun articleWithoutPhotoName() = assertEquals(listOf("Арт. 42233"), productCodes("42233, BOC354839.jpg", null, null))
}

class GoodsCountTest {
    @org.junit.Test fun plurals() {
        org.junit.Assert.assertEquals("1 товар", ua.chudo.shared.ui.goodsCount(1))
        org.junit.Assert.assertEquals("3 товари", ua.chudo.shared.ui.goodsCount(3))
        org.junit.Assert.assertEquals("12 товарів", ua.chudo.shared.ui.goodsCount(12))
    }
}

class OwnStockTextTest {
    @Test fun simpleAvailability() {
        assertEquals("Є в наявності", ua.chudo.shared.ui.ownStockText(ua.chudo.shared.data.StockLevel.OK))
        assertEquals("Є в наявності", ua.chudo.shared.ui.ownStockText(ua.chudo.shared.data.StockLevel.LOW))
        assertEquals("Немає в наявності", ua.chudo.shared.ui.ownStockText(ua.chudo.shared.data.StockLevel.NONE))
    }
}
