package ua.chudo.scanner.ui.profile

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.scanner.ui.theme.ThemeMode

/** Профіль: тема — одна кнопка-значок; дотик дає протилежну до тієї, що зараз на екрані. */
class ThemeToggleTest {
    @Test fun togglesToOppositeOfWhatIsShown() {
        assertEquals(ThemeMode.DARK, nextTheme(darkNow = false))
        assertEquals(ThemeMode.LIGHT, nextTheme(darkNow = true))
    }
}
