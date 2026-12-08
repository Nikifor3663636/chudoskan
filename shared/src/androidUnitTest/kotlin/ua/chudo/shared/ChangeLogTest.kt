package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.ui.APP_VERSION
import ua.chudo.shared.ui.RELEASES

/** «Історія змін» (веб): найновіша версія — встановлена. */
class ChangeLogTest {
    @Test fun newestIsCurrent() = assertEquals(APP_VERSION, RELEASES.first().version)
}
