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
}
