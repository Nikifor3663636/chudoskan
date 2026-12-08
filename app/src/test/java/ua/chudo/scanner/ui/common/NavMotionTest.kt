package ua.chudo.scanner.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test

/** Переходи між екранами за прототипом. */
class NavMotionTest {
    private val tabs = setOf("home", "catalog", "stock", "profile")

    @Test fun tabsFadeOthersPush() {
        assertEquals(NavMotion.FADE, navMotion("home", "stock", tabs))
        assertEquals(NavMotion.PUSH, navMotion("home", "orders", tabs))
        assertEquals(NavMotion.PUSH, navMotion("cart", "home", tabs))
        assertEquals(NavMotion.PUSH, navMotion(null, "home", tabs))
    }
}
