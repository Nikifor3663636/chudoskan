package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Швидкий запуск Android: головний екран одразу зі збереженої анкети, перевірки — у фоні. */
class QuickStartTest {
    private val ira = Employee("u1", "Іра", "+380671234567", "odesa", "ЧО 22", "22", approved = true, admin = true, jobTitle = JobTitle.SENIOR)

    @Test fun roundTrip() = assertEquals(ira, QuickStart.decode(QuickStart.encode(ira), "u1"))

    @Test fun onlyTheSameApprovedAccount() {
        assertNull(QuickStart.decode(QuickStart.encode(ira), "u2"))
        assertNull(QuickStart.decode(QuickStart.encode(ira.copy(approved = false)), "u1"))
        assertNull(QuickStart.decode(QuickStart.encode(ira.copy(mustChangePassword = true)), "u1"))
        assertNull(QuickStart.decode(QuickStart.encode(ira.copy(shopId = "")), "u1"))
        assertNull(QuickStart.decode(null, "u1"))
        assertNull(QuickStart.decode("{битий", "u1"))
    }

    @Test fun temporaryFailureKeepsTheAppOpen() {
        assertTrue(QuickStart.keep(AuthState.Ready(ira), AuthState.Failed("мережа")))
        assertFalse(QuickStart.keep(AuthState.Ready(ira), AuthState.Pending(ira)))
        assertFalse(QuickStart.keep(AuthState.Ready(ira), AuthState.DeviceBlocked))
        assertFalse(QuickStart.keep(AuthState.Loading, AuthState.Failed("мережа")))
    }
}
