package ua.chudo.shared

import kotlinx.coroutines.runBlocking
import ua.chudo.shared.data.BrandPage
import ua.chudo.shared.data.BrandPromo
import ua.chudo.shared.data.SiteBadges
import ua.chudo.shared.data.SiteBadgesStore
import ua.chudo.shared.data.PROMO_FIRST
import ua.chudo.shared.data.badgeIdsBody
import ua.chudo.shared.data.markedFilters
import ua.chudo.shared.data.markedFirst
import ua.chudo.shared.data.parseBadgeIds
import ua.chudo.shared.data.parseBrandPage
import ua.chudo.shared.data.parseRouteUid
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull

/** «Ексклюзив» і акції брендів — як на сайті (розмітка сторінок брендів 24.12.2026). */
class SiteBadgesTest {
    private val promo = """<span class="cho-badge-x"><span class="cho-badge__short">1+1=3</span><span class="cho-badge__desc">Третій у подарунок</span></span>"""
    private val sale = """<span class="co-badge__short">-25%</span>"""
    private fun page(vararg cards: String) = "<html>" + cards.withIndex().joinToString("") { (i, c) ->
        """<a><span class="product-image-container product-image-container-$i">$c</a><b>5%</span></b>"""
    }

    @Test fun promoOnAllGoods() {
        val p = parseBrandPage(page(sale + promo, promo))!!
        assertEquals("1+1=3", p.short); assertEquals("Третій у подарунок", p.description); assertEquals(false, p.fullPriceOnly)
    }

    @Test fun promoOnlyWithoutDiscount() = assertEquals(true, parseBrandPage(page(sale, promo))!!.fullPriceOnly)

    @Test fun promoEnded() {
        assertEquals(BrandPage(null, "", false, sure = true), parseBrandPage(page(sale, "")))
        // Самі знижки — ще невідомо, дивимось наступну сторінку.
        assertEquals(false, parseBrandPage(page(sale, sale))!!.sure)
        assertNull(parseBrandPage("<html>обслуговування</html>"))
    }

    @Test fun whoGetsBadge() {
        val b = SiteBadges(setOf(7), listOf(BrandPromo("trefl", "1+1=3", "Третій у подарунок", true, setOf(1, 2))), at = 1_000, preorder = setOf(11, 12))
        assertEquals("trefl", b.promo(1, discounted = false)?.brand)
        assertNull(b.promo(1, discounted = true)); assertNull(b.promo(3, discounted = false))
        assertEquals(true, b.isPreorder(11)); assertEquals(false, b.isPreorder(7))
        assertEquals(b, SiteBadges.decode(b.encode()))
        assertEquals(SiteBadges(), SiteBadges.decode(null)); assertEquals(SiteBadges(), SiteBadges.decode("зіпсовано"))
        // Старий запис без рядка передзамовлення читається як раніше.
        assertEquals(emptySet<Long>(), SiteBadges.decode("1000\n7\ntrefl\t1+1=3\tТретій у подарунок\t1\t1,2").preorder)
        // Дві доби без перевірки — акцій і передзамовлень не показуємо, ексклюзив лишається.
        val old = b.fresh(1_000 + SiteBadges.PROMO_KEEP_MS + 1)
        assertEquals(emptyList<BrandPromo>(), old.promos); assertEquals(true, old.isExclusive(7))
        assertEquals(emptySet<Long>(), old.preorder)
    }

    @Test fun idsFromAnswer() {
        assertEquals(setOf(5L, 60L), parseBadgeIds("""{"data":{"products":{"items":[{"id":5},{"id":60}]}}}"""))
        assertNull(parseBadgeIds("""{"errors":[{"message":"x"}]}"""))
        // Справжній JSON із запитом, який приймає сайт (у 3.3.113 зайва риска давала 400).
        val query = kotlinx.serialization.json.Json.parseToJsonElement(badgeIdsBody("tip", "41486")).let { (it as kotlinx.serialization.json.JsonObject)["query"] as kotlinx.serialization.json.JsonPrimitive }
        assertEquals("""{products(filter:{tip:{eq:"41486"}},pageSize:300){items{id}}}""", query.content)
        assertEquals("abc", parseRouteUid("""{"data":{"route":{"uid":"abc","product_count":2}}}"""))
        assertNull(parseRouteUid("""{"data":{"route":null}}"""))
    }

