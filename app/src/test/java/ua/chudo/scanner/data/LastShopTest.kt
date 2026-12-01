package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Останній магазин підставляється в «Забули пароль?» лише для тієї самої області. */
class LastShopTest {
    @Test fun sameRegionOnly() {
        val entry = shopEntry("odesa", "вул. Генуезька, 5/2, ТРЦ \"Gagarinn Plaza\"")
        assertEquals("вул. Генуезька, 5/2, ТРЦ \"Gagarinn Plaza\"", shopFor(entry, "odesa"))
        assertNull(shopFor(entry, "kyiv"))
        assertNull(shopFor(null, "odesa"))
        assertNull(shopFor("odesa\n", "odesa"))
        assertNull(shopFor("без переносу", "odesa"))
    }
}
