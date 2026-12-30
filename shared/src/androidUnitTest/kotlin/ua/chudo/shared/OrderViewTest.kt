package ua.chudo.shared

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.data.LookupResult
import ua.chudo.shared.data.OrderLine
import ua.chudo.shared.data.OrdersRepository
import ua.chudo.shared.data.PickupOrder
import ua.chudo.shared.data.Via
import ua.chudo.shared.ui.OrderFact
import ua.chudo.shared.ui.closedText
import ua.chudo.shared.ui.findOrderProduct
import ua.chudo.shared.ui.orderCount
import ua.chudo.shared.ui.orderFacts
import ua.chudo.shared.ui.orderLineQuery

/** Повна картка замовлення: відомості, лічильник, пошук товару й замовлення, яке 1С закрила, поки його читають. */
class OrderViewTest {
    private val line = OrderLine("5702018067512", "Конструктор", 2, article = "42233", code = "BOC1")
    private val order = PickupOrder("000308157", "", "29.12 о 18:31", 1247.0, paid = false, lines = listOf(line, line.copy(code = "BOC2", qty = 1)), store = "ЧО 62 Одеса", address = "вул. Новощіпний ряд, 2")

    @Test fun facts() {
        assertEquals(listOf("Магазин", "Час", "Оплата", "Сума"), orderFacts(order, "анкета").map { it.label })
        assertEquals(OrderFact("Магазин", "ЧО 62 Одеса", "вул. Новощіпний ряд, 2"), orderFacts(order, "анкета")[0])
        assertEquals("Оплата при отриманні", orderFacts(order, "")[2].value)
        val bare = order.copy(store = "", address = "", paid = null, total = 0.0, createdAt = "14:05")
        assertEquals(listOf(OrderFact("Магазин", "анкета"), OrderFact("Час", "сьогодні о 14:05")), orderFacts(bare, "анкета"))
        assertEquals("2 поз. · 3 шт", orderCount(order))
    }

    @Test fun productByBarcodeThenArticle() = runBlocking {
        val asked = mutableListOf<String>()
        val key = findOrderProduct(line) { code, _, _ ->
            asked += code
            if (code == "42233") LookupResult.Single(code, null, "lego-42233", Via.Direct) else LookupResult.NotFound(code, code, emptyList())
        }
        assertEquals("lego-42233", key)
        assertEquals(listOf("5702018067512", "42233"), asked)
        assertEquals("немає мережі — пошук, а не помилка", null, findOrderProduct(line) { _, _, _ -> error("network") })
        assertEquals("42233", orderLineQuery(line))
        assertEquals("Конструктор", orderLineQuery(line.copy(article = "", barcode = "")))
    }

    @Test fun closedOrderStaysOpen() = runBlocking {
        var reply = """[{"number":"1","paid":true,"total_kop":100,"comment":"","created":"14:05","store":"ЧО 62","address":"вул. 2","lines":[{"code":"B","name":"Гра","qty":1,"barcode":"","article":"","in_stock":1}]}]"""
        val repo = OrdersRepository(rpc = { _, _ -> reply })
        repo.load("shop"); repo.refresh()
        assertEquals("ЧО 62" to "вул. 2", repo.opened("1")!!.let { it.store to it.address })
        reply = "[]"; repo.refresh()
        assertEquals(0, repo.orders.value.size)
        assertEquals("картку ще читають", "1", repo.opened("1")?.number)
        assertEquals(null, repo.opened("2"))
        repo.load("інший магазин")
        assertEquals("чужих замовлень не видно", null, repo.opened("1"))
    }

    @Test fun historyKeepsClosedOrders() = runBlocking {
        val one = """{"number":"7","paid":true,"total_kop":100,"comment":"","created":"10:00","closed":"11:25","lines":[{"code":"B","name":"Гра","qty":1,"barcode":"","article":"","in_stock":null}]}"""
        var fail = false
        val repo = OrdersRepository(rpc = { name, _ -> if (name != "my_store_orders_history") "[]" else if (fail) error("network") else "[$one]" })
        repo.load("shop"); repo.refresh(); repo.refreshHistory()
        assertEquals("закрито сьогодні о 11:25", closedText(repo.history.value!!.single()))
        assertEquals("7", repo.opened("7")?.number)
        fail = true; repo.refreshHistory()
        assertEquals("без зв'язку історія лишається", 1 to true, repo.history.value?.size to repo.historyFailed.value)
        assertEquals("закрито 28.12 о 18:00", closedText(order.copy(closedAt = "28.12 о 18:00")))
        assertEquals("зникло зі списку без закриття", closedText(order))
        repo.load("інший магазин")
        assertEquals(null, repo.history.value)
    }
}
