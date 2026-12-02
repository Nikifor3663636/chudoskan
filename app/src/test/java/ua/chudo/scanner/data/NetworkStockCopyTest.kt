package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Залишки мережі на телефоні: без інтернету — ті самі відповіді, що з бази (штрихкод, код 1С, артикул). */
class NetworkStockCopyTest {
    private val file = NetworkStockFile(
        updatedAt = 1_000L,
        savedAt = 2_000L,
        stores = mapOf("22" to CopyStore("ЧО 22 Київ", "Київ", "shop22"), "09" to CopyStore("ЧО 09 Тернопіль", "Тернопіль")),
        ownCodes = mapOf("shop22" to "22"),
        rows = listOf(
            SbStockRow("4820000000001", "Лего Сіті", "BOC000001", "60510", mapOf("22" to 3.0, "09" to 1.0)),
            SbStockRow("4820000000002", "Лего Сіті (інший штрихкод)", "BOC000002", "60510", mapOf("09" to 2.0)),
            SbStockRow("4820000000003", "Пупс", "BOC000003", "A558B", mapOf("22" to 5.0)),
        ),
    )
    private val index = NetworkStockIndex(file)

    @Test fun findsLikeTheDatabase() {
        assertEquals(3.0, index.barcode("4820000000001")!!.q["22"])
        assertNull(index.barcode("0000"))
        assertEquals(listOf("4820000000003"), index.field("code", " boc000003 ").map { it.barcode })
        assertEquals(2, index.field("article", "60510").size)
        assertEquals(listOf("4820000000003"), index.articles(listOf("A558B")).map { it.barcode })
        assertEquals("Київ", index.stores["22"]!!.city)
        assertEquals("shop22", index.stores["22"]!!.shopId)
        assertEquals(1_000L, index.updatedAt!!.time)
    }

    @Test fun availabilityFromCopy() {
        // Ті самі розрахунки, що для живої відповіді: свій магазин і магазини міста.
        val row = index.barcode("4820000000001")!!
        val a = NetworkAvailability.of(row.barcode, row.item(), file.ownCodes["shop22"], index.stores, index.updatedAt)
        assertEquals(3.0, a.own!!, 0.0)
    }
}
