package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.core.BlockKind
import ua.chudo.shared.data.shopMarkText
import ua.chudo.shared.data.ShopStockCache
import ua.chudo.shared.data.ownOfKnown
import ua.chudo.shared.data.BlockedException
import ua.chudo.shared.data.HttpException
import ua.chudo.shared.data.LookupResult
import ua.chudo.shared.data.NetItem
import ua.chudo.shared.data.NetworkException
import ua.chudo.shared.data.OfflineItem
import ua.chudo.shared.data.ownByArticle
import ua.chudo.shared.data.stockArticleKey
import ua.chudo.shared.ui.ResultsState
import ua.chudo.shared.ui.UiError
import ua.chudo.shared.ui.goodsWord
import ua.chudo.shared.ui.searchWithOffline
import ua.chudo.shared.ui.toUiError
import ua.chudo.shared.ui.withQuery

class SearchResultsTest {
    private val match = listOf(OfflineItem("4820000000001", "М'яч", "A-1", "BOC1", 3.0))

    @Test fun historyKeepsNewestFirstWithoutRepeats() {
        assertEquals(listOf("лего", "м'яч"), withQuery(listOf("м'яч", "Лего"), "лего"))
        assertEquals(12, withQuery((1..20).map { "q$it" }, "new").size)
    }

    @Test fun offlineWinsOnlyWhenSiteFailsOrFindsNothing() {
        assertTrue(searchWithOffline(null, emptyList(), null) is ResultsState.Offline)
        val notFound = ResultsState.Done(LookupResult.NotFound("м'яч", null, emptyList()))
        assertTrue(searchWithOffline(notFound, match, 1L) is ResultsState.Offline)
        assertEquals(notFound, searchWithOffline(notFound, emptyList(), 1L))
        val failed = ResultsState.Failed(UiError("Немає інтернету", ""))
        assertTrue(searchWithOffline(failed, match, 1L) is ResultsState.Offline)
        val many = ResultsState.Done(LookupResult.Many("м'яч", null, emptyList(), ua.chudo.shared.data.Via.Direct))
        assertEquals(many, searchWithOffline(many, match, 1L))
    }

    @Test fun ownStockSumsVariantsOfOneArticle() {
        val items = listOf(
            NetItem("М'яч червоний", "BOC1", "A-1", mapOf("22" to 2.0)),
            NetItem("М'яч синій", "BOC2", "a1", mapOf("22" to 1.0, "23" to 5.0)),
            NetItem("Без артикула", "BOC3", "", mapOf("22" to 9.0)),
        )
        assertEquals(mapOf("a1" to 3.0), ownByArticle(items, "22"))
        assertEquals("a1", stockArticleKey(" A-1 "))
    }

    @Test fun errorsLikeAndroid() {
        assertEquals("Немає інтернету", NetworkException("offline").toUiError().title)
        assertEquals("Забагато запитів", BlockedException(BlockKind.RATE_LIMITED).toUiError().title)
        assertTrue(BlockedException(BlockKind.FORBIDDEN).toUiError().openSite)
        assertEquals("Помилка сайту (502)", HttpException(502).toUiError().title)
    }

    @Test fun goodsWordForms() {
        assertEquals("товар", goodsWord(1))
        assertEquals("товари", goodsWord(3))
        assertEquals("товарів", goodsWord(11))
        assertEquals("товарів", goodsWord(25))
    }

    /** У звіті 1С артикул порожній, але довідник знає штрихкод — рахуємо за ним; немає ніде — 0. */
    @Test fun ownStockThroughNomenclature() {
        val known = listOf("A-1" to listOf("123456789012"), "a1" to listOf("0123456789012"), "B2" to emptyList(), "" to listOf("5"))
        assertEquals(mapOf("a1" to 2.0, "b2" to 0.0), ownOfKnown(known, mapOf("0123456789012" to 2.0, "5" to 9.0)))
    }

    @Test fun shopStockCacheAsksOnlyNew() {
        val c = ShopStockCache()
        assertEquals(setOf("a", "b"), c.missing("22", listOf("a", "b"), 0))
        c.put("22", listOf("a", "b"), mapOf("a" to 1.0), 0)
        assertEquals(setOf("c"), c.missing("22", listOf("a", "b", "c"), 1000))
        assertEquals(mapOf("a" to 1.0), c.known("22", listOf("a", "b", "c")))
        assertEquals(setOf("a"), c.missing("22", listOf("a"), ShopStockCache.TTL_MS))
        assertEquals(setOf("a"), c.missing("62", listOf("a"), 1000))
        assertEquals(emptyMap<String, Double>(), c.known("22", listOf("a")))
    }

    @Test fun shopMarkHidesQuantity() {
        assertEquals("Є в магазині", shopMarkText(3.0, false) { "3" })
        assertEquals("У магазині: 3 шт", shopMarkText(3.0, true) { "3" })
        assertEquals("Немає в магазині", shopMarkText(0.0, true) { "0" })
    }
}
