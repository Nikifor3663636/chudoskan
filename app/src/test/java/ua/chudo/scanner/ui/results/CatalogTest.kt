package ua.chudo.scanner.ui.results

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.scanner.data.LookupResult
import uniffi.chudo_core.MenuGroup
import uniffi.chudo_core.MenuLink
import uniffi.chudo_core.MenuSection
import uniffi.chudo_core.ProductSummary
import uniffi.chudo_core.StockStatus
import java.net.UnknownHostException

class CatalogTest {
    private val lego = MenuSection(
        "Конструктори", "konstruktory.html",
        popular = listOf(MenuLink("Магнітні конструктори", "konstruktory/magnitnye-konstruktory.html")),
        groups = listOf(
            MenuGroup("Конструктори LEGO", "brands/lego", listOf(MenuLink("LEGO Duplo", "konstruktory/f/seriya:lego-duplo.html"))),
            MenuGroup("Конструктори на радіокеруванні iM.Master", "brands/im_master", emptyList()),
            MenuGroup("Конструктори за типом", "", listOf(MenuLink("Класичні конструктори", "konstruktory/konstruktory-klassicheskie.html"))),
            MenuGroup("Порожній заголовок", "", emptyList()),
        ),
    )

    @Test fun digitsGroupedLikeMockup() {
        assertEquals("1 284", groupDigits(1284))
        assertEquals("25 675", groupDigits(25675))
        assertEquals("604", groupDigits(604))
        assertEquals("1 000 000", groupDigits(1_000_000))
    }

    @Test fun loadedCategoriesKeepSiteOrder() = runBlocking {
        val second = lego.copy(name = "Для малюків", path = "dlja-malyshej.html")
        val state = loadCatalog { listOf(lego, second) }
        assertEquals(CatalogState.Done(listOf(lego, second)), state)
    }

    @Test fun offlineShowsClearErrorWithRetry() = runBlocking {
        val state = loadCatalog { throw UnknownHostException("chudo-ostriv.com.ua") }
        assertTrue(state is CatalogState.Failed)
        assertEquals("Немає інтернету", (state as CatalogState.Failed).error.title)
    }

    @Test fun emptyCatalogIsDoneNotError() = runBlocking {
        assertEquals(CatalogState.Done(emptyList()), loadCatalog { emptyList() })
    }

    @Test fun categoryWithOneProductStaysAList() {
        val one = ProductSummary(1, "60510", "LEGO City", "lego-city", ".html", StockStatus.IN_STOCK, null, null, false)
        val r = (categoryResult("Конструктори", listOf(one)) as ResultsState.Done).result
        assertTrue(r is LookupResult.Many)
        assertEquals("Конструктори", r.query)
        assertTrue((categoryResult("Порожня", emptyList()) as ResultsState.Done).result is LookupResult.NotFound)
    }

    @Test fun categoryPageSaysItIsOnlyTheFirst() {
        assertEquals("Перші 60 з 2 234", categoryHeader(60, 2234))
        assertEquals(null, categoryHeader(12, 12))
        assertEquals(null, categoryHeader(60, null))
    }

    @Test fun rootListsSectionsInSiteOrder() {
        val page = catalogPage(listOf(lego, lego.copy(name = "Для малюків")), null, null)
        assertEquals("Каталог", page.title)
        assertEquals(null, page.all)
        assertEquals(listOf(CatalogEntry("Конструктори", drill = 0), CatalogEntry("Для малюків", drill = 1)), page.rows)
    }

    @Test fun sectionHasAllPopularAndGroupsLikeSite() {
        val page = catalogPage(listOf(lego), 0, null)
        assertEquals("Конструктори", page.title)
        assertEquals(MenuLink("Конструктори", "konstruktory.html"), page.all)
        assertEquals(1, page.popular.size)
        assertEquals(
            listOf(
                CatalogEntry("Конструктори LEGO", drill = 0),
                CatalogEntry("Конструктори на радіокеруванні iM.Master", open = MenuLink("Конструктори на радіокеруванні iM.Master", "brands/im_master")),
                CatalogEntry("Конструктори за типом", drill = 2),
            ),
            page.rows,
        )
    }

    @Test fun groupOpensItemsAndHeaderWithoutLinkHasNoAll() {
        val withLink = catalogPage(listOf(lego), 0, 0)
        assertEquals("Конструктори LEGO", withLink.title)
        assertEquals(MenuLink("Конструктори LEGO", "brands/lego"), withLink.all)
        assertEquals(listOf(CatalogEntry("LEGO Duplo", open = MenuLink("LEGO Duplo", "konstruktory/f/seriya:lego-duplo.html"))), withLink.rows)
        assertEquals(null, catalogPage(listOf(lego), 0, 2).all)
    }

    @Test fun staleIndicesFallBackUp() {
        assertEquals("Каталог", catalogPage(listOf(lego), 5, null).title)
        assertEquals("Конструктори", catalogPage(listOf(lego), 0, 9).title)
        assertEquals("Конструктори", catalogPage(listOf(lego), 0, 1).title) // група без пунктів не відкривається
    }
}
