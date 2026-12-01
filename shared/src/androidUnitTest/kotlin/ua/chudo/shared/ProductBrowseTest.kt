package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ua.chudo.shared.ui.ProductBrowse
import ua.chudo.shared.ui.ProductRef
import ua.chudo.shared.ui.StockBrowse

class ProductBrowseTest {
    @Test fun neighboursByUrlKey() {
        ProductBrowse.ofKeys(listOf("a", "b", "c", "b"))
        val i = ProductBrowse.indexOf("b", emptyList())
        assertEquals(1, i)
        assertEquals(ProductRef(urlKey = "a"), ProductBrowse.neighbor(i, -1))
        assertEquals(ProductRef(urlKey = "c"), ProductBrowse.neighbor(i, 1))
        assertNull(ProductBrowse.neighbor(ProductBrowse.indexOf("c", emptyList()), 1))
        // Картку відкрили не зі списку — гортати нікуди.
        assertNull(ProductBrowse.neighbor(ProductBrowse.indexOf("zzz", emptyList()), 1))
    }

    @Test fun neighboursByCodeFromHighlights() {
        ProductBrowse.ofCodes(listOf("ART1", "", "4820001"))
        val i = ProductBrowse.indexOf("lego-site-key", listOf(null, "ART1"))
        assertEquals(0, i)
        assertEquals(ProductRef(code = "4820001"), ProductBrowse.neighbor(i, 1))
    }

    @Test fun stockNeighbours() {
        StockBrowse.codes = listOf("1", "2", "3")
        assertEquals("1", StockBrowse.neighbor("2", -1))
        assertEquals("3", StockBrowse.neighbor("2", 1))
        assertNull(StockBrowse.neighbor("3", 1))
        assertNull(StockBrowse.neighbor("9", 1))
    }
}
