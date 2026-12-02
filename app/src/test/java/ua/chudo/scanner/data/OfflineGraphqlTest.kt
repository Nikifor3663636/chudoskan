package ua.chudo.scanner.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

/**
 * Копія сайту без інтернету: впізнаємо запити застосунку й відповідаємо у форматі сайту.
 * Тіла запитів і розбір відповідей — справжнім ядром (core/target/release), як у RustStockReportTest.
 */
class OfflineGraphqlTest {
    companion object {
        private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "core/Cargo.toml").exists() }
        private val lib = File(root, "core/target/release")

        @BeforeClass @JvmStatic fun setUp() {
            System.setProperty("jna.library.path", lib.absolutePath)
        }
    }

    private fun coreBuilt() = lib.listFiles().orEmpty().any { it.name.startsWith("chudo_core.") || it.name.startsWith("libchudo_core.") } &&
        runCatching { uniffi.chudo_core.internalEan13("x") }.isSuccess

    private val summary = Json.parseToJsonElement(
        """{"id":64103,"external_id":"10698","name":"Конструктор LEGO City","url_key":"lego-city","url_suffix":".html",
           "stock_status":"IN_STOCK","price_range":{"minimum_price":{"regular_price":{"value":999,"currency":"UAH"},
           "final_price":{"value":899,"currency":"UAH"},"discount":{"percent_off":10}}},
           "small_image":{"url":"https://x/a.jpg"},"categories":[{"id":27}]}""",
    ).jsonObject
    private val details = Json.parseToJsonElement(
        """{"only_x_left_in_stock":null,"description":{"html":"<p>Опис</p>"},"media_gallery":[{"url":"https://x/b.jpg","position":1,"disabled":false}],
           "categories":[{"id":27,"uid":"Mjc=","name":"Конструктори","level":2}],"specifications":[{"code":"age","label":"Вік","value":"6+"}]}""",
    ).jsonObject

    @Test fun recognisesAppRequests() {
        assumeTrue(coreBuilt())
        assertEquals(OfflineGraphql.Search("lego city", 20), OfflineGraphql.parse(uniffi.chudo_core.buildSearchBody("lego city", 20u)))
        assertEquals(OfflineGraphql.Details("lego-city"), OfflineGraphql.parse(uniffi.chudo_core.buildDetailsBody("lego-city")))
        assertEquals(OfflineGraphql.Category(27, 60), OfflineGraphql.parse(uniffi.chudo_core.buildCategoryProductsBody("Mjc=", 60u)))
        assertEquals(OfflineGraphql.Route("konstruktory"), OfflineGraphql.parse(uniffi.chudo_core.buildRouteBody("konstruktory.html")))
        assertEquals(OfflineGraphql.FilterOptions, OfflineGraphql.parse(uniffi.chudo_core.buildFilterOptionsBody("Mjc=")))
        // Категорія з фільтрами за атрибутами без інтернету не відтворюється — віддаємо, як було.
        val filtered = uniffi.chudo_core.buildFilteredProductsBody(
            "Mjc=", listOf(uniffi.chudo_core.ResolvedFilter("seriya", listOf("12"))), 60u,
        )
        assertNull(OfflineGraphql.parse(filtered))
        assertNull(OfflineGraphql.parse(uniffi.chudo_core.buildSearchBody("  ", 20u)))
        assertNull(OfflineGraphql.parse("не JSON"))
    }

    @Test fun answersParseLikeTheSite() {
        assumeTrue(coreBuilt())
        val list = uniffi.chudo_core.parseSearch(OfflineGraphql.products(listOf(summary)), "10698")
        assertEquals(1, list.size)
        assertEquals("lego-city", list[0].urlKey)
        assertTrue("точний артикул позначено", list[0].exactMatch)

        val card = uniffi.chudo_core.parseDetails(OfflineGraphql.products(listOf(OfflineGraphql.merge(summary, details))))
        assertEquals("Конструктор LEGO City", card.name)
        assertTrue(card.description.contains("Опис"))

        val route = uniffi.chudo_core.parseRouteCategory(OfflineGraphql.route("Mjc=", 3))
        assertEquals("Mjc=", route?.uid)
        assertEquals(3u, route?.count)
        assertNull(uniffi.chudo_core.parseRouteCategory(OfflineGraphql.route(null, 0)))
        assertNull(uniffi.chudo_core.resolveMenuFilters(listOf(OfflineGraphql.NO_FILTERS), listOf(uniffi.chudo_core.MenuFilter("seriya", listOf("lego")))))
    }

    @Test fun helpers() {
        assertEquals(27, OfflineGraphql.categoryId("Mjc="))
        assertNull(OfflineGraphql.categoryId("не base64"))
        assertEquals("konstruktory/lego", OfflineGraphql.routePath("/konstruktory/lego.html?p=2"))
        assertEquals("me10533", OfflineGraphql.key("ME 1053-3"))
        assertEquals(listOf("lego", "city"), OfflineGraphql.words("  LEGO   City "))
    }
}
