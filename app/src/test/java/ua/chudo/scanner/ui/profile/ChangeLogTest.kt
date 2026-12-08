package ua.chudo.scanner.ui.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** «Історія змін» за прототипом. */
class ChangeLogTest {
    @Test fun newestFirstAndCurrentMatchesApp() {
        assertEquals(ua.chudo.scanner.BuildConfig.VERSION_NAME, RELEASES.first().version)
        assertEquals("поточна", releaseNote(RELEASES.first().version, ua.chudo.scanner.BuildConfig.VERSION_NAME))
        assertNull(releaseNote("3.3.92", "3.3.95"))
        assertTrue(RELEASES.all { it.items.isNotEmpty() })
        assertTrue(RELEASES.flatMap { it.items }.none { "1С" in it.second })
    }
}
