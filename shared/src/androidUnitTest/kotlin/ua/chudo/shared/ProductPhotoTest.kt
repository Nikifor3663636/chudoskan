package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.data.OrderLine
import ua.chudo.shared.ui.PhotoSource
import ua.chudo.shared.ui.orderPhotoStrip
import ua.chudo.shared.ui.photoSource

/** Фото в списках: готова адреса — одразу, без неї — пошук у копії сайту; у замовленні — до чотирьох фото й «+N». */
class ProductPhotoTest {
    @Test fun knownAddressIsUsedAsIs() {
        assertEquals(PhotoSource.Direct("https://x/a.jpg"), photoSource("https://x/a.jpg", "4820123456781", "", ""))
    }

    @Test fun missingAddressIsLookedUpByAnyCode() {
        assertEquals(PhotoSource.Lookup, photoSource(null, "4820123456781", "", ""))
        assertEquals(PhotoSource.Lookup, photoSource("", "", "HNW46", ""))
        assertEquals(PhotoSource.Lookup, photoSource(" ", "", "", "Машинка Hot Wheels"))
        assertEquals(PhotoSource.Lookup, photoSource(null, "", "", "", code = "BOC305117"))
    }

    @Test fun nothingToLookUpKeepsIcon() {
        assertEquals(PhotoSource.None, photoSource(null, "", " ", ""))
    }

    @Test fun orderStripShowsUpToFourPhotos() {
        val lines = (1..6).map { OrderLine("$it", "Товар $it", 1) }
        assertEquals(4 to 0, orderPhotoStrip(lines.take(4)).let { it.first.size to it.second })
        assertEquals(3 to 3, orderPhotoStrip(lines).let { it.first.size to it.second })
        assertEquals(listOf("1", "2", "3"), orderPhotoStrip(lines).first.map { it.barcode })
        assertEquals(0 to 0, orderPhotoStrip(emptyList()).let { it.first.size to it.second })
    }
}
