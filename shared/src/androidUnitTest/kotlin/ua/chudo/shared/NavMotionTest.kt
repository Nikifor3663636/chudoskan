package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.ui.NavMotion
import ua.chudo.shared.ui.navMotion

/** Переходи між екранами (веб) за прототипом. */
class NavMotionTest {
    @Test fun direction() {
        assertEquals(NavMotion.FADE, navMotion(1, 2, bothTabs = true))
        assertEquals(NavMotion.PUSH, navMotion(1, 2, bothTabs = false))
        assertEquals(NavMotion.POP, navMotion(3, 2, bothTabs = false))
        assertEquals(NavMotion.FADE, navMotion(2, 2, bothTabs = false))
    }
}
