package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.auth.JobTitle
import ua.chudo.shared.ui.APP_VERSION
import ua.chudo.shared.ui.formatPhone
import ua.chudo.shared.ui.initials
import ua.chudo.shared.ui.maskPhone
import ua.chudo.shared.ui.roleLine
import java.io.File

class ProfileTest {
    private fun e(admin: Boolean = false, stockAdmin: Boolean = false, superAdmin: Boolean = false, job: JobTitle? = null) =
        Employee("u", "Олена Коваль", "+380671234567", "odesa", "Дерибасівська 1", "own", true, admin, stockAdmin, superAdmin, jobTitle = job)

    @Test fun roleLikeAndroid() {
        assertEquals("Співробітник", roleLine(e()))
        assertEquals("Заступник · Адмін магазину", roleLine(e(admin = true, job = JobTitle.SENIOR)))
        assertEquals("Адмін залишків", roleLine(e(stockAdmin = true)))
        assertEquals("Адмін мережі", roleLine(e(superAdmin = true)))
    }

    /** Кількість на плитках «Новинки» / «Акції»: типово прихована; вмикає адмін мережі; сам адмін мережі бачить завжди. */
    @Test fun highlightCounts() {
        assertEquals(false, e().seesHighlightCounts)
        assertEquals(false, e(admin = true, stockAdmin = true).seesHighlightCounts)
        assertEquals(true, e().copy(highlightCounts = true).seesHighlightCounts)
        assertEquals(true, e(superAdmin = true).seesHighlightCounts)
    }

    @Test fun phoneAndInitials() {
        assertEquals("+380 67 ••• •• 67", maskPhone(formatPhone("+380671234567")))
        assertEquals("ОК", initials("Олена Коваль"))
        assertEquals("?", initials(" "))
    }

    /** Версія у вебі = versionName Android-застосунку. */
    @Test fun versionMatchesAndroid() {
        val gradle = File("../app/build.gradle.kts").takeIf { it.exists() } ?: File("app/build.gradle.kts")
        assertTrue(gradle.readText().contains("versionName = \"$APP_VERSION\""))
    }
}

class HomeTextTest {
    @org.junit.Test fun homeStampLikeAndroid() {
        // З часом за Києвом — лише на головній (рішення власника 23.12).
        org.junit.Assert.assertEquals("Залишки оновлено 27.11 о 13:51", ua.chudo.shared.data.NetworkAvailability.homeStamp("2026-11-27T11:51:00+00:00", "2026-11-29", 120))
        org.junit.Assert.assertEquals("Залишки оновлено о 13:51", ua.chudo.shared.data.NetworkAvailability.homeStamp("2026-11-27T11:51:00+00:00", "2026-11-27", 120))
    }

    @org.junit.Test fun cartTile() {
        org.junit.Assert.assertEquals("Порожній", ua.chudo.shared.ui.cartDetail(0, null))
        org.junit.Assert.assertEquals("3 шт", ua.chudo.shared.ui.cartDetail(3, null))
    }
}

class ActivityLabelsTest {
    private val now = 1_764_432_000_000L // 2025-11-29T16:00Z
    @org.junit.Test fun daysAndTime() {
        org.junit.Assert.assertEquals("Сьогодні", ua.chudo.shared.ui.activityDay(now, now, 120))
        org.junit.Assert.assertEquals("Учора", ua.chudo.shared.ui.activityDay(now - 86_400_000L, now, 120))
        org.junit.Assert.assertEquals("27.11.2025", ua.chudo.shared.ui.activityDay(now - 2 * 86_400_000L, now, 120))
        org.junit.Assert.assertEquals("18:00", ua.chudo.shared.ui.activityTime(now, 120))
    }

    @org.junit.Test fun stockTime() {
        org.junit.Assert.assertEquals(1_764_244_260_000L, ua.chudo.shared.ui.stockEpoch("2025-11-27T11:51:00+00:00"))
        org.junit.Assert.assertEquals(null, ua.chudo.shared.ui.stockEpoch("вчора"))
    }
}
