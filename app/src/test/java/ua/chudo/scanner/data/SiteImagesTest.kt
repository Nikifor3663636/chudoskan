package ua.chudo.scanner.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import uniffi.chudo_core.ProductSummary
import uniffi.chudo_core.StockStatus

class SiteImagesTest {
    private fun p(article: String, image: String?, exact: Boolean) =
        ProductSummary(1, article, "Товар", "p", ".html", StockStatus.IN_STOCK, null, image, exact)

    @Test fun takesPhotoOfSingleExactMatchOnly() {
        assertEquals("a.jpg", exactImage(listOf(p("1", "a.jpg", true), p("2", "b.jpg", false))))
        assertNull(exactImage(listOf(p("1", "a.jpg", true), p("2", "b.jpg", true))))
        assertNull(exactImage(listOf(p("1", "a.jpg", false))))
        assertNull(exactImage(listOf(p("1", "", true))))
    }

    @Test fun articleFirstThenBarcodeAndCached() = runBlocking {
        val asked = mutableListOf<String>()
        val images = SiteImages { q ->
            asked += q
            if (q == "4820000000001") listOf(p("X", "x.jpg", true)) else emptyList()
        }
        assertEquals("x.jpg", images.image("4820000000001", "60510"))
        assertEquals(listOf("60510", "4820000000001"), asked)
        assertEquals("x.jpg", images.image("4820000000001", "60510"))
        assertEquals(2, asked.size)
        assertEquals("x.jpg", images.cached("4820000000001"))
    }

    @Test fun networkErrorIsNotRemembered() = runBlocking {
        var fail = true
        val images = SiteImages { if (fail) error("offline") else listOf(p("1", "a.jpg", true)) }
        assertNull(images.image("1", "1"))
        fail = false
        assertEquals("a.jpg", images.image("1", "1"))
    }
}
