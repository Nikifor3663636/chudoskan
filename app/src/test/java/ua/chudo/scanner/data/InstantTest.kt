package ua.chudo.scanner.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import uniffi.chudo_core.Price
import uniffi.chudo_core.ProductSummary
import uniffi.chudo_core.StockStatus
import java.io.File
import java.io.IOException

/** Екран — одразу зі збереженого, далі — свіже з сайту. */
class InstantTest {
    private fun listed(key: String, price: Double = 100.0) = ProductSummary(1, "60312", "Лего", key, ".html", StockStatus.IN_STOCK, Price(price, price, 0.0, "UAH"), "$key.jpg", false)
    @get:Rule val tmp = TemporaryFolder()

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
        val dir = tmp.newFolder()
        val cache = ResponseCache(dir)
        val key = cache.key("g", "lego")
        cache.put(key, "saved")
        File(dir, "$key.txt").setLastModified(10_000)
        assertEquals("saved", cache.get(key))
        assertEquals("читання не робить запис новішим", "saved", cache.fresh(key, maxAgeMs = 1_000, now = 11_000))
        assertNull(cache.fresh(key, maxAgeMs = 1_000, now = 12_000))
        assertNull(cache.fresh(cache.key("g", "інше"), maxAgeMs = 1_000, now = 11_000))
    }
}
