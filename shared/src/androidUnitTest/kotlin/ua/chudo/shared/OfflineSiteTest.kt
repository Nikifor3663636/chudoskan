package ua.chudo.shared

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import ua.chudo.shared.core.ProductSummary
import ua.chudo.shared.core.StockStatus
import ua.chudo.shared.data.HttpException
import ua.chudo.shared.data.LookupResult
import ua.chudo.shared.data.ResponseCache
import ua.chudo.shared.data.TextStore
import ua.chudo.shared.data.Via
import ua.chudo.shared.data.savedMatches
import ua.chudo.shared.ui.ResultsState
import ua.chudo.shared.ui.searchWithOffline

/** Без інтернету: каталог, новинки й пошук — із того, що відкривали з інтернетом. */
class OfflineSiteTest {
    private fun store(): TextStore {
        val memory = HashMap<String, String>()
        return object : TextStore {
            override suspend fun get(key: String) = memory[key]
            override suspend fun put(key: String, value: String?) { if (value == null) memory.remove(key) else memory[key] = value }
        }
    }

    @Test fun networkFailureGivesSaved() = runBlocking {
        val cache = ResponseCache(store(), "menu-list", 10)
        assertEquals("fresh", cache.remember("lego", 1) { "fresh" }.body)
        val saved = cache.remember("lego", 2) { throw IllegalStateException("Failed to fetch") }
        assertEquals("fresh", saved.body)
        assertEquals(1L, saved.savedAt)
    }

    @Test fun siteErrorIsNotHiddenBySaved() = runBlocking {
        val cache = ResponseCache(store(), "menu-list", 10)
        cache.remember("lego", 1) { "fresh" }
        try {
            cache.remember("lego", 2) { throw HttpException(500) }
            fail("помилка сайту має дійти до екрана")
        } catch (e: HttpException) {
            assertEquals(500, e.code)
        }
    }

    @Test fun allNewestFirst() = runBlocking {
        val cache = ResponseCache(store(), "highlights", 10)
        cache.put("a", "A", 1); cache.put("b", "B", 2)
        assertEquals(listOf("B", "A"), cache.all().map { it.body })
    }

    private fun p(key: String, name: String, article: String?) = ProductSummary(1, article, name, key, ".html", StockStatus.IN_STOCK, null, null, false)

    @Test fun savedMatchesExactArticleFirstAndOnce() {
        val lists = listOf(
            listOf(p("a", "Лего Поліцейська машина", "60312"), p("b", "Машина пожежна", "60337")),
            listOf(p("a", "Лего Поліцейська машина", "60312"), p("c", "Лялька", "777")),
        )
        assertEquals(listOf("a", "b"), savedMatches(lists, "машина", { it.urlKey }, { it.name }, { it.article }).map { it.urlKey })
        assertEquals(listOf("b"), savedMatches(lists, "60337", { it.urlKey }, { it.name }, { it.article }).map { it.urlKey })
        assertEquals(listOf("a"), savedMatches(lists, "лего машина", { it.urlKey }, { it.name }, { it.article }).map { it.urlKey })
    }

    @Test fun offlineSearchShowsSavedSiteProducts() {
        val two = listOf(p("a", "Авто", "1"), p("b", "Авто 2", "2"))
        assertEquals(ResultsState.Done(LookupResult.Many("авто", null, two, Via.Direct)), searchWithOffline(null, emptyList(), null, "авто", two))
        assertEquals(
            ResultsState.Done(LookupResult.Single("авто", null, "a", Via.Direct)),
            searchWithOffline(null, emptyList(), null, "авто", two.take(1)),
        )
        val site = ResultsState.Done(LookupResult.Single("1", null, "x", Via.Direct))
        assertEquals(site, searchWithOffline(site, emptyList(), null, "1", two))
    }
}
