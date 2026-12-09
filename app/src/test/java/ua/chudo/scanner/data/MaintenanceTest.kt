package ua.chudo.scanner.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** «Технічна перерва» на Android. */
class MaintenanceTest {
    private val json = Json { ignoreUnknownKeys = true }
    private fun parse(body: String) = maintenanceOf(json.decodeFromString<List<Maintenance>>(body))

    @Test
    fun staffSeesPause() {
        val m = parse("""[{"active":true,"message":"До 15:00","since":"2026-12-09T12:00:00Z","bypass":false}]""")!!
        assertTrue(m.blocks)
        assertEquals("До 15:00", m.text)
    }

    @Test
    fun superAdminWorks() {
        assertFalse(parse("""[{"active":true,"message":null,"since":null,"bypass":true}]""")!!.blocks)
    }

    @Test
    fun offAndDefaultText() {
        val off = parse("""[{"active":false,"message":"  ","since":null,"bypass":false}]""")!!
        assertFalse(off.blocks)
        assertEquals(MAINTENANCE_DEFAULT, off.text)
    }

    @Test
    fun emptyAnswerDoesNotBlock() {
        assertNull(parse("[]"))
    }
}
