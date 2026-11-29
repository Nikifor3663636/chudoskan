package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.data.NetworkAvailability
import ua.chudo.shared.data.StockInfo
import ua.chudo.shared.data.StockSearch
import ua.chudo.shared.data.StoreDoc
import ua.chudo.shared.data.groupThousands
import ua.chudo.shared.ui.stockBannerDetails
import ua.chudo.shared.ui.storeCountLine

class StockOverviewTest {
    @Test fun updatedTitleLikeAndroid() {
        // 11:51 UTC = 13:51 за Києвом узимку.
        assertEquals("Оновлено 27.11 о 13:51", NetworkAvailability.updatedTitle("2026-11-27T11:51:00+00:00", "2026-11-29", 120))
        assertEquals("Оновлено сьогодні о 13:51", NetworkAvailability.updatedTitle("2026-11-27T11:51:00+00:00", "2026-11-27", 120))
        assertEquals("Залишки ще не завантажено", NetworkAvailability.updatedTitle(null, "2026-11-27", 120))
    }

    @Test fun bannerDetails() {
        assertEquals("21 944", groupThousands(21944))
        assertEquals(
            "21 944 товарів · 46 магазинів · завантажив(ла) Вакаренко Микита",
            stockBannerDetails(StockInfo("2026-11-27T11:51:00+00:00", "Вакаренко Микита", 21944, 46), 0),
        )
        assertEquals("3 магазинів", stockBannerDetails(null, 3))
    }

    @Test fun storeCount() {
        assertEquals("Товарів: 100 — найбільші залишки", storeCountLine(100))
        assertEquals("Товарів: 12", storeCountLine(12))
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
