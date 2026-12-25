package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class OwnByArticleTest {
    @Test fun ownShopQuantityByArticle() {
        val items = listOf(
            NetItem("LEGO DUPLO", "BOC1", "10954", mapOf("22" to 3.0, "62" to 5.0)),
            NetItem("М’яч синій", "BOC2", "A-3", mapOf("22" to 1.0)),
            NetItem("М’яч рожевий", "BOC3", "a 3", mapOf("22" to 2.0)),
            NetItem("Пазл", "BOC4", "SM22009", mapOf("62" to 4.0)),
            NetItem("Без артикула", "BOC5", "", mapOf("22" to 9.0)),
        )
        val own = ownByArticle(items, "22")
        assertEquals(3.0, own.getValue("10954"), 0.0)
        assertEquals("кольори одного артикула сумуються", 3.0, own.getValue("a3"), 0.0)
        assertEquals("є в 1С, але не в цьому магазині — 0", 0.0, own.getValue("sm22009"), 0.0)
        assertFalse(own.containsKey(""))
    }

    @Test fun articleKeyIgnoresCaseSpacesAndDashes() {
        assertEquals("sm22009", stockArticleKey(" SM-22 009 "))
        assertEquals("", stockArticleKey(null))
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
