package ua.chudo.shared

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.core.ProductSummary
import ua.chudo.shared.core.StockStatus
import ua.chudo.shared.data.SiteImages
import ua.chudo.shared.data.nameCodes
import ua.chudo.shared.data.nameImage
import ua.chudo.shared.data.nameQueries
import ua.chudo.shared.data.parseStockCounts
import ua.chudo.shared.data.stockBig
import ua.chudo.shared.data.stockCountsFallback
import ua.chudo.shared.data.stockLabel

/** Галочка «Показувати кількість» і фото до залишків за назвою — як в Android. */
class StockCountsTest {
    private val fmt: (Double) -> String = { it.toLong().toString() }

    @Test fun labelsWithAndWithoutCounts() {
        assertEquals("12 шт", stockLabel(12.0, true, fmt))
        assertEquals("є", stockLabel(6645.0, false, fmt))
        assertEquals("немає", stockLabel(0.0, false, fmt))
        assertEquals("Є", stockBig(3.0, false, fmt))
        assertEquals("Ні", stockBig(0.0, false, fmt))
        assertEquals("3", stockBig(3.0, true, fmt))
    }

    @Test fun serverAnswerAndFallback() {
        assertEquals(true, parseStockCounts("true"))
        assertEquals(false, parseStockCounts(" false\n"))
        assertNull(parseStockCounts("{\"code\":\"PGRST202\"}"))
        val e = Employee("u", "Оля", "", "", "", "22", true)
        assertFalse(stockCountsFallback(e))
        assertFalse(stockCountsFallback(e.copy(admin = true)))
        assertTrue(stockCountsFallback(e.copy(stockAdmin = true)))
        assertTrue(stockCountsFallback(e.copy(superAdmin = true)))
    }

    private fun named(name: String, image: String) =
        ProductSummary(1, "x", name, "p", ".html", StockStatus.IN_STOCK, null, image, false)

    @Test fun photoByNameFromSite() = runBlocking {
        assertEquals(listOf("200471"), nameCodes("200471 Пазл на 28 елементів «Paw Patrol. Молодші патрульні»"))
        assertEquals(listOf("Multi truck вантажівка", "Multi truck"), nameQueries("\"Multi truck\" вантажівка"))
        val site = listOf(
            named("Вантажівка з конструктором Wader Multi truck (39221)", "constructor.jpg"),
            named("Машинка Wader Multi truck вантажівка з кеглями (39220)", "skittles.jpg"),
            named("Машинка Wader Multi truck вантажівка (39217)", "truck.png"),
        )
        assertEquals("truck.png", nameImage(site, "\"Multi truck\" вантажівка"))
        assertNull(nameImage(listOf(named("Набір канцелярський Kangaru (8785)", "k.jpg")), "11396 PERFETTI драже жув. Mentos Веселка 37 г"))
        val images = SiteImages { q -> if (q == "Multi truck") site else emptyList() }
        assertEquals("truck.png", images.image("4820000000002", "", "\"Multi truck\" вантажівка"))
    }
}
