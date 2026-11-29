package ua.chudo.shared

import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.ui.ADMIN_URL

/** «Адміністрування мережі» й «Завантажити звіт 1С» у вебі ведуть у вебадмінку (/stock/). */
class AdminLinksTest {
    @Test fun adminPage() = assertTrue(ADMIN_URL.startsWith("https://") && ADMIN_URL.endsWith("/stock/"))
}
