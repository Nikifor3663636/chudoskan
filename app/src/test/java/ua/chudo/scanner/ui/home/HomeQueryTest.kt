package ua.chudo.scanner.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeQueryTest {
    @Test fun trimsQuery() = assertEquals("LEGO 10954", homeQuery("  LEGO 10954 "))

    @Test fun emptyOrSpacesDoNotSearch() {
        assertNull(homeQuery(""))
        assertNull(homeQuery("   "))
    }
}
