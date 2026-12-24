package ua.chudo.scanner.print

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.scanner.data.DemoOrders
import ua.chudo.scanner.data.OrderResult
import ua.chudo.scanner.data.OrderStage
import ua.chudo.scanner.data.OrdersMode
import ua.chudo.scanner.data.OrdersRepository
import ua.chudo.scanner.data.OrdersSource
import ua.chudo.scanner.data.ScanResult
import ua.chudo.scanner.data.parseStoreOrders
import ua.chudo.scanner.ui.orders.goods
import ua.chudo.scanner.ui.orders.orderLineCode
import ua.chudo.scanner.ui.orders.orderResultText
import ua.chudo.scanner.ui.orders.orderedAt
import ua.chudo.scanner.ui.orders.unpickedTexts

/** Сборка заказа сканером: +1 к строке, лишнее и чужое не считается, всё собрано → «Завершені». */
class OrdersTest {
    @Test fun pickingByScanner() {
        val repo = OrdersRepository(DemoOrders).apply { load("shop") }
        val current = repo.current()!!
        assertEquals("100045790", current.number)
        assertEquals(3 to 5, current.picked to current.items)

        assertEquals(ScanResult.NotInOrder, repo.scan("4006381333931"))
        assertEquals(ScanResult.AlreadyEnough, repo.scan("5702016911114")) // LEGO уже 2/2
        assertTrue(repo.scan("6903317562084") is ScanResult.Added)
        assertTrue(repo.scan("6903317562084") is ScanResult.Completed)
        assertEquals(OrderStage.DONE, repo.orders.value.first { it.number == "100045790" }.stage)
        assertEquals(ScanResult.NothingPicking, repo.scan("6903317562084"))
    }

    @Test fun manualMarkCompletesAndUnmarks() {
        val repo = OrdersRepository(DemoOrders).apply { load("shop") }
        val order = repo.current()!!
        val open = order.lines.indexOfFirst { !it.done }
        val marked = repo.togglePicked(order.number, open)!!
        assertEquals(OrderStage.DONE, marked.stage)
        assertEquals(null, repo.current())
        // Готове замовлення вже не змінюється вручну.
        assertEquals(null, repo.togglePicked(order.number, open))

        val other = OrdersRepository(DemoOrders).apply { load("shop") }
        val done = order.lines.indexOfFirst { it.done }
        val unmarked = other.togglePicked(order.number, done)!!
        assertEquals(0, unmarked.lines[done].picked)
        assertEquals(OrderStage.PICKING, unmarked.stage)
    }

    @Test fun startAnother() {
        val repo = OrdersRepository(DemoOrders).apply { load("shop") }
        repo.scan("6903317562084"); repo.scan("6903317562084") // дособрали текущий
        repo.start("100045871")
        assertEquals("100045871", repo.current()!!.number)
    }

    @Test fun switchingOrdersKeepsTheScanOnTheSelectedOrder() {
        val repo = OrdersRepository(DemoOrders).apply { load("shop") }
        repo.start("100045871")
        assertTrue(repo.scan("5702016911114") is ScanResult.Added)
        assertEquals(1, repo.current()?.picked)
        repo.start("100045790")
        assertEquals(3, repo.current()?.picked)
    }

    @Test fun oneScanOnlyUpdatesOneOfTheDuplicateLines() {
        val order = DemoOrders.load("shop").first()
        val line = order.lines.first()
        val repo = OrdersRepository(object : OrdersSource {
            override val demo = true
            override fun load(shopId: String) = listOf(order.copy(lines = listOf(line, line)))
        }).apply { load("shop"); start(order.number) }
        assertTrue(repo.scan(line.barcode) is ScanResult.Added)
        assertEquals(listOf(1, 0), repo.current()?.lines?.map { it.picked })
        assertTrue(repo.scan(line.barcode) is ScanResult.Completed)
    }

    /** Зібрали частину — «частково»; нічого — лише відмова; завершене вдруге не завершується. */
    @Test fun partialNeedsSomethingPicked() {
        val repo = OrdersRepository(DemoOrders).apply { load("shop") }
        assertEquals("без причини", null, repo.finish("100045790"))
        assertEquals("порожня причина", null, repo.finish("100045790", mapOf(1 to "  ")))
        assertEquals("причина не того товару", null, repo.finish("100045790", mapOf(0 to "Немає в наявності")))
        val done = repo.finish("100045790", mapOf(0 to "зайва", 1 to " Товар пошкоджений "))!!
        assertEquals("лише для неповного рядка", listOf("", "Товар пошкоджений"), done.lines.map { it.reason })
        assertEquals(OrderStage.DONE to OrderResult.PARTIAL, done.stage to done.result)
        assertEquals(listOf(2), done.unpicked.map { it.left })
        assertEquals("Зібрано частково · 3 з 5", orderResultText(done))
        assertEquals(listOf("Crackin Eggs, м'яка іграшка у яйці — не вистачає 2 з 3 шт · Товар пошкоджений"), unpickedTexts(done))
        assertEquals(null, repo.current())
        assertEquals(null, repo.finish("100045790", mapOf(1 to "Інша")))
        assertEquals("повернули — причини вже немає", listOf("", ""), repo.reopen("100045790")!!.lines.map { it.reason })
        repo.finish("100045790", mapOf(1 to "Інша"))
        assertEquals("нове ще не збирають", null, repo.finish("100045871", mapOf(0 to "а", 1 to "б", 2 to "в")))
        repo.start("100045871")
        assertEquals("нічого не зібрано", null, repo.finish("100045871", mapOf(0 to "а", 1 to "б", 2 to "в")))
    }

