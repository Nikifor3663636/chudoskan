package ua.chudo.shared

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import ua.chudo.shared.data.HistoryBadges
import ua.chudo.shared.data.HistoryItem

class HistoryBadgesTest {
    @Test fun bodyAsksByKeys() {
        val base = """{"query":"query(${'$'}q:String!,${'$'}n:Int!){products(search:${'$'}q,pageSize:${'$'}n){total_count items{id}}}","variables":{"q":"","n":1}}"""
        val o = Json.parseToJsonElement(HistoryBadges.body(base, listOf("a", "b"))).jsonObject
        assertEquals("query(\$k:[String],\$n:Int!){products(filter:{url_key:{in:\$k}},pageSize:\$n){total_count items{id}}}", o.getValue("query").jsonPrimitive.content)
        val vars = o.getValue("variables").jsonObject
        assertEquals(listOf("a", "b"), vars.getValue("k").jsonArray.map { it.jsonPrimitive.content })
        assertEquals("2", vars.getValue("n").jsonPrimitive.content)
        assertFalse("q" in vars)
    }

    @Test fun refreshesEveryEntry() {
        val old = HistoryItem("a", "Старий", "1", null, 10000)
        val new = HistoryItem("b", "Новий", "2", null, 20000, 2, listOf("Хіт"), 0.0)
        val gone = HistoryItem("c", "Знято", "3", null, 30000)
        val history = listOf(old, new, gone)
        assertEquals(listOf("a", "b", "c"), HistoryBadges.missing(history, emptySet()))
        assertEquals(listOf("a", "b"), HistoryBadges.missing(history, setOf("c")))
        fun found(id: Long, key: String) = ua.chudo.shared.core.ProductSummary(
            id, "x", "x", key, ".html", ua.chudo.shared.core.StockStatus.IN_STOCK, ua.chudo.shared.core.Price(80.0, 100.0, 20.0, "UAH"), null, false, listOf("Новинка"),
        )
        val merged = HistoryBadges.merge(history, listOf(found(9, "b"), found(1, "a")))
        fun fresh(h: HistoryItem, id: Long) = h.copy(priceKop = 8000, id = id, labels = listOf("Новинка"), discount = 20.0, regularKop = 10000)
        assertEquals(listOf(fresh(old, 1), fresh(new, 9), gone), merged)
    }
}
