package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ua.chudo.shared.core.ProductSummary
import ua.chudo.shared.core.StockStatus
import ua.chudo.shared.data.OfflineItem
import ua.chudo.shared.data.StockRows
import ua.chudo.shared.data.StockSearch
import ua.chudo.shared.data.StoreDoc
import ua.chudo.shared.data.cleanArticle
import ua.chudo.shared.data.exactImage
import ua.chudo.shared.data.parseOneCArticle
import ua.chudo.shared.data.photoImage

class StockTabTest {
    private val stores = mapOf(
        "22" to StoreDoc("ЧО 22", "Одеса", "own"),
        "5" to StoreDoc("ЧО 5", "Київ", null),
        "23" to StoreDoc("ЧО 23", "Одеса", null),
        "3" to StoreDoc("ЧО 3", "Львів", null),
    )

    @Test fun staffSeeOnlyOwnStore() {
        assertEquals(listOf("22"), StockSearch.visibleStores(stores, "22", seesAll = false).map { it.first })
        assertEquals(emptyList<String>(), StockSearch.visibleStores(stores, null, seesAll = false).map { it.first })
    }

    @Test fun networkAdminsSeeOwnThenOwnCityThenByCityAndNumber() {
        assertEquals(listOf("22", "23", "5", "3"), StockSearch.visibleStores(stores, "22", seesAll = true).map { it.first })
    }

    @Test fun ownListSkipsZeroAndSortsByQuantity() {
        val rows = listOf(
            OfflineItem("1", "Б", "", "", 2.0), OfflineItem("2", "А", "", "", 0.0),
            OfflineItem("3", "В", "", "", 5.0), OfflineItem("4", "а", "", "", 2.0),
        )
        assertEquals(listOf("3", "4", "1"), StockRows.own(rows).map { it.barcode })
    }

    @Test fun filterExactFirstThenAllWords() {
        val lines = StockRows.own(listOf(
            OfflineItem("4820001", "Лего поліція машина", "60337, BOC1.jpg", "BOC000001", 1.0),
            OfflineItem("4820002", "Машина поліція", "60337A", "BOC000002", 3.0),
            OfflineItem("4820003", "Лялька", "777", "BOC000003", 2.0),
        ))
        assertEquals(listOf("4820001", "4820002"), StockRows.filter(lines, "60337").map { it.barcode })
        assertEquals(listOf("4820002", "4820001"), StockRows.filter(lines, "поліція машина").map { it.barcode })
        assertEquals(listOf("4820003"), StockRows.filter(lines, "boc000003").map { it.barcode })
        assertEquals(3, StockRows.filter(lines, "  ").size)
    }

    @Test fun namePatternForIlike() {
        assertEquals("*лего*поліція*", StockSearch.namePattern(" лего  поліція "))
        assertEquals("*ab*", StockSearch.namePattern("a*b,"))
    }

    @Test fun oneCArticleAndPhoto() {
        assertEquals("42233", parseOneCArticle("42233, BOC354839.jpg").article)
        assertEquals("boc354839", parseOneCArticle("42233, BOC354839.jpg").photo)
        assertEquals("", cleanArticle(", BOC329894.jpg"))
        assertNull(parseOneCArticle("60337").photo)
    }

    private fun p(image: String?, exact: Boolean) = ProductSummary(1, null, "x", "k", ".html", StockStatus.IN_STOCK, null, image, exact)

    @Test fun siteImageOnlyForSingleMatch() {
        assertEquals("a.jpg", exactImage(listOf(p("a.jpg", true), p("b.jpg", false))))
        assertNull(exactImage(listOf(p("a.jpg", true), p("b.jpg", true))))
        assertEquals("/b/o/boc354839_1.jpg", photoImage(listOf(p("/b/o/boc354839_1.jpg", false), p("/x.jpg", false)), "boc354839"))
        assertNull(photoImage(listOf(p("/x.jpg", false)), "boc354839"))
    }
}

class StoreAllPagesTest {
    @Test fun loadsEveryPageAndSorts() = kotlinx.coroutines.runBlocking {
        val all = (1..2345).map { OfflineItem(it.toString().padStart(6, '0'), "Товар $it", "", "", (it % 7).toDouble()) }
        val asked = mutableListOf<String>()
        var last = 0
        val got = StockRows.allPages(1000, { after -> asked += after; all.filter { it.barcode > after }.take(1000) }) { last = it }
        assertEquals(listOf("", "001000", "002000"), asked)
        assertEquals(2345, last)
        assertEquals(all.count { it.qty > 0 }, got.size)
        assertEquals(6.0, got.first().qty, 0.0)
    }

    @Test fun loadingText() {
        assertEquals("Завантажуємо товари магазину…", ua.chudo.shared.ui.storeLoadingText(0))
        assertEquals("Завантажуємо товари магазину… 3 000", ua.chudo.shared.ui.storeLoadingText(3000).replace(' ', ' '))
    }
}

class StoreFailedTextTest {
    @Test fun showsReasonWhenKnown() {
        assertEquals(
            "Не вдалося завантажити товари магазину. Перевірте інтернет і відкрийте вкладку ще раз.\nПричина: canceling statement due to statement timeout",
            ua.chudo.shared.ui.storeFailedText(" canceling statement due to statement timeout "),
        )
        assertEquals("Не вдалося завантажити товари магазину. Перевірте інтернет і відкрийте вкладку ще раз.", ua.chudo.shared.ui.storeFailedText(""))
    }
}
