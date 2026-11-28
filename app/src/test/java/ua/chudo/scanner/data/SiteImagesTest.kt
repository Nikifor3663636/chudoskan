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

    @Test fun oneCArticleWithPhotoFileIsSplit() {
        assertEquals(OneCArticle("42233", "boc354839"), parseOneCArticle("42233, BOC354839.jpg"))
        assertEquals(OneCArticle("", "boc329894"), parseOneCArticle(", BOC329894.jpg"))
        assertEquals(OneCArticle("15AUDME3-U4", null), parseOneCArticle("15AUDME3-U4"))
        assertEquals("5785", cleanArticle("5785, ODR019749.jpg"))
    }

    @Test fun photoFileMatchesSiteImage() {
        val lego = p("42233", "https://site/media/catalog/b/o/boc354839_1.jpg", false)
        val other = p("1", "https://site/media/catalog/o/d/odr0_1.jpg", false)
        assertEquals(lego.image, photoImage(listOf(other, lego), "boc354839"))
        assertNull(photoImage(listOf(other), "boc354839"))
        assertNull(photoImage(listOf(lego), null))
    }

    // Як у звіті 1С: пошук за «42233» знаходить товар, але не точним збігом — фото беремо за назвою файлу.
    @Test fun realOneCRowGetsPhotoByCleanArticle() = runBlocking {
        val asked = mutableListOf<String>()
        val images = SiteImages { q ->
            asked += q
            if (q == "42233") listOf(p("980df10f", "https://site/b/o/boc354839_1.jpg", false)) else emptyList()
        }
        assertEquals("https://site/b/o/boc354839_1.jpg", images.image("BOC354839", "42233, BOC354839.jpg"))
        assertEquals("42233", asked.first())
    }
}