    @Test fun refusalNeedsReason() {
        val repo = OrdersRepository(DemoOrders).apply { load("shop") }
        assertEquals(null, repo.refuse("100045790", "  "))
        val done = repo.refuse("100045790", " Немає в наявності ")!!
        assertEquals(OrderResult.REFUSED, done.result)
        assertEquals("Відмова · Немає в наявності", orderResultText(done))
    }

    /** Завершили помилково: зібране лишається, замовлення знову поточне; повністю зібране можна завершити ще раз. */
    @Test fun reopenKeepsPicked() {
        val repo = OrdersRepository(DemoOrders).apply { load("shop") }
        assertEquals(null, repo.reopen("100045790"))
        repo.refuse("100045790", "Інше")
        val back = repo.reopen("100045790")!!
        assertEquals(Triple(OrderStage.PICKING, null, ""), Triple(back.stage, back.result, back.reason))
        assertEquals(3, repo.current()?.picked)
        repo.scan("6903317562084"); repo.scan("6903317562084")
        assertEquals(OrderResult.FULL, repo.orders.value.first { it.number == "100045790" }.result)
        repo.reopen("100045790")
        assertEquals(OrderResult.FULL, repo.finish("100045790")?.result)
    }

    private val answer = """[{"number":"100045871","paid":true,"total_kop":76350,"comment":"Подзвонити","created":"14:05","lines":[
        {"code":"BOC354839","name":"Конструктор","qty":2,"barcode":"5702018067512","article":"42233","in_stock":1},
        {"code":"BOC1","name":"Гра","qty":1,"barcode":"","article":"","in_stock":null}]},
        {"number":"100045871","paid":null,"total_kop":null,"comment":"","created":"23.12 о 18:00","lines":[{"code":"BOC1","name":"Гра","qty":1,"barcode":"","article":"","in_stock":0}]}]"""

    @Test fun storeOrdersParsed() {
        val (a, b) = parseStoreOrders(answer)!!
        assertEquals(763.5, a.total, 0.0)
        assertEquals("Подзвонити", a.comment)
        assertEquals(listOf(1, null), a.lines.map { it.inStock })
        assertEquals("BOC354839", a.lines[0].code)
        assertEquals("арт. 42233 · 5702018067512", orderLineCode(a.lines[0]))
        assertEquals("", orderLineCode(a.lines[1]))
        assertEquals("однаковий номер — видно обидва", "100045871 (2)", b.number)
        assertEquals("оплата невідома", null, b.paid)
        assertEquals("оформлено о 14:05", orderedAt(a.createdAt))
        assertEquals("оформлено 23.12 о 18:00", orderedAt(b.createdAt))
        assertEquals(null, parseStoreOrders("null"))
    }

    /** Демо — лише коли сервер так сказав; без зв'язку демо не показуємо, а справжні замовлення не губимо. */
    @Test fun modeFollowsServer() = runBlocking {
        var reply: () -> String = { error("network") }
        val repo = OrdersRepository(rpc = { name, _ -> assertEquals("my_store_orders", name); reply() })
        repo.load("shop")
        assertEquals(OrdersMode.LOADING to 0, repo.mode.value to repo.orders.value.size)
        repo.refresh()
        assertEquals(OrdersMode.FAILED to 0, repo.mode.value to repo.orders.value.size)
        reply = { error("Could not find the function public.my_store_orders without parameters in the schema cache") }
        repo.refresh()
        assertEquals(OrdersMode.DEMO, repo.mode.value)
        repo.finish("100045790", mapOf(1 to "Немає в наявності"))
        reply = { "null" }
        repo.refresh()
        assertEquals("демо не скидається під час роботи", OrderStage.DONE, repo.orders.value.first { it.number == "100045790" }.stage)
        reply = { answer }
        repo.refresh()
        assertEquals(OrdersMode.REAL to 2, repo.mode.value to repo.orders.value.size)
        assertEquals(false, repo.demo)
        reply = { error("network") }
        repo.refresh()
        assertEquals("без зв'язку список лишається", OrdersMode.REAL to 2, repo.mode.value to repo.orders.value.size)
        reply = { "[]" }
        repo.refresh()
        assertEquals(OrdersMode.REAL to 0, repo.mode.value to repo.orders.value.size)
        repo.load("інший магазин")
        assertEquals("чужих замовлень не видно", OrdersMode.LOADING, repo.mode.value)
    }

    @Test fun goodsPlural() {
        assertEquals("1 товар", goods(1))
        assertEquals("3 товари", goods(3))
        assertEquals("5 товарів", goods(5))
        assertEquals("11 товарів", goods(11))
    }
}
