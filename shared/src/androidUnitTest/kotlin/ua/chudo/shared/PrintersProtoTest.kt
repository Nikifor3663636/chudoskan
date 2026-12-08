package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.ui.PRINTERS_NET
import ua.chudo.shared.ui.PRINTERS_PC
import ua.chudo.shared.ui.pairTitle

/** «Принтери» (веб) за прототипом. */
class PrintersProtoTest {
    @Test fun texts() {
        assertEquals("Принтери в мережі", PRINTERS_NET)
        assertEquals("Комп’ютери з «ЧудоСкан Друк»", PRINTERS_PC)
        assertEquals("Підключити комп’ютер", pairTitle(false))
    }
}
