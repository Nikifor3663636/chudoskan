package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.ActivityKind
import ua.chudo.shared.data.ShopActivity
import ua.chudo.shared.data.hasUnreadNotifications
import ua.chudo.shared.data.notificationEvents

/** Дзвіночок на iPhone — як на Android: червона точка лише для залишків і принтерів, новіших за «Прочитати всі». */
class ActivityTest {
    private val scan = ShopActivity(ActivityKind.SCAN, "Штрихкод відскановано", "4820000000103", 100)
    private val stock = ShopActivity(ActivityKind.STOCK, "Залишки оновлено", "", 200)

    @Test fun notificationsAreStockAndPrinters() = assertEquals(listOf(stock), notificationEvents(listOf(scan, stock)))

    @Test fun redDotUntilReadAll() {
        assertTrue(hasUnreadNotifications(listOf(scan, stock), readAt = 150))
        assertFalse(hasUnreadNotifications(listOf(scan, stock), readAt = 250))
        assertFalse(hasUnreadNotifications(listOf(scan), readAt = 0))
    }
}
