package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.core.ShopAvailability
import ua.chudo.shared.ui.cartMessage
import ua.chudo.shared.ui.promoLines
import ua.chudo.shared.ui.shopsOrdered

class ProductCardTest {
    @Test fun promoEndAndDifferentPrice() {
        assertEquals(listOf("Акція діє до 30.11 включно", "Акція · 499 грн"), promoLines("30.11", 499.0, 649.0))
        // Ціна акції вже на сайті — другий рядок не дублюємо.
        assertEquals(listOf("Акція діє до 30.11 включно"), promoLines("30.11", 499.0, 499.0))
        assertEquals(emptyList<String>(), promoLines(null, null, 499.0))
    }

    @Test fun ownShopFirstThenAvailable() {
        val shops = listOf(
            ShopAvailability("пр. Шевченка, 1", false),
            ShopAvailability("вул. Генуезька, 5/2", false),
            ShopAvailability("вул. Балківська, 10", true),
        )
        val (ordered, mine) = shopsOrdered(shops, "Вул. Генуезька, 5/2")
        assertEquals(listOf("вул. Генуезька, 5/2", "вул. Балківська, 10", "пр. Шевченка, 1"), ordered.map { it.address })
        assertEquals(setOf(shops[1]), mine)
    }

    @Test fun cartSnackbar() {
        assertEquals("Додано до кошика", cartMessage(1))
        assertEquals("У кошику 3 шт", cartMessage(3))
    }
}
