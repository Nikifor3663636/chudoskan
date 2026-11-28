package ua.chudo.scanner.ui.profile

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.scanner.data.ActivityKind
import ua.chudo.scanner.data.ShopActivity

class UnreadNotificationsTest {
    private fun event(kind: ActivityKind, time: Long) = ShopActivity(kind, "t", "d", time)

    @Test fun stockUpdateAfterReadLightsTheBell() {
        assertTrue(hasUnreadNotifications(listOf(event(ActivityKind.STOCK, 200)), readAt = 100))
        assertTrue(hasUnreadNotifications(listOf(event(ActivityKind.PRINTER, 200)), readAt = 100))
    }

    @Test fun readOrOlderEventsKeepItDark() {
        assertFalse(hasUnreadNotifications(listOf(event(ActivityKind.STOCK, 100)), readAt = 100))
        assertFalse(hasUnreadNotifications(emptyList(), readAt = 0))
    }

    @Test fun ownScansAndPrintsAreNotNotifications() {
        assertFalse(hasUnreadNotifications(listOf(event(ActivityKind.SCAN, 500), event(ActivityKind.PRINT, 500)), readAt = 0))
    }
}
