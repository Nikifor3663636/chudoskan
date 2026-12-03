package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ua.chudo.shared.data.StoreLine
import ua.chudo.shared.data.StoreLinesCache

class StoreLinesCacheTest {
    private val lines = listOf(StoreLine("4820000000001", "М'яч", "A1", "BOC1", 3.0))

    @Test
    fun repeatOpenWithin15MinutesUsesMemory() {
        val cache = StoreLinesCache()
        assertNull(cache.fresh("22", 0))
        cache.put("22", lines, 1_000)
        assertEquals(lines, cache.fresh("22", 1_000 + StoreLinesCache.TTL_MS - 1))
        assertNull("інший магазин — окремо", cache.fresh("05", 1_000))
    }

    @Test
    fun afterTtlLoadsAgain() {
        val cache = StoreLinesCache()
        cache.put("22", lines, 1_000)
        assertNull(cache.fresh("22", 1_000 + StoreLinesCache.TTL_MS))
        assertNull("годинник назад — не довіряємо", cache.fresh("22", 500))
    }
}
