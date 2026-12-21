package ua.chudo.scanner.ui.stock

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** «Товар на сайті» з картки залишків: спершу штрихкод, потім артикул 1С. */
class SiteKeyTest {
    private val site = mapOf("74299057854" to null, "5785" to "avtomobil-bazovyi")
    private val asked = mutableListOf<String>()
    private fun find(barcode: String, article: String) = runBlocking {
        siteKeyFor(barcode, article) { q -> asked += q; site[q] }
    }

    @Test fun barcodeFirst() {
        assertEquals("lego-duplo", runBlocking { siteKeyFor("5702016911114", "10954") { if (it == "5702016911114") "lego-duplo" else null } })
    }

    @Test fun articleWhenBarcodeNotOnSite() {
        assertEquals("avtomobil-bazovyi", find("74299057854", "5785"))
        assertEquals(listOf("74299057854", "5785"), asked)
    }

    @Test fun nothingToSearch() {
        assertNull(find("", " "))
        assertEquals(emptyList<String>(), asked)
    }

    @Test fun notFound() {
        assertNull(find("1", "2"))
    }
}

/** Пакет цінників: спершу артикул 1С, потім штрихкод. */
class SiteKeyTagTest {
    private val site = mapOf("5785" to "avtomobil-bazovyi", "74299057854" to "by-barcode")
    private val asked = mutableListOf<String>()
    private fun find(barcode: String, article: String) = runBlocking {
        siteKeyForTag(barcode, article) { q -> asked += q; site[q] }
    }

    @Test fun articleFirstWhenOnSite() {
        assertEquals("avtomobil-bazovyi", find("74299057854", "5785"))
        assertEquals(listOf("5785"), asked)
    }

    @Test fun barcodeWhenArticleNotOnSite() {
        assertEquals("by-barcode", find("74299057854", "10954"))
        assertEquals(listOf("10954", "74299057854"), asked)
    }

    @Test fun barcodeWhenNoArticle() {
        assertEquals("by-barcode", find("74299057854", " "))
        assertEquals(listOf("74299057854"), asked)
    }

    @Test fun nothingToSearch() {
        assertNull(find("", " "))
        assertEquals(emptyList<String>(), asked)
    }

    @Test fun notFound() {
        assertNull(find("1", "2"))
        assertEquals(listOf("2", "1"), asked)
    }
}
