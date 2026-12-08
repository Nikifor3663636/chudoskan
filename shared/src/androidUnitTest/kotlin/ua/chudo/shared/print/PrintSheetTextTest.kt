package ua.chudo.shared.print

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import ua.chudo.shared.core.Price
import ua.chudo.shared.core.ProductDetails
import ua.chudo.shared.data.NetAvailability
import ua.chudo.shared.data.NetItem
import ua.chudo.shared.ui.PhoneTemplates
import ua.chudo.shared.ui.orientationNote
import ua.chudo.shared.ui.printButtonText
import ua.chudo.shared.ui.productTag

/** Вікно друку на iPhone — ті самі підписи й дані цінника, що на Android. */
class PrintSheetTextTest {
    @Test fun buttonPlurals() {
        assertEquals("Друкувати 1 цінник", printButtonText(1))
        assertEquals("Друкувати 3 цінники", printButtonText(3))
        assertEquals("Друкувати 20 цінників", printButtonText(20))
        assertEquals("Друкувати 21 цінник", printButtonText(21))
    }

    @Test fun sheetCapacity() {
        assertEquals("Альбомна: 20 на аркуш", orientationNote(Template.TAG_68x38, true))
        assertEquals("Книжна: 21 на аркуш", orientationNote(Template.TAG_68x38, false))
    }

    @Test fun phoneOnlyA4() = assertFalse(Template.LABEL_40x24 in PhoneTemplates)

    @Test fun productTagTakesCodesFrom1C() {
        val p = ProductDetails(
            id = 1, article = "10954", name = "LEGO Duplo Потяг", urlKey = "lego", urlSuffix = ".html",
            stock = ua.chudo.shared.core.StockStatus.IN_STOCK, onlyXLeft = null,
            price = Price(649.0, 969.0, 33.0, "UAH"), images = emptyList(), description = "", categories = emptyList(),
        )
        val net = NetAvailability("5702016911114", NetItem("Duplo", "BOC022446", "10954, BOC022446.jpg", emptyMap()), "22", 3.0, emptyList(), null, null)
        val t = productTag(p, net, "5702016911114", storePrice = 599.0)
        assertEquals("LEGO Duplo Потяг", t.name)
        // Ціна — магазину; на сайті акція, звичайна ціна сайту вища — вона закреслена (акційний цінник).
        assertEquals("599", t.price)
        assertEquals("969", t.oldPrice)
        assertEquals("BOC022446", t.code)
        assertEquals("10954", t.article)
        assertEquals("5702016911114", t.barcode)
    }
}
