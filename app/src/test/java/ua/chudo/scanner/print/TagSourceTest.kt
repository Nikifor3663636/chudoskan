package ua.chudo.scanner.print

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TagSourceTest {
    private data class Row(val barcode: String, val code: String)

    private val network = mapOf("5702016911114" to Row("5702016911114", "BOC022446"))
    private val phone = mapOf("4823077601234" to Row("4823077601234", "BOC111111"))
    private val articles = mapOf("10954" to listOf(Row("5702016911114", "BOC022446"), Row("5702016911121", "BOC022447")))
    private val asked = mutableListOf<String>()

    private fun find(
        barcode: String?, article: String?,
        live: suspend (String) -> Row? = { asked += "live"; network[it] },
        offline: suspend (String) -> Row? = { asked += "offline"; phone[it] },
    ) = runBlocking {
        TagSource.find(barcode, article, Row::barcode, live, offline, { asked += "article"; articles[it].orEmpty() })
    }

    @Test fun scannedBarcodeFromNetwork() {
        assertEquals("BOC022446", find("5702016911114", "10954")?.code)
        assertEquals(listOf("live"), asked)
    }

    @Test fun withoutInternetFromPhone() {
        val r = find("4823077601234", null, live = { throw java.io.IOException("Немає мережі") })
        assertEquals("BOC111111", r?.code)
    }

    @Test fun notInStockByBarcodeFallsBackToArticle() {
        assertEquals("BOC022446", find("0000000000000", "10954")?.code)
        assertEquals(listOf("live", "offline", "article"), asked)
    }

    @Test fun openedFromSearchUsesSiteArticle() {
        assertEquals("BOC022446", find(null, " 10954 ")?.code)
        assertEquals(listOf("article"), asked)
    }

    @Test fun articleMatchPrefersScannedBarcode() {
        assertEquals("BOC022447", find("5702016911121", "10954", live = { null }, offline = { null })?.code)
    }

    @Test fun nothingFound() {
        assertNull(find(null, null))
        assertNull(find("", "  "))
        assertEquals(emptyList<String>(), asked)
    }
}
