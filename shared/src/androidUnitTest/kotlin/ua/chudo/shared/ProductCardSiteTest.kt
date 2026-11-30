package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import ua.chudo.shared.core.Core
import ua.chudo.shared.core.ProductSummary
import ua.chudo.shared.core.Spec
import ua.chudo.shared.core.StockStatus
import ua.chudo.shared.data.CardLabel
import ua.chudo.shared.data.SIMILAR_LIMIT
import ua.chudo.shared.data.cardLabels
import ua.chudo.shared.data.similarOf
import ua.chudo.shared.data.visibleSpecs
import java.io.File

/** Картка як на сайті: мітки, характеристики, «Схожі товари» — і що ядро віддає їх у веб/iPhone. */
class ProductCardSiteTest {
    companion object {
        private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "core/Cargo.toml").exists() }
        private val lib = File(root, "core/target/debug")

        @BeforeClass @JvmStatic fun setUp() {
            System.setProperty("jna.library.path", lib.absolutePath)
        }
    }

    private fun p(id: Long) = ProductSummary(id, "A$id", "Товар $id", "k$id", ".html", StockStatus.IN_STOCK, exactMatch = false)

    @Test fun labelsInSiteOrder() {
        assertEquals(listOf(CardLabel.NEW, CardLabel.HIT, CardLabel.PROMO), cardLabels(listOf("Акція", "Хіт", "Новинка")))
        assertEquals(listOf(CardLabel.NEW, CardLabel.PROMO), cardLabels(listOf("Акція"), highlightNew = true))
        assertEquals(emptyList<CardLabel>(), cardLabels(emptyList()))
    }

    @Test fun similarAndSpecs() {
        val similar = similarOf(listOf(p(1), p(2), p(2), p(3)) + (4L..20L).map(::p), selfId = 2)
        assertEquals(SIMILAR_LIMIT, similar.size)
        assertEquals(listOf(1L, 3L), similar.take(2).map { it.id })
        val specs = (1..6).map { Spec("Назва $it", "Значення $it") }
        assertEquals(4, visibleSpecs(specs, false).size)
        assertEquals(6, visibleSpecs(specs, true).size)
    }

    // Справжнє ядро: нові поля доходять до Kotlin-моделі веб-версії.
    @Test fun coreSendsLabelsSpecsAndSimilarCategory() {
        assumeTrue(lib.listFiles().orEmpty().any { it.name.startsWith("chudo_core.") || it.name.startsWith("libchudo_core.") })
        val body = """{"data":{"products":{"items":[{"id":30278,"external_id":"NV0038","name":"Прилад нічного бачення Kon-Tiki (NV0038)",
            "url_key":"nv","stock_status":"IN_STOCK",
            "price_range":{"minimum_price":{"regular_price":{"value":879},"final_price":{"value":539}}},
            "categories":[{"id":30,"uid":"MzA=","level":2,"product_count":25675},{"id":90,"uid":"OTA=","level":4,"product_count":24},
                          {"id":550,"uid":"NTUw","level":2,"product_count":287}],
            "specifications":[{"code":"brend","label":"Виробник","value":"Kon-Tiki"}]}]}}}"""
        val d = Core.parseDetails(body)
        assertEquals(listOf("Хіт", "Акція"), d.labels)
        assertEquals(listOf(Spec("Виробник", "Kon-Tiki")), d.specs)
        assertEquals("OTA=", d.similarUid)
        assertEquals(listOf("Хіт", "Акція"), Core.parseSearch(body, "").single().labels)
    }
}
