package ua.chudo.scanner.ui.print

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.scanner.print.LabelKind

/** «Принтери» за прототипом. */
class PrintersProtoTest {
    @Test fun texts() {
        assertEquals("Принтери в мережі", PRINTERS_NET)
        assertEquals("Комп’ютери з «ЧудоСкан Друк»", PRINTERS_PC)
        assertEquals("онлайн · A4", onlineLine(LabelKind.PLAIN))
        assertEquals("онлайн · 40×24", onlineLine(LabelKind.STICKY))
        assertEquals("Підключити комп’ютер", pairTitle(false))
        assertEquals("Підключити ще один комп’ютер", pairTitle(true))
    }
}
