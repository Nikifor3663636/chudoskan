package ua.chudo.scanner.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

/** Адмінка в застосунку: ті самі тексти й стани, що у вебадмінці (web-stock/src/admin.js). */
class AdminTextTest {
    private val now = 1_800_000_000_000L

    @Test fun agoText() {
        assertEquals("1 хв тому", AdminText.ago(10_000))
        assertEquals("5 хв тому", AdminText.ago(5 * 60_000L))
        assertEquals("3 год тому", AdminText.ago(3 * 3_600_000L))
        assertEquals("3 дн тому", AdminText.ago(72 * 3_600_000L))
    }

    @Test fun godexThroughComputer() {
        assertEquals(PrinterLinkKind.OFFLINE, AdminText.printerState("agent", null, null, now).kind)
        val fresh = AgentState(online = true, lastSeen = Date(now - 60_000), queue = 2, lastError = null)
        assertEquals(PrinterLink(PrinterLinkKind.ONLINE, "Онлайн", 2), AdminText.printerState("agent", null, fresh, now))
        val error = AdminText.printerState("agent", null, fresh.copy(lastError = "Немає паперу"), now)
        assertEquals(PrinterLinkKind.ERROR, error.kind)
        assertEquals("Онлайн · Немає паперу", error.text)
        assertTrue(error.broken)
        val stale = AdminText.printerState("agent", null, fresh.copy(lastSeen = Date(now - 10 * 60_000L)), now)
        assertEquals(PrinterLinkKind.OFFLINE, stale.kind)
        assertEquals("Офлайн · 10 хв тому", stale.text)
    }

    @Test fun networkPrinterIsNeverBroken() {
        val s = AdminText.printerState("tcp", Date(now - 2 * 3_600_000L), null, now)
        assertEquals("Друкував 2 год тому", s.text)
        assertEquals(false, s.broken)
    }

    @Test fun staleStock() {
        // 2026-11-30 14:00 Київ = 12:00 UTC
        val shopNoon = 1_796_040_000_000L
        assertEquals(false, AdminText.stockStale(null, shopNoon))
        assertEquals(false, AdminText.stockStale(Date(shopNoon - 4 * 3_600_000L), shopNoon))
        // 2026-11-29 23:30 Київ — учорашній день магазину, хоча минуло менше доби
        assertEquals(true, AdminText.stockStale(Date(shopNoon - 14 * 3_600_000L - 30 * 60_000L), shopNoon))
        assertEquals(true, AdminText.stockStale(Date(shopNoon - 3 * 86_400_000L), shopNoon))
    }

    @Test fun shopShortName() {
        assertEquals("ЧО 22 Одеса", AdminText.shopShort("ЧО 22 Одеса · ТРЦ Gagarin Plaza"))
        assertEquals("", AdminText.shopShort(null))
    }

    @Test fun auditDetails() {
        fun d(s: String) = AdminText.detailsText(Json.parseToJsonElement(s))
        assertEquals("ok", d("""{"text":"ok"}"""))
        assertEquals("увімкнено для всієї мережі", d("""{"enforce_all":true}"""))
        assertEquals("вимкнено · Київ", d("""{"on":false,"text":"Київ"}"""))
        assertEquals("Друк цінника: дозволено", d("""{"perm":"print_single","allowed":true}"""))
        assertEquals("Друк цінника: як у посади", d("""{"perm":"print_single","allowed":null}"""))
        assertEquals("Керівництво: так, журнал магазину: ні", d("""{"leadership":true,"audit_access":false}"""))
        assertEquals("«Іван» → «Іван Петренко»", d("""{"from":"Іван","to":"Іван Петренко"}"""))
        assertEquals("", AdminText.detailsText(null))
        assertEquals("Змінено ПІБ", AdminText.auditTitle("staff.name"))
        assertEquals("Дозволено придумати новий пароль", AdminText.auditTitle("passwordResetAllow"))
        assertEquals("custom", AdminText.auditTitle("custom"))
    }

    @Test fun quantities() {
        assertEquals("3", AdminText.qty(3.0))
        assertEquals("2,5", AdminText.qty(2.5))
        assertEquals(5.5, AdminProduct("1", "", "", "", mapOf("01" to 3.0, "02" to 2.5)).total, 0.0)
    }
}
