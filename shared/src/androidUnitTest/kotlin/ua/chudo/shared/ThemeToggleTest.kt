package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.data.ThemePreference
import ua.chudo.shared.ui.nextTheme

/** Профіль (веб): тема — одна кнопка-значок; дотик дає протилежну до тієї, що зараз на екрані. */
class ThemeToggleTest {
    @Test fun togglesToOppositeOfWhatIsShown() {
        assertEquals(ThemePreference.DARK, nextTheme(darkNow = false))
        assertEquals(ThemePreference.LIGHT, nextTheme(darkNow = true))
    }
}
