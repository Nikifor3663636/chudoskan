package ua.chudo.shared

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import ua.chudo.shared.data.MAINTENANCE_DEFAULT
import ua.chudo.shared.data.parseMaintenance

/** «Технічна перерва» у веб-версії й на iPhone. */
class MaintenanceTest {
    @Test
    fun activeForStaff() {
        val m = parseMaintenance("""[{"active":true,"message":"До 15:00","since":"2026-12-09T12:00:00Z","bypass":false}]""")!!
        assertTrue(m.blocks)
        assertEquals("До 15:00", m.text)
    }

    @Test
    fun superAdminWorks() {
        assertFalse(parseMaintenance("""[{"active":true,"message":null,"since":null,"bypass":true}]""")!!.blocks)
    }

    @Test
    fun offAndDefaultText() {
        val off = parseMaintenance("""[{"active":false,"message":null,"since":null,"bypass":false}]""")!!
        assertFalse(off.blocks)
        assertEquals(MAINTENANCE_DEFAULT, off.text)
    }

    @Test
    fun unknownAnswerDoesNotBlock() {
        assertNull(parseMaintenance("[]"))
        assertNull(parseMaintenance("""{"message":"function not found"}"""))
        assertNull(parseMaintenance("не json"))
    }
}
