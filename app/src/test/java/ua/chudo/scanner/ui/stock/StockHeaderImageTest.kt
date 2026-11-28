package ua.chudo.scanner.ui.stock

import org.junit.Assert.assertEquals
import org.junit.Test

class StockHeaderImageTest {
    @Test fun siteCardPhotoWins() {
        assertEquals("own.jpg", stockHeaderImage("own.jpg", "found.jpg"))
    }

    @Test fun productFrom1cGetsPhotoFoundOnSite() {
        assertEquals("found.jpg", stockHeaderImage(null, "found.jpg"))
        assertEquals("found.jpg", stockHeaderImage(" ", "found.jpg"))
    }

    @Test fun noPhotoAnywhereKeepsPlaceholder() {
        assertEquals(null, stockHeaderImage(null, null))
        assertEquals(null, stockHeaderImage("", ""))
    }
}
