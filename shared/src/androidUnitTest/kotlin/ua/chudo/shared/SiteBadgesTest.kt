package ua.chudo.shared

import kotlinx.coroutines.runBlocking
import ua.chudo.shared.data.BrandPage
import ua.chudo.shared.data.BrandPromo
import ua.chudo.shared.data.SiteBadges
import ua.chudo.shared.data.SiteBadgesStore
import ua.chudo.shared.data.badgeIdsBody
import ua.chudo.shared.data.parseBadgeIds
import ua.chudo.shared.data.parseBrandPage
import org.junit.Test
import org.junit.Assert.assertEquals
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
        val b = SiteBadges(setOf(7), listOf(BrandPromo("trefl", "1+1=3", "Третій у подарунок", true, setOf(1, 2))), at = 1_000)
        assertEquals("trefl", b.promo(1, discounted = false)?.brand)
        assertNull(b.promo(1, discounted = true)); assertNull(b.promo(3, discounted = false))
        assertEquals(b, SiteBadges.decode(b.encode()))
        assertEquals(SiteBadges(), SiteBadges.decode(null)); assertEquals(SiteBadges(), SiteBadges.decode("зіпсовано"))
        // Дві доби без перевірки — акцій не показуємо, ексклюзив лишається.
        val old = b.fresh(1_000 + SiteBadges.PROMO_KEEP_MS + 1)
        assertEquals(emptyList<BrandPromo>(), old.promos); assertEquals(true, old.isExclusive(7))
    }

    @Test fun idsFromAnswer() {
        assertEquals(setOf(5L, 60L), parseBadgeIds("""{"data":{"products":{"items":[{"id":5},{"id":60}]}}}"""))
        assertNull(parseBadgeIds("""{"errors":[{"message":"x"}]}"""))
        // Справжній JSON із запитом, який приймає сайт (у 3.3.113 зайва риска давала 400).
        val query = kotlinx.serialization.json.Json.parseToJsonElement(badgeIdsBody("tip", "41486")).let { (it as kotlinx.serialization.json.JsonObject)["query"] as kotlinx.serialization.json.JsonPrimitive }
        assertEquals("""{products(filter:{tip:{eq:"41486"}},pageSize:300){items{id}}}""", query.content)
    }

    @Test fun refreshReadsSiteAndKeepsOldOnFailure() = runBlocking {
        var saved: String? = null
        var broken = false
        var calls = 0
        val store = SiteBadgesStore({ saved }, { saved = it }, { url ->
            calls++
            if (broken) error("немає мережі")
            page(if ("lukky" in url) promo else "")
        }, { body -> """{"data":{"products":{"items":[{"id":${if ("tip" in body) 7 else 9}}]}}}""" }, now = 0)
        val t = 100 * 3_600_000L
        store.refreshIfDue(t)
        assertEquals(true, store.state.value.isExclusive(7))
        assertEquals(listOf("lukky"), store.state.value.promos.map { it.brand })
        assertEquals(3, calls)
        store.refreshIfDue(t + 1); assertEquals(3, calls)
        broken = true
        store.refreshIfDue(t + SiteBadges.REFRESH_MS)
        assertEquals("lukky", store.state.value.promo(9, true)?.brand)
        store.refreshIfDue(t + SiteBadges.PROMO_KEEP_MS + 1)
        assertNull(store.state.value.promo(9, true))
        assertEquals(true, store.state.value.isExclusive(7))
    }
}
