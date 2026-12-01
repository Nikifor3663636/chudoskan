package ua.chudo.scanner.ui.results

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.scanner.data.LookupResult
import ua.chudo.scanner.data.OfflineStockItem
import ua.chudo.scanner.data.Via
import ua.chudo.scanner.ui.common.UiError

/** Офлайн-копія не заміняє звичайний пошук: сайт — першим, офлайн — коли сайт не допоміг. */
class SearchWithOfflineTest {
    private val car = OfflineStockItem("74299057854", "Автомобіль базовий", "5785", "ODR019749", 599.0)
    private val site = ResultsState.Done(LookupResult.Single("5785", null, "avtomobil-bazovyi", Via.Direct))

    @Test fun siteAnswerWinsEvenWithOfflineCopy() = assertEquals(site, searchWithOffline(site, listOf(car), 1L))

    @Test fun noInternetShowsOffline() =
        assertEquals(ResultsState.Offline(1L, listOf(car)), searchWithOffline(null, listOf(car), 1L))

    @Test fun siteFailedShowsOffline() = assertEquals(
        ResultsState.Offline(1L, listOf(car)),
        searchWithOffline(ResultsState.Failed(UiError("Немає зв'язку", "")), listOf(car), 1L),
    )

    @Test fun siteNotFoundShowsOfflineMatch() = assertEquals(
        ResultsState.Offline(1L, listOf(car)),
        searchWithOffline(ResultsState.Done(LookupResult.NotFound("5785", null, emptyList())), listOf(car), 1L),
    )

    @Test fun siteNotFoundWithoutOfflineMatchStaysNotFound() {
        val notFound = ResultsState.Done(LookupResult.NotFound("xyz", null, emptyList()))
        assertEquals(notFound, searchWithOffline(notFound, emptyList(), 1L))
    }

    private fun p(key: String) = uniffi.chudo_core.ProductSummary(1, "5785", "Автомобіль $key", key, ".html", uniffi.chudo_core.StockStatus.IN_STOCK, null, null, false)

    @Test fun offlineSavedSiteProductsBeforeStockCopy() {
        assertEquals(
            ResultsState.Done(LookupResult.Many("авто", null, listOf(p("a"), p("b")), Via.Direct)),
            searchWithOffline(null, listOf(car), 1L, "авто", listOf(p("a"), p("b"))),
        )
    }

    @Test fun oneSavedProductOpensCard() = assertEquals(
        ResultsState.Done(LookupResult.Single("авто", null, "a", Via.Direct)),
        searchWithOffline(ResultsState.Failed(UiError("Немає зв'язку", "")), emptyList(), null, "авто", listOf(p("a"))),
    )

    @Test fun siteAnswerWinsOverSaved() = assertEquals(site, searchWithOffline(site, listOf(car), 1L, "5785", listOf(p("a"))))
}
