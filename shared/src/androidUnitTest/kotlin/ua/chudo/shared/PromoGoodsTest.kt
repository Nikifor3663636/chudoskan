package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ua.chudo.shared.data.PromoCampaign
import ua.chudo.shared.data.PromoGoods

class PromoGoodsTest {
    private fun promo(title: String, brand: String = "", supplier: String = "", status: String = "Діє", terms: String = "") =
        PromoCampaign(title, brand, supplier, "", "", status, listOf("Умови" to terms))

    private fun of(c: PromoCampaign, vararg other: PromoCampaign) = PromoGoods.of(c, listOf(c) + other)

    @Test fun runningPromoByBrandAndDiscount() {
        val terms = "Знижка на обраний асортимент (стара/нова ціна): від 18% до 43%"
        assertEquals(PromoGoods(listOf("Funko", "Baby Born"), true, 18..43), of(promo("Кіддісвіт", "Funko, Baby Born та ще 10", terms = terms)))
        assertEquals(20..20, of(promo("Мемо", "Memo Games", terms = "Знижка на обраний асортимент: 20%"))!!.percent)
        assertEquals(true, of(promo("Укртойс", "Maisto", status = "Розпродаж залишків", terms = terms))!!.saleOnly)
    }

    @Test fun wholeBrandWhenEndedOrThirdFree() {
        val terms = "Знижка: від 29% до 44%"
        assertEquals(PromoGoods(listOf("Brushme"), false), of(promo("Брашмі", "Brushme", status = "Завершено", terms = terms)))
        assertEquals(PromoGoods(listOf("Lukky"), false), of(promo("Акція Lukky 1+1=3 30.11.26-13.01.2027")))
    }

    @Test fun brandFromTitleOrSupplier() {
        assertEquals(listOf("LEGO"), of(promo("Акція Лего ЧП 23.11-31.12.26"))!!.brands)
        val toy = promo("Маркдаун", "Barbie, Uno", "Тойдіко")
        assertEquals(PromoGoods(listOf("Barbie", "Uno"), true), of(promo("Акція Тойдіко 03.12.26 - 13.01.27"), toy))
        assertNull(of(promo("Механіка акції «ЗНАЙДИ СВОЮ ЗНИЖКУ!» на грудень 2026"), toy))
    }

    @Test fun pathRoundTrip() {
        listOf(PromoGoods(listOf("10/10 TOYS", "K-POP"), true, 9..43), PromoGoods(listOf("Стратег"), false)).forEach { assertEquals(it, PromoGoods.parse(it.path)) }
        assertNull(PromoGoods.parse("/ua/konstruktory.html"))
    }

    @Test fun brandIdsFromSite() {
        val json = """{"data":{"products":{"aggregations":[{"attribute_code":"price","options":[]},{"attribute_code":"torgovaya_marka","options":[
            {"label":"LUKKY","value":"9259"},{"label":"GLO-UP Girls","value":"7"},{"label":"Disney","value":"1"},{"label":"Disney Plush","value":"2"}]}]}}}"""
        assertEquals(listOf("9259", "7", "1"), PromoGoods(listOf("Lukky", "GLO-UP", "Disney", "Невідома"), true).brandIds(json))
        val q = kotlinx.serialization.json.Json.parseToJsonElement(PromoGoods.BRANDS_BODY)
        assertEquals(true, "category_uid:{eq:\"MzA=\"}" in (q as kotlinx.serialization.json.JsonObject).getValue("query").let { (it as kotlinx.serialization.json.JsonPrimitive).content })
    }

    @Test fun keepsDiscountsFromTerms() {
        fun item(id: Long, percent: Double) = ua.chudo.shared.core.ProductSummary(
            id, "a", "Товар", "k$id", ".html", ua.chudo.shared.core.StockStatus.IN_STOCK, ua.chudo.shared.core.Price(1.0, 1.0, percent, "UAH"), null, false, emptyList(),
        )
        val items = listOf(item(1, 30.61), item(2, 32.4), item(3, 15.0))
        assertEquals(listOf(1L, 2L), PromoGoods(listOf("x"), true, 31..32).fitting(items).map { it.id })
        assertEquals(3, PromoGoods(listOf("x"), true, 60..70).fitting(items).size)
        assertEquals(3, PromoGoods(listOf("x"), true).fitting(items).size)
    }
}
