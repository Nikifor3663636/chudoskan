package ua.chudo.shared.print

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.ui.labelButtonText
import ua.chudo.shared.ui.promoNote
import ua.chudo.shared.ui.sheetNote

/** Підписи вікна друку — як на Android 3.3.28. */
class PrintSheetLayoutTest {
    @Test fun sheetLine() {
        assertEquals("2 на аркуші A4, книжна · 1 аркуш", sheetNote(2, false, 1))
        assertEquals("20 на аркуші A4, альбомна · 3 аркуші", sheetNote(20, true, 3))
        assertEquals("21 на аркуші A4, книжна · 5 аркушів", sheetNote(21, false, 5))
    }

    @Test fun promoSubtitle() {
        assertEquals("Стара ціна 3 499 грн закреслена · жовтий папір", promoNote("3 499"))
        assertEquals("Стара ціна буде закреслена · жовтий папір", promoNote(""))
    }

    @Test fun labels() {
        assertEquals("Друкувати 1 етикетку", labelButtonText(1))
        assertEquals("Друкувати 5 етикеток", labelButtonText(5))
    }
}