    @Test fun refreshReadsSiteAndKeepsOldOnFailure() = runBlocking {
        var saved: String? = null
        var broken = false
        var calls = 0
        val store = SiteBadgesStore({ saved }, { saved = it }, { url ->
            calls++
            if (broken) error("немає мережі")
            page(if ("lukky" in url) promo else "")
        }, { body ->
            when {
                "route" in body -> """{"data":{"route":{"uid":"pre","product_count":1}}}"""
                "category_uid" in body -> """{"data":{"products":{"items":[{"id":11}]}}}"""
                else -> """{"data":{"products":{"items":[{"id":${if ("tip" in body) 7 else 9}}]}}}"""
            }
        }, now = 0)
        val t = 100 * 3_600_000L
        store.refreshIfDue(t)
        assertEquals(true, store.state.value.isExclusive(7))
        assertEquals(true, store.state.value.isPreorder(11))
        assertEquals(listOf("lukky"), store.state.value.promos.map { it.brand })
        assertEquals(3, calls)
        store.refreshIfDue(t + 1); assertEquals(3, calls)
        broken = true
        store.refreshIfDue(t + SiteBadges.REFRESH_MS)
        assertEquals("lukky", store.state.value.promo(9, true)?.brand)
        assertEquals(true, store.state.value.isPreorder(11))
        store.refreshIfDue(t + SiteBadges.PROMO_KEEP_MS + 1)
        assertNull(store.state.value.promo(9, true))
        assertEquals(false, store.state.value.isPreorder(11))
        assertEquals(true, store.state.value.isExclusive(7))
    }

    private fun item(id: Long, stock: ua.chudo.shared.core.StockStatus = ua.chudo.shared.core.StockStatus.IN_STOCK, price: Double = 100.0, vararg labels: String) =
        ua.chudo.shared.core.ProductSummary(id, "a$id", "Товар $id", "k$id", ".html", stock, ua.chudo.shared.core.Price(price, 100.0, 100 - price, "UAH"), null, false, labels.toList())

    @Test fun catalogMarkedFirst() {
        val site = SiteBadges(setOf(3, 50, 51), listOf(BrandPromo("trefl", "1+1=3", "", true, setOf(4, 60, 61))))
        val out = ua.chudo.shared.core.StockStatus.OUT_OF_STOCK
        val page = listOf(item(1), item(2, price = 80.0), item(3), item(4), item(5, labels = arrayOf("Хіт")), item(6, labels = arrayOf("Новинка")))
        // 50 — ексклюзив не з першої сторінки; 51 немає в наявності; 61 зі знижкою (у Trefl без мітки); 70 без мітки взагалі.
        val marked = listOf(item(50), item(51, out), item(60), item(61, price = 70.0), item(70), item(3))
        assertEquals(listOf(3L, 50L, 4L, 60L, 6L, 5L, 2L, 1L), markedFirst(page, marked, site).map { it.id })
        assertEquals(PROMO_FIRST, markedFirst(emptyList(), (100L..200L).map { item(it) }, SiteBadges(promos = listOf(BrandPromo("lukky", "1+1=3", "", false, (100L..200L).toSet())))).size)
        assertEquals(listOf(1L, 2L), markedFirst(listOf(item(1), item(2)), emptyList(), SiteBadges()).map { it.id })
    }

    @Test fun catalogAsksOnlyForLiveMarks() {
        val site = SiteBadges(setOf(3), listOf(BrandPromo("lukky", "1+1=3", "", false, setOf(4))))
        assertEquals(listOf(ua.chudo.shared.core.ResolvedFilter("tip", listOf("41486")), ua.chudo.shared.core.ResolvedFilter("torgovaya_marka", listOf("9259"))), markedFilters(site, emptyList()))
        assertEquals(listOf("tip"), markedFilters(site, listOf(ua.chudo.shared.core.ResolvedFilter("torgovaya_marka", listOf("1")))).map { it.code })
        assertEquals(emptyList<ua.chudo.shared.core.ResolvedFilter>(), markedFilters(SiteBadges(), emptyList()))
    }

    @Test fun exclusiveSectionIsNotPromoOrSiteCategory() {
        assertEquals("шлях розділу не плутаємо з акцією мережі", null, ua.chudo.shared.data.PromoGoods.parse(ua.chudo.shared.data.EXCLUSIVE_PATH))
        assertEquals("tip" to listOf("41486"), ua.chudo.shared.data.EXCLUSIVE_FILTER.let { it.code to it.values })
        val out = item(7).copy(stock = ua.chudo.shared.core.StockStatus.OUT_OF_STOCK)
        assertEquals("немає на сайті — у кінець", listOf(8L, 7L), markedFirst(listOf(out, item(8)), emptyList(), SiteBadges(setOf(7, 8))).map { it.id })
    }

    @Test fun preorderSectionIsOnePlainSitePage() {
        assertEquals("шлях розділу не плутаємо з акцією мережі", null, ua.chudo.shared.data.PromoGoods.parse(ua.chudo.shared.data.PREORDER_PATH))
        assertNotEquals(ua.chudo.shared.data.EXCLUSIVE_PATH, ua.chudo.shared.data.PREORDER_PATH)
        assertEquals("сторінка сайту — категорія без фільтрів", false, "/f/" in ua.chudo.shared.data.PREORDER_PAGE)
        assertEquals(true, ua.chudo.shared.data.PREORDER_PAGE.endsWith(".html") && !ua.chudo.shared.data.PREORDER_PAGE.startsWith("/"))
    }
}
