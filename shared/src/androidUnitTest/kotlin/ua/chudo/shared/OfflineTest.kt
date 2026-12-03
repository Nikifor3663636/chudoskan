package ua.chudo.shared

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.auth.AuthException
import ua.chudo.shared.auth.AuthRepository
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.core.CoreException
import ua.chudo.shared.data.BlockedException
import ua.chudo.shared.data.HttpException
import ua.chudo.shared.data.OfflineItem
import ua.chudo.shared.data.OfflineSnapshot
import ua.chudo.shared.data.OfflineStock
import ua.chudo.shared.data.ResponseCache
import ua.chudo.shared.data.TextStore
import ua.chudo.shared.data.isNetworkFailure
import ua.chudo.shared.core.BlockKind

class OfflineTest {
    private val rows = listOf(
        OfflineItem("4820000000011", "LEGO City Поліцейська дільниця", "60316", "BOC022446", 3.0),
        OfflineItem("4820000000028", "Лялька Barbie Мрійниця", "HGT56", "ODR019749", 1.0),
        OfflineItem("4820000000035", "Конструктор LEGO Duplo", "10954", "BUK000001", 2.5),
    )
    private val snapshot = OfflineSnapshot("odesa_1", "22", updatedAt = 1_000, savedAt = 10_000, rows = rows)

    @Test fun searchFindsExactCodesFirstThenNameWords() {
        assertEquals(listOf("4820000000011"), snapshot.search("4820000000011").map { it.barcode })
        assertEquals(listOf("4820000000028"), snapshot.search("hgt 56").map { it.barcode })
        assertEquals(listOf("4820000000011"), snapshot.search("boc022446").map { it.barcode })
        assertEquals(listOf("4820000000011", "4820000000035"), snapshot.search("lego").map { it.barcode })
        assertEquals(listOf("4820000000035"), snapshot.search("lego DUPLO").map { it.barcode })
        assertTrue(snapshot.search("  ").isEmpty())
        assertTrue(snapshot.search("машинка").isEmpty())
    }

    @Test fun snapshotLivesThreeDays() {
        assertTrue(snapshot.fresh(10_000 + OfflineSnapshot.LIFETIME_MS))
        assertFalse(snapshot.fresh(10_001 + OfflineSnapshot.LIFETIME_MS))
        assertFalse(snapshot.fresh(9_999)) // годинник пішов назад — не віримо
    }

    @Test fun ownShopRowByArticleIgnoresPunctuation() {
        assertEquals("4820000000028", snapshot.byArticle("HGT-56")?.barcode)
        assertNull(snapshot.byArticle(null))
        assertNull(snapshot.byArticle(""))
    }

    @Test fun indexesKeepFirstRowAndRowOrder() {
        val dup = OfflineSnapshot("odesa_1", "22", 1_000, 10_000, listOf(
            OfflineItem("111", "Машинка синя", "A-1", "BOC1", 1.0),
            OfflineItem("222", "Машинка червона", "a1", "BOC2", 2.0),
            OfflineItem("111", "Машинка дубль", "Z9", "BOC3", 3.0),
            OfflineItem("333", "М'яч a1", "X5", "BOC4", 4.0),
        ))
        assertEquals("Машинка синя", dup.byBarcode("111")?.name)
        assertNull(dup.byBarcode("999"))
        assertEquals("111", dup.byArticle("A1")?.barcode)
        // Точні збіги — у порядку рядків, далі назви; рядок не повторюється.
        assertEquals(listOf("111", "222", "333"), dup.search("a1").map { it.barcode })
        assertEquals(listOf("BOC1", "BOC2", "BOC3"), dup.search("машинка").map { it.code })
        assertEquals(listOf("BOC2"), dup.search("boc2").map { it.code })
    }

    @Test fun offlineStockSearchUsesCachedSortedLines() {
        val sorted = ua.chudo.shared.data.StockRows.own(rows)
        assertTrue("список сортуємо один раз на знімок", snapshot.ownLines === snapshot.ownLines)
        for (q in listOf("lego", "60316", "boc022446", "barbie")) {
            assertEquals(q, ua.chudo.shared.data.StockRows.filter(sorted, q), ua.chudo.shared.data.StockRows.filter(snapshot.ownLines, q))
        }
    }

    @Test fun stockPageKeepsOnlyOwnStoreQuantity() {
        val body = """[{"barcode":"1","name":"Лялька","article":"A1","code":"BOC1","q":{"22":4,"9":7}},
            {"barcode":"","name":"без коду"},{"barcode":"2","name":"М'яч","q":{"9":1}}]"""
        assertEquals(
            listOf(OfflineItem("1", "Лялька", "A1", "BOC1", 4.0), OfflineItem("2", "М'яч", "", "", 0.0)),
            OfflineStock.parseStockPage(body, "22"),
        )
        // Функція stock_offline_page, а не фільтр «q->>22» (його PostgREST читав як індекс масиву → 0 товарів).
        assertEquals("""{"p_code":"22","p_after":"","p_limit":1000}""", OfflineStock.stockPageParams("22", "").toString())
        assertEquals("48 2", OfflineStock.stockPageParams("22", "48 2")["p_after"].toString().trim('"'))
    }

    @Test fun cachedProfileOnlyForSameApprovedUser() {
        val json = """{"uid":"u1","name":"Олена","phone":"+380","region":"odesa","shop":"Gagarin","shopId":"odesa_1","approved":true}"""
        assertEquals("odesa_1", AuthRepository.cachedEmployee(json, "u1")?.shopId)
        assertNull(AuthRepository.cachedEmployee(json, "u2"))
        assertNull(AuthRepository.cachedEmployee(json.replace("true", "false"), "u1"))
        assertNull(AuthRepository.cachedEmployee("{зламано", "u1"))
        assertNull(AuthRepository.cachedEmployee(null, "u1"))
        assertEquals(Employee("u1", "Олена", "+380", "odesa", "Gagarin", "odesa_1", true), AuthRepository.cachedEmployee(json, "u1"))
    }

    @Test fun onlyMissingNetworkCountsAsOffline() {
        assertTrue(Exception("Fail to fetch").isNetworkFailure())
        assertFalse(HttpException(500).isNetworkFailure())
        assertFalse(BlockedException(BlockKind.FORBIDDEN).isNetworkFailure())
        assertFalse(CoreException("bad json").isNetworkFailure())
        assertFalse(AuthException("PERMISSION_DENIED").isNetworkFailure())
    }

    @Test fun responseCacheKeepsNewestAndEvictsOldest() = runBlocking {
        val memory = HashMap<String, String>()
        val store = object : TextStore {
            override suspend fun get(key: String) = memory[key]
            override suspend fun put(key: String, value: String?) { if (value == null) memory.remove(key) else memory[key] = value }
        }
        val cache = ResponseCache(store, "details", limit = 2)
        cache.put("a", "A", now = 1)
        cache.put("b", "B", now = 2)
        cache.put("a", "A2", now = 3) // знову свіжий
        cache.put("c", "C", now = 4) // витісняє найдавніший — «b»
        assertEquals(ResponseCache.Saved("A2", 3), cache.get("a"))
        assertNull(cache.get("b"))
        assertEquals("C", cache.get("c")?.body)
        assertFalse(memory.keys.any { it == "details:b" })
    }
}
