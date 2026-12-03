package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineStockSearchTest {
    private val desk = OfflineStockItem("6903317293087", "Парта М 4428-8 рожева", "4428-8", "BOC229105", 2.0)
    private val accessory = OfflineStockItem("6903317293088", "Килимок для парти 4428-8", "", "", 1.0)
    private val catalog = OfflineStockSnapshot("22", 0, 0, listOf(accessory, desk))

    @Test
    fun findsGoodsByNameArticleCodeOrBarcode() {
        assertEquals(listOf(desk), catalog.search("РОЖЕВА  парта"))
        assertEquals(listOf(desk, accessory), catalog.search("4428 8"))
        assertEquals(listOf(desk), catalog.search("boc229105"))
        assertEquals(listOf(desk), catalog.search("6903317293087"))
        assertEquals(listOf(desk, accessory), catalog.search("4428-8"))
        assertEquals(emptyList<OfflineStockItem>(), catalog.search("  "))
    }

    @Test
    fun exactMatchesKeepRowOrderAndAreNotRepeated() {
        val a = OfflineStockItem("1", "Машинка a1", "A-1", "BOC1", 1.0)
        val b = OfflineStockItem("2", "Машинка", "a1", "BOC2", 1.0)
        val c = OfflineStockItem("3", "М'яч a1", "X", "BOC3", 1.0)
        val snap = OfflineStockSnapshot("22", 0, 0, listOf(a, b, c))
        assertEquals(listOf(a, b, c), snap.search("a1"))
        assertEquals(listOf(a, b), snap.search("машинка"))
    }

    @Test
    fun memoReturnsSnapshotOnlyForSameFile() {
        val memo = FileMemo<OfflineStockSnapshot>()
        assertEquals(null, memo.get("f", 1, 10))
        memo.put("f", 1, 10, catalog)
        assertEquals(catalog, memo.get("f", 1, 10))
        assertEquals("файл змінено", null, memo.get("f", 2, 10))
        assertEquals("інший розмір", null, memo.get("f", 1, 11))
        assertEquals("інший співробітник", null, memo.get("g", 1, 10))
        memo.clear()
        assertEquals(null, memo.get("f", 1, 10))
    }
}
