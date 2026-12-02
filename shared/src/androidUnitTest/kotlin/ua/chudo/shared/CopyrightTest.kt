package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.ui.copyrightLine
import ua.chudo.shared.ui.kyivYear

/** «© 2026 ЧудоСкан. Усі права захищено.» внизу входу й «Профілю» веб-версії. */
class CopyrightTest {
    @Test fun text() = assertEquals("© 2026 ЧудоСкан. Усі права захищено.", copyrightLine(2026))

    @Test fun yearByKyivTime() {
        assertEquals(2026, kyivYear(1_796_212_800_000L)) // 2026-12-02 12:00 UTC
        assertEquals(1970, kyivYear(0))
        assertEquals(2024, kyivYear(1_709_164_800_000L)) // 2024-02-29 00:00 UTC
        assertEquals(2027, kyivYear(1_798_758_000_000L)) // 2026-12-31 23:00 UTC = 01:00 1 січня в Києві
        assertEquals(2026, kyivYear(1_798_754_340_000L)) // 2026-12-31 21:59 UTC = 23:59 у Києві
    }
}
