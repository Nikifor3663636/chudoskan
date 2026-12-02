package ua.chudo.shared

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.auth.AuthRepository
import ua.chudo.shared.auth.Employee

/** Швидкий старт веб-версії: головний екран одразу зі збереженої анкети, перевірка — у фоні. */
class QuickStartTest {
    private fun saved(e: Employee) = Json.encodeToString(Employee.serializer(), e)
    private val ira = Employee("u1", "Іра", "+380671234567", "odesa", "ЧО 22", "22", approved = true)

    @Test fun approvedProfileOpensAtOnce() = assertEquals("u1", AuthRepository.quickStart(saved(ira), "u1")?.uid)

    @Test fun notForAnotherAccountOrUnapproved() {
        assertNull(AuthRepository.quickStart(saved(ira), "u2"))
        assertNull(AuthRepository.quickStart(saved(ira.copy(approved = false)), "u1"))
        assertNull(AuthRepository.quickStart(null, "u1"))
        assertNull(AuthRepository.quickStart("{битий", "u1"))
    }

    @Test fun temporaryPasswordGoesThroughTheServer() =
        assertNull(AuthRepository.quickStart(saved(ira.copy(mustChangePassword = true)), "u1"))

    @Test fun onlyAccessDenialStopsTheQuickStart() {
        assertFalse(AuthRepository.keepsQuickStart("PERMISSION_DENIED"))
        assertTrue(AuthRepository.keepsQuickStart("HTTP_503"))
        assertTrue(AuthRepository.keepsQuickStart("ENSURE_ROLE_500"))
    }
}
