package ua.chudo.scanner.ui.orders

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.scanner.data.OrderLine
import ua.chudo.scanner.data.OrderStage

/** Картка замовлення за прототипом: кнопка за етапом і смужка фото «+N». */
class OrderCardTest {
    @Test fun actionByStage() {
        assertEquals("Почати збирання", orderAction(OrderStage.NEW))
        assertEquals("Продовжити збирання", orderAction(OrderStage.PICKING))
        assertEquals("Видати покупцю", orderAction(OrderStage.READY))
    }

    @Test fun photoStrip() {
        val lines = (1..6).map { OrderLine("$it", "Товар $it", 1) }
        assertEquals(3 to 3, orderPhotoStrip(lines).let { it.first.size to it.second })
        assertEquals(4 to 0, orderPhotoStrip(lines.take(4)).let { it.first.size to it.second })
    }
}

/** Підказка на екрані збирання, як у прототипі. */
class PickHintTest {
    @org.junit.Test fun hint() = org.junit.Assert.assertEquals(
        "Скан додає одну штуку до потрібного рядка. Зайвий товар не рахується.", PICK_HINT,
    )
}
