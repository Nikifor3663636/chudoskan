package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.data.NetworkAvailability
import ua.chudo.shared.data.StockSearch
import ua.chudo.shared.data.StoreDoc

/** Кожен магазин бачить лише свої залишки; мережу — адмін мережі й адмін залишків. */
class StockVisibilityTest {
    private fun e(admin: Boolean = false, stockAdmin: Boolean = false, superAdmin: Boolean = false) =
        Employee("u", "Олена", "+380671234567", "odesa", "Дерибасівська 1", "own", true, admin, stockAdmin, superAdmin)

    private val stores = mapOf("22" to StoreDoc("ЧО 22", "Одеса", "own"), "23" to StoreDoc("ЧО 23", "Одеса", null))

    @Test fun staffAndShopAdminSeeOnlyOwnStore() {
        for (who in listOf(e(), e(admin = true))) {
            assertFalse(NetworkAvailability.seesNetwork(who))
            assertEquals(listOf("22"), StockSearch.visibleStores(stores, "22", who.seesAllStores).map { it.first })
        }
    }

    @Test fun networkAndStockAdminsSeeEveryStore() {
        for (who in listOf(e(stockAdmin = true), e(superAdmin = true))) {
            assertTrue(NetworkAvailability.seesNetwork(who))
            assertEquals(listOf("22", "23"), StockSearch.visibleStores(stores, "22", who.seesAllStores).map { it.first })
        }
    }
}
