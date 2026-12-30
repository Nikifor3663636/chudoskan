package ua.chudo.scanner.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import uniffi.chudo_core.ProductSummary
import uniffi.chudo_core.StockStatus

class SiteImagesTest {
    private fun exactP(article: String, image: String) = ProductSummary(1, article, "Товар", "p", ".html", StockStatus.IN_STOCK, null, image, true)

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

    private fun named(name: String, image: String) =
        ProductSummary(1, "x", name, "p", ".html", StockStatus.IN_STOCK, null, image, false)

    @Test fun codeFromNameIsSearchedAsArticle() {
        assertEquals(listOf("200471"), nameCodes("200471 Пазл на 28 елементів «Paw Patrol. Молодші патрульні»"))
        assertEquals(listOf("11396"), nameCodes("11396 PERFETTI драже жув. Mentos Веселка 37 г"))
        assertEquals(emptyList<String>(), nameCodes("\"Крейда для малювання на асфальті\"тонка 18 шт укр (24)"))
    }

    @Test fun nameQueriesAreShortPhrasesWithoutQuotesAndCode() {
        assertEquals(listOf("Multi truck вантажівка", "Multi truck"), nameQueries("\"Multi truck\"вантажівка"))
        assertEquals(listOf("Пазл на 28", "Пазл на"), nameQueries("200471 Пазл на 28 елементів"))
        assertEquals(emptyList<String>(), nameQueries("Lego"))
    }

    // Справжня відповідь сайту на «Multi truck»: беремо саме «вантажівку», а не з конструктором чи кеглями.
    @Test fun nameImagePrefersSameWordsInOrder() {
        val site = listOf(
            named("Вантажівка з конструктором Wader Multi truck (39221)", "constructor.jpg"),
            named("Ігровий набір Wader Multi truck вантажівка з трактором (39219)", "tractor.jpg"),
            named("Машинка Wader Multi truck вантажівка з кеглями (39220)", "skittles.jpg"),
            named("Машинка Wader Multi truck вантажівка (39217)", "truck.png"),
            named("Машинка Wader Multi truck пожежна (39218)", "fire.jpg"),
        )
        assertEquals("truck.png", nameImage(site, "\"Multi truck\"вантажівка"))
        assertEquals("skittles.jpg", nameImage(site, "\"Multi truck\"вантажівка з кеглями"))
    }

    @Test fun nameImageNeedsMostWords() {
        val site = listOf(named("Набір канцелярський Kangaru (8785)", "k.jpg"))
        assertNull(nameImage(site, "11396 PERFETTI драже жув. Mentos Веселка 37 г"))
        val chalk = listOf(named("Крейда для малювання Danko Toys на асфальті, тонкі (MEL-02-04U)", "chalk.jpg"))
        assertEquals("chalk.jpg", nameImage(chalk, "\"Крейда для малювання на асфальті\"тонка 18 шт укр (24)"))
    }

    @Test fun nameIsTheLastResort() = runBlocking {
        val asked = mutableListOf<String>()
        val images = SiteImages { q ->
            asked += q
            if (q == "Multi truck") listOf(named("Машинка Wader Multi truck вантажівка (39217)", "truck.png")) else emptyList()
        }
        assertEquals("truck.png", images.image("4820000000002", "", "\"Multi truck\"вантажівка"))
        assertEquals(listOf("4820000000002", "Multi truck вантажівка", "Multi truck"), asked)
    }

    // Новинки з сайту без штрихкоду: у кожної — своє фото, а не одне на всіх.
    @Test fun productsWithoutBarcodeDoNotShareOnePhoto() = runBlocking {
        val images = SiteImages { q ->
            when (q) {
                "5320284" -> listOf(exactP("5320284", "crane.jpg"))
                "5320285" -> listOf(exactP("5320285", "loader.jpg"))
                else -> emptyList()
            }
        }
        assertEquals("crane.jpg", images.image("", "5320284", "Автоконструктор 3в1 Otamanko Кран"))
        assertEquals("loader.jpg", images.image("", "5320285", "Автоконструктор 3в1 Otamanko Навантажувач"))
        assertEquals("crane.jpg", images.cached("", "5320284", "Автоконструктор 3в1 Otamanko Кран"))
    }

    /** Артикул 9903 на сайті — і в біговела, і в 3D-ручки: фото за назвою; незрозуміло — значок. */
    @Test fun sameArticlePicksByName() {
        val list = listOf(
            ProductSummary(1, "9903", "Біговел SEVEN POLSKA (9903)", "p", ".html", StockStatus.IN_STOCK, null, "bike.jpg", true),
            ProductSummary(2, "9903", "3D-ручка 3D Pen (9903)", "p", ".html", StockStatus.IN_STOCK, null, "pen.jpg", true),
            ProductSummary(3, "9903A", "3D-ручка 3D Pen (9903A)", "p", ".html", StockStatus.IN_STOCK, null, "penA.jpg", false),
        )
        assertEquals("pen.jpg", sameArticleImage(list, "3D-ручка 3D Pen (9903)"))
        assertEquals(null, sameArticleImage(list, "Лялька Барбі"))
    }
}
