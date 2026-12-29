package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.core.Price
import ua.chudo.shared.core.ProductSummary
import ua.chudo.shared.core.StockStatus
import ua.chudo.shared.ui.articleSitePrice
import ua.chudo.shared.ui.exactSitePrice
import ua.chudo.shared.ui.needsSitePrice

/** «Залишки»: у кожного рядка — ціна магазину, а без неї — ціна сайту (за артикулом чи штрихкодом). */
class StockPricesAllTest {
    private fun p(article: String?, price: Double?, exact: Boolean = false) = ProductSummary(
        id = 1, article = article, name = "Товар", urlKey = "t", urlSuffix = ".html", stock = StockStatus.IN_STOCK,
        price = price?.let { Price(it, it, 0.0, "UAH") }, exactMatch = exact,
    )

    @Test fun storePriceWins() {
        assertFalse(needsSitePrice(649.0, known = true, online = true, storeAvailable = true, waited = true))
    }

    @Test fun waitsForStorePriceBatchThenFallsBackToSite() {
        assertFalse(needsSitePrice(null, known = false, online = true, storeAvailable = true, waited = false))
        assertTrue(needsSitePrice(null, known = false, online = true, storeAvailable = true, waited = true))
    }

    @Test fun noStorePriceOrNoNetworkMeansSitePrice() {
        assertTrue(needsSitePrice(null, known = true, online = true, storeAvailable = true, waited = false))
        assertTrue(needsSitePrice(null, known = false, online = false, storeAvailable = true, waited = false))
        assertTrue(needsSitePrice(null, known = false, online = true, storeAvailable = false, waited = false))
    }

    @Test fun articleMatchIgnoresCaseAndSpaces() {
        assertEquals(129.0, articleSitePrice(listOf(p("HNW-47", 99.0), p("hnw46", 129.0)), " HNW46 ")!!.price, 0.0)
        assertNull(articleSitePrice(listOf(p("HNW47", 99.0)), "HNW46"))
        assertNull(articleSitePrice(listOf(p("HNW46", 0.0)), "HNW46"))
    }

    @Test fun barcodeTakesOnlySingleExactMatch() {
        assertEquals(339.0, exactSitePrice(listOf(p("a", 100.0), p("b", 339.0, exact = true)))!!.price, 0.0)
        assertNull(exactSitePrice(listOf(p("a", 100.0, exact = true), p("b", 339.0, exact = true))))
        assertNull(exactSitePrice(listOf(p("a", 100.0))))
    }
}
