package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

/** Адмін мережі в застосунку: входи співробітника, ПІБ і галочки мережі — як у вебадмінці. */
class StaffLoginsTest {
    @Test fun loginLine() {
        val e = LoginEvent(Date(0), "session.app", "203.0.113.7", "iPhone · iOS 18.1 · Safari 18")
        assertEquals("ЧАС · IP 203.0.113.7 · iPhone · iOS 18.1 · Safari 18", StaffLogins.line(e) { "ЧАС" })
        assertEquals("ЧАС", StaffLogins.line(LoginEvent(Date(0), "session.allowed", null, " ")) { "ЧАС" })
        assertEquals("", StaffLogins.line(LoginEvent(null, "session.web", "", null)) { "ЧАС" })
    }

    @Test fun titlesForEveryLoginKind() {
        StaffLogins.ACTIONS.forEach { assertTrue(it, StaffLogins.title(it) != it) }
        assertEquals("Вхід з iPhone / вебу", StaffLogins.title("session.app"))
        assertEquals("print.queued", StaffLogins.title("print.queued"))
    }

    @Test fun staffName() {
        assertEquals("Петренко Ольга Іванівна", StaffLogins.cleanName("  Петренко   Ольга\tІванівна "))
        assertNull(StaffLogins.nameError("Петренко Ольга"))
        assertEquals("Введіть прізвище та ім’я.", StaffLogins.nameError("  "))
        assertEquals("Задовге ПІБ — до 200 символів.", StaffLogins.nameError("я".repeat(201)))
    }

    @Test fun networkSettingsMatchServer() {
        assertEquals("store_prices_setting", NetworkSetting.STORE_PRICES.read)
        assertEquals("set_store_prices_visible", NetworkSetting.STORE_PRICES.write)
        assertEquals("set_stock_counts_visible", NetworkSetting.STOCK_COUNTS.write)
        assertTrue(NetworkSetting.STORE_PRICES.text(false).contains("лише ціну інтернет-магазину"))
    }
}
