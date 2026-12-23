package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.data.NetworkAvailability
import ua.chudo.shared.data.StockSearch
import ua.chudo.shared.data.StoreDoc
import ua.chudo.shared.data.groupThousands

class StockOverviewTest {
    @Test fun updatedTitleWithTime() {
        // З часом за Києвом (рішення власника 23.12); іншого дня — ще й дата.
        assertEquals("Залишки оновлено 27.11 о 13:51", NetworkAvailability.updatedTitle("2026-11-27T11:51:00+00:00", "2026-11-29", 120))
        assertEquals("Залишки оновлено о 13:51", NetworkAvailability.updatedTitle("2026-11-27T11:51:00+00:00", "2026-11-27", 120))
        assertEquals("Залишки ще не завантажено", NetworkAvailability.updatedTitle(null, "2026-11-27", 120))
        assertEquals("21 944", groupThousands(21944))
    }

    @Test fun stockScreenHasNoUpdatedLine() {
        // «Залишки оновлено» з часом — лише на головній (рішення власника 23.12).
        val src = listOf(java.io.File("src/commonMain/kotlin/ua/chudo/shared/ui/StockScreen.kt"), java.io.File("shared/src/commonMain/kotlin/ua/chudo/shared/ui/StockScreen.kt"))
            .first { it.isFile }.readText()
        org.junit.Assert.assertFalse(src.contains("updatedTitle(") || src.contains("homeStamp("))
    }

    @Test fun storesOwnThenOwnCityThenByCity() {
        val stores = mapOf(
            "5" to StoreDoc("ЧО 5", "Київ", null),
            "30" to StoreDoc("ЧО 30", "Одеса", null),
            "22" to StoreDoc("ЧО 22", "Одеса", "own"),
            "3" to StoreDoc("ЧО 3", "Вінниця", null),
        )
        assertEquals(listOf("22", "30", "3", "5"), StockSearch.visibleStores(stores, "22", seesAll = true).map { it.first })
    }
}
