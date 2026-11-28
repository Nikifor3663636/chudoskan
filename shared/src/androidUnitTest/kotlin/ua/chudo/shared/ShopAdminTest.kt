package ua.chudo.shared

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.AdminLogEntry
import ua.chudo.shared.data.ShopAdminRules
import ua.chudo.shared.data.StaffAction
import ua.chudo.shared.data.StaffMember

class ShopAdminTest {
    private fun m(uid: String, name: String, approved: Boolean, shop: String = "s1", admin: Boolean = false, superAdmin: Boolean = false) =
        StaffMember(uid, name, "+380671234567", shop, "Дерибасівська 1", approved, admin, superAdmin)

    @Test fun actionsForPendingApprovedSelfAndNetworkAdmin() {
        assertEquals(listOf(StaffAction.APPROVE), ShopAdminRules.actions(m("a", "А", approved = false), "me"))
        assertEquals(listOf(StaffAction.MAKE_ADMIN, StaffAction.DISABLE), ShopAdminRules.actions(m("a", "А", approved = true), "me"))
        assertEquals(listOf(StaffAction.REMOVE_ADMIN, StaffAction.DISABLE), ShopAdminRules.actions(m("a", "А", approved = true, admin = true), "me"))
        assertTrue(ShopAdminRules.actions(m("me", "Я", approved = true), "me").isEmpty())
        assertTrue(ShopAdminRules.actions(m("b", "Б", approved = true, superAdmin = true), "me").isEmpty())
        // Відхилений (без магазину) — не заявка, дій немає.
        assertTrue(ShopAdminRules.actions(m("c", "В", approved = false, shop = ""), "me").isEmpty())
    }

    @Test fun updateColumns() {
        val u = ShopAdminRules.update(StaffAction.DISABLE, "me")
        assertEquals("false", u["approved"]!!.jsonPrimitive.content)
        assertEquals("false", u["admin"]!!.jsonPrimitive.content)
        assertEquals("me", u["approved_by"]!!.jsonPrimitive.content)
        assertEquals("true", ShopAdminRules.update(StaffAction.APPROVE, "me")["approved"]!!.jsonPrimitive.content)
    }

    @Test fun pendingFirstThenUkrainianAlphabet() {
        val list = ShopAdminRules.sorted(listOf(m("1", "Петро", true), m("2", "Іра", true), m("3", "Яна", false), m("4", "Ганна", true)))
        assertEquals(listOf("Яна", "Ганна", "Іра", "Петро"), list.map { it.name })
    }

    @Test fun logLines() {
        val names = mapOf("a" to "Олена Коваль", "b" to "Денис Т.")
        val l = ShopAdminRules.logLine(AdminLogEntry("a", "approve", "b", "", null), names)
        assertEquals("Підтверджено анкету", l.title)
        assertEquals("Олена Коваль → Денис Т.", l.detail)
        val j = ShopAdminRules.logLine(AdminLogEntry("x", "jobTitle", "b", "Продавець", null), names)
        assertEquals("Адмін мережі → Денис Т. · Продавець", j.detail)
        assertEquals("custom", ShopAdminRules.logLine(AdminLogEntry("a", "custom", "", "", null), names).title)
    }

    @Test fun logDetailsAndResetErrors() {
        assertEquals("Продавець", ShopAdminRules.detailsText(buildJsonObject { put("text", "Продавець") }))
        assertEquals("", ShopAdminRules.detailsText(JsonNull))
        assertEquals("", ShopAdminRules.detailsText(null))
        assertTrue(ShopAdminRules.resetError(400, "no_employee").contains("Відхиліть"))
        assertTrue(ShopAdminRules.resetError(403, null).contains("Немає прав"))
    }
}
