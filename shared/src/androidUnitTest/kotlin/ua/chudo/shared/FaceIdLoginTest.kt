package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.ui.faceIdWho
import ua.chudo.shared.ui.formatPhone

/** Вхід з Face ID на вебі: показуємо, хто входить. */
class FaceIdLoginTest {
    private val e = Employee("u", "Олена К.", "+380671234567", "Одеса", "ЧО 22 Одеса", "22", approved = true)

    @Test fun namePhoneShop() {
        assertEquals(listOf("Олена К.", formatPhone("+380671234567"), "ЧО 22 Одеса"), faceIdWho(e))
    }

    @Test fun skipsBlank() {
        assertEquals(listOf("ЧО 22 Одеса"), faceIdWho(e.copy(name = "", phone = "")))
    }
}
