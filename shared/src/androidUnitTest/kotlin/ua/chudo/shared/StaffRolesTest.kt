package ua.chudo.shared

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.ui.managesStaff
import ua.chudo.shared.ui.resetsPasswords

/** «Мій магазин» (анкети) — лише адмін мережі; паролі свого магазину скидає й адмін магазину. */
class StaffRolesTest {
    private val e = Employee("u", "Ім'я", "+380671234567", "Одеса", "ЧО 22", "22", approved = true)

    @Test fun onlyNetworkAdminManagesStaff() {
        assertFalse(managesStaff(e))
        assertFalse(managesStaff(e.copy(admin = true)))
        assertFalse(managesStaff(e.copy(admin = true, stockAdmin = true)))
        assertTrue(managesStaff(e.copy(superAdmin = true)))
    }

    @Test fun shopAdminResetsPasswords() {
        assertFalse(resetsPasswords(e))
        assertFalse(resetsPasswords(e.copy(stockAdmin = true)))
        assertTrue(resetsPasswords(e.copy(admin = true)))
        assertTrue(resetsPasswords(e.copy(superAdmin = true)))
    }
}
