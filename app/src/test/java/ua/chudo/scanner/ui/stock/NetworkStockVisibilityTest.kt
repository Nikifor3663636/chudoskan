package ua.chudo.scanner.ui.stock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.scanner.data.Employee

/** Кожен магазин бачить лише свої залишки; мережу — адмін мережі й адмін залишків. */
class NetworkStockVisibilityTest {
    private val seller = Employee("u", "Олена", "", "odesa", "ЧО 22", "s22", approved = true)

    @Test fun sellerAndShopAdminSeeOnlyOwnStore() {
        assertFalse(seller.seesNetworkStock)
        assertFalse(seller.copy(admin = true).seesNetworkStock)
    }

    @Test fun networkAndStockAdminsSeeEverything() {
        assertTrue(seller.copy(superAdmin = true).seesNetworkStock)
        assertTrue(seller.copy(stockAdmin = true).seesNetworkStock)
    }
}
