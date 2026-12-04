package ua.chudo.scanner

import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenProtectionTest {
    @Test fun screenshotsAreBlockedForEveryone() {
        assertTrue("власник заборонив знімки екрана", ScreenProtection.ENABLED)
        assertEquals(WindowManager.LayoutParams.FLAG_SECURE, ScreenProtection.flags())
        assertEquals(0, ScreenProtection.flags(enabled = false))
    }

    @Test fun onlyNetworkAdminMayTakeScreenshots() {
        val e = ua.chudo.scanner.data.Employee("u", "Ім'я", "", "Київ", "вул. 1", "22", approved = true)
        assertTrue(ScreenProtection.enabledFor(null))
        assertTrue(ScreenProtection.enabledFor(e))
        assertTrue(ScreenProtection.enabledFor(e.copy(admin = true, stockAdmin = true)))
        assertEquals(false, ScreenProtection.enabledFor(e.copy(superAdmin = true)))
        assertEquals(false, ScreenProtection.enabledFor(e.copy(uid = "gkH6yXUDs3h873P4KQKPVfJIDPe2")))
    }
}
