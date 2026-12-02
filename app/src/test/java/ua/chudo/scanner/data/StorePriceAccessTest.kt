package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Галочка «Показувати ціну магазину»: знята — з копії на телефоні ціни прибираються. */
class StorePriceAccessTest {
    private val file = NetworkStockFile(
        updatedAt = 1_000L, savedAt = 2_000L, stores = emptyMap(), rows = emptyList(),
        prices = mapOf("BOC000001" to 1455.0), pricesAt = 3_000L,
    )

    @Test fun hiddenPricesAreDropped() {
        val stripped = file.withoutHiddenPrices(visible = false)!!
        assertEquals(emptyMap<String, Double>(), stripped.prices)
        assertNull(stripped.pricesAt)
        assertNull(NetworkStockIndex(stripped).price("BOC000001"))
        assertEquals(file.rows, stripped.rows)
    }

    @Test fun nothingToRewrite() {
        assertNull(file.withoutHiddenPrices(visible = true))
        assertNull(file.copy(prices = emptyMap()).withoutHiddenPrices(visible = false))
    }
}
