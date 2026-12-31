package ua.chudo.shared

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import ua.chudo.shared.core.Price
import ua.chudo.shared.core.ProductSummary
import ua.chudo.shared.core.StockStatus
import ua.chudo.shared.data.RecentAnswers
import ua.chudo.shared.data.ResponseCache
import ua.chudo.shared.data.SeenProducts
import ua.chudo.shared.data.TextStore
import ua.chudo.shared.data.instantCard
import ua.chudo.shared.data.instantThenFresh
import java.io.IOException

/** Екран — одразу зі збереженого, далі — свіже з сайту. */
class InstantTest {
    private fun listed(key: String, price: Double = 100.0) = ProductSummary(1, "60312", "Лего", key, ".html", StockStatus.IN_STOCK, Price(price, price, 0.0, "UAH"), "$key.jpg", false)

    @Test fun recentAnswerLivesFewMinutes() {
        val r = RecentAnswers(lifeMs = 1000)
        r.put("a", "A", now = 0)
        assertEquals("A", r.get("a", 1000))
        assertNull(r.get("a", 1001))
        assertNull("годинник перевели назад", r.get("a", -1))
    }

    @Test fun recentAnswersDropOldestOverLimit() {
        val r = RecentAnswers(maxChars = 10)
        r.put("a", "12345", 0); r.put("b", "12345", 0); r.put("c", "1", 0)
        assertNull(r.get("a", 0))
        assertEquals("12345", r.get("b", 0))
        r.put("b", "1", 0); r.put("d", "12345678", 0)
        assertEquals("1", r.get("b", 0))
        r.put("huge", "12345678901", 0)
        assertNull(r.get("huge", 0))
        assertEquals("12345678", r.get("d", 0))
    }

    @Test fun failedAnswerIsAskedAgain() {
        val r = RecentAnswers()
        r.put("a", """{"errors":[{"message":"Internal server error"}]}""", 0)
        assertNull(r.get("a", 0))
    }

    @Test fun seenProductsKeepNewest() {
        val seen = SeenProducts(limit = 2)
        seen.add(listOf(listed("a"), listed("b")))
        seen.add(listOf(listed("a", 90.0), listed("c")))
        assertNull(seen["b"])
        assertEquals(90.0, seen["a"]!!.price!!.finalPrice, 0.0)
    }

    @Test fun cardBeforeSiteAnswers() {
        assertNull(instantCard(null, null))
        val fromList = instantCard(null, listed("a"))!!
        assertEquals("a", fromList.urlKey)
        assertEquals(listOf("a.jpg"), fromList.images)
        // Збережена картка повніша, а ціна свіжіша в щойно показаному списку.
        val saved = fromList.copy(description = "Опис", images = listOf("1.jpg", "2.jpg"))
        val card = instantCard(saved, listed("a", 80.0))!!
        assertEquals("Опис", card.description)
        assertEquals(2, card.images.size)
        assertEquals(80.0, card.price!!.finalPrice, 0.0)
        assertEquals(saved, instantCard(saved, null))
    }

    @Test fun savedShownWhileSiteAnswers() = runBlocking {
        val shown = mutableListOf<String>()
        val site = CompletableDeferred<String>()
        val fresh = instantThenFresh({ "saved" }, { shown += it; site.complete("fresh") }) { site.await() }
        assertEquals("fresh", fresh)
        assertEquals(listOf("saved"), shown)
    }

    @Test fun lateSavedDoesNotReplaceFresh() = runBlocking {
        val shown = mutableListOf<String>()
        val never = CompletableDeferred<String>()
        assertEquals("fresh", instantThenFresh({ never.await() }, { shown += it }) { yield(); "fresh" })
        assertEquals(emptyList<String>(), shown)
    }

    @Test fun siteFailureStillShowsSaved() = runBlocking {
        val shown = mutableListOf<String>()
        try {
            instantThenFresh({ yield(); "saved" }, { shown += it }) { throw IOException("немає мережі") }
            fail("помилка сайту має дійти до екрана")
        } catch (e: IOException) {
            assertEquals("немає мережі", e.message)
        }
        assertEquals(listOf("saved"), shown)
    }

    @Test fun brokenSavedIsNotAnError() = runBlocking {
        val shown = mutableListOf<String>()
        assertEquals("fresh", instantThenFresh({ error("зіпсоване") }, { shown += it }) { yield(); "fresh" })
        assertEquals(emptyList<String>(), shown)
    }

    @Test fun freshOnlyWithinAge() = runBlocking {
        val memory = HashMap<String, String>()
        val cache = ResponseCache(object : TextStore {
            override suspend fun get(key: String) = memory[key]
            override suspend fun put(key: String, value: String?) { if (value == null) memory.remove(key) else memory[key] = value }
        }, "menu-list", 10)
        cache.put("lego", "saved", 1_000)
        assertEquals("saved", cache.fresh("lego", 2_000, maxAgeMs = 1_000)?.body)
        assertNull(cache.fresh("lego", 2_001, maxAgeMs = 1_000))
        assertNull(cache.fresh("інше", 2_000, maxAgeMs = 1_000))
    }
}
