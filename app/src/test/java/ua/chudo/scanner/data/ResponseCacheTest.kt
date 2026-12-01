package ua.chudo.scanner.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class ResponseCacheTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun savesAndReturnsSavedWhenNetworkFails() = runBlocking {
        val cache = ResponseCache(tmp.newFolder())
        val key = cache.key("g", "UA", "{query}")
        assertEquals("fresh", cache.remember(key) { "fresh" })
        assertEquals("fresh", cache.remember(key) { throw IOException("немає мережі") })
    }

    @Test fun nothingSavedRethrows() = runBlocking {
        val cache = ResponseCache(tmp.newFolder())
        try {
            cache.remember(cache.key("g", "x")) { throw IOException("немає мережі") }
            fail("мала бути помилка")
        } catch (e: IOException) {
            assertEquals("немає мережі", e.message)
        }
    }

    @Test fun offlineUsesSavedWithoutCallingNetwork() = runBlocking {
        var online = true
        val cache = ResponseCache(tmp.newFolder(), online = { online })
        val key = cache.key("h", "https://site/ua/")
        cache.remember(key) { "menu" }
        online = false
        var called = false
        assertEquals("menu", cache.remember(key) { called = true; "new" })
        assertEquals(false, called)
    }

    @Test fun onlineRefreshesSaved() = runBlocking {
        val cache = ResponseCache(tmp.newFolder())
        val key = cache.key("g", "a")
        cache.remember(key) { "old" }
        assertEquals("new", cache.remember(key) { "new" })
        assertEquals("new", cache.get(key))
    }

    @Test fun keysDifferByKindAndBody() {
        val cache = ResponseCache(tmp.newFolder())
        assertNotEquals(cache.key("g", "UA", "a"), cache.key("g", "UA", "b"))
        assertNotEquals(cache.key("g", "UA", "a"), cache.key("hl", "UA", "a"))
        assertEquals(cache.key("g", "UA", "a"), cache.key("g", "UA", "a"))
    }

    @Test fun oldestRemovedOverLimit() = runBlocking {
        val dir = tmp.newFolder()
        val cache = ResponseCache(dir, maxEntries = 2)
        val a = cache.key("g", "a"); val b = cache.key("g", "b"); val c = cache.key("g", "c")
        cache.put(a, "1"); java.io.File(dir, "$a.txt").setLastModified(1_000)
        cache.put(b, "2"); java.io.File(dir, "$b.txt").setLastModified(2_000)
        cache.put(c, "3")
        assertNull(cache.get(a))
        assertEquals("2", cache.get(b))
        assertEquals(listOf("2", "3"), cache.all("g").sorted())
    }

    private data class P(val key: String, val name: String, val article: String?)

    @Test fun savedMatchesExactArticleFirstAllWordsAndOnce() {
        val lists = listOf(
            listOf(P("a", "Лего Поліцейська машина", "60312"), P("b", "Машина пожежна", "60337")),
            listOf(P("a", "Лего Поліцейська машина", "60312"), P("c", "Лялька", "777")),
        )
        assertEquals(listOf("a", "b"), savedMatches(lists, "машина", P::key, P::name, P::article).map { it.key })
        assertEquals(listOf("b"), savedMatches(lists, "60337", P::key, P::name, P::article).map { it.key })
        assertEquals(listOf("a"), savedMatches(lists, "лего машина", P::key, P::name, P::article).map { it.key })
        assertEquals(emptyList<String>(), savedMatches(lists, "  ", P::key, P::name, P::article).map { it.key })
    }
}
