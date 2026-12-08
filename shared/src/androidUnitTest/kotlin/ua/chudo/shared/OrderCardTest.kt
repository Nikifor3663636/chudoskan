package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.data.OrderStage
import ua.chudo.shared.ui.orderAction

/** Картка замовлення (веб) за прототипом: кнопка за етапом. */
class OrderCardTest {
    @Test fun actionByStage() {
        assertEquals("Почати збирання", orderAction(OrderStage.NEW))
        assertEquals("Продовжити збирання", orderAction(OrderStage.PICKING))
        assertEquals("Видати покупцю", orderAction(OrderStage.READY))
    }
}
