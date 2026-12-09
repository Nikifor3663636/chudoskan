package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoPackTest {
    private val big = "https://chudo-ostriv.com.ua/media/catalog/product/cache/74c1057f7991b4edb2bc7bdaa94de933/b/o/boc354883_1.jpg"

    @Test fun sameNameForEverySizeOfOnePhoto() {
        assertEquals("b_o_boc354883_1.jpg", photoPackName(big))
        assertEquals("b_o_boc354883_1.jpg", photoPackName("https://chudo-ostriv.com.ua/media/catalog/product/b/o/boc354883_1.jpg?v=2"))
    }

    @Test fun notProductPhotos() {
        assertNull(photoPackName("https://chudo-ostriv.com.ua/static/frontend/placeholder/small_image.jpg"))
        assertNull(photoPackName("https://chudo-ostriv.com.ua/media/catalog/product/placeholder/default/x.jpg"))
        assertNull(photoPackName("https://example.com/a.jpg"))
    }

    @Test fun thumbnailOfSitePhoto() {
        assertEquals(
            "https://chudo-ostriv.com.ua/media/catalog/product/cache/$SITE_THUMB_CACHE/b/o/boc354883_1.jpg",
            photoThumbUrl(big),
        )
    }

    @Test fun smallImageFromSummary() {
        assertEquals(
            "https://x/media/catalog/product/a.jpg",
            siteSmallImage("""{"id":1,"small_image":{"url":"https:\/\/x\/media\/catalog\/product\/a.jpg"},"name":"n"}"""),
        )
        assertNull(siteSmallImage("""{"small_image":{"url":"https://x/static/placeholder/small_image.jpg"}}"""))
    }

    @Test fun localPhotoFirstWithoutSiteSearch() = kotlinx.coroutines.runBlocking {
        var searched = 0
        val images = SiteImages(local = { photo, _ -> if (photo == "boc1") "local.jpg" else null }) { searched++; emptyList() }
        assertEquals("local.jpg", images.image("482", "42233, BOC1.jpg"))
        assertEquals(0, searched)
    }

    @Test fun dnsQueryAndAnswer() {
        val q = dnsQueryA("chudo-ostriv.com.ua")
        // заголовок 12 Б + «chudo-ostriv»(1+12) «com»(1+3) «ua»(1+2) + 0 + тип/клас 4 Б
        assertEquals(12 + 13 + 4 + 3 + 1 + 4, q.size)
        // Відповідь: питання + CNAME (пропускаємо) + A 104.21.5.7 через стиснене ім'я.
        val answer = q.copyOf().also { it[2] = 0x81.toByte(); it[3] = 0x80.toByte(); it[7] = 2 } +
            byteArrayOf(0xc0.toByte(), 12, 0, 5, 0, 1, 0, 0, 0, 60, 0, 2, 0xc0.toByte(), 12) +
            byteArrayOf(0xc0.toByte(), 12, 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, 104, 21, 5, 7)
        val ips = dnsAnswersA(answer)
        assertEquals(1, ips.size)
        assertEquals(listOf(104, 21, 5, 7), ips[0].map { it.toInt() and 0xff })
    }
}
