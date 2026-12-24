package ua.chudo.scanner.print

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.scanner.data.DemoOrders
import ua.chudo.scanner.data.OrderResult
import ua.chudo.scanner.data.OrderStage
import ua.chudo.scanner.data.OrdersRepository
import ua.chudo.scanner.data.OrdersSource
import ua.chudo.scanner.data.ScanResult
import ua.chudo.scanner.ui.orders.goods
import ua.chudo.scanner.ui.orders.orderResultText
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
        val done = repo.finish("100045790")!!
        assertEquals(OrderStage.DONE to OrderResult.PARTIAL, done.stage to done.result)
        assertEquals(listOf(2), done.unpicked.map { it.left })
        assertEquals("Зібрано частково · 3 з 5", orderResultText(done))
        assertEquals(listOf("Crackin Eggs, м'яка іграшка у яйці — не вистачає 2 з 3 шт"), unpickedTexts(done))
        assertEquals(null, repo.current())
        assertEquals(null, repo.finish("100045790"))
        assertEquals("нове ще не збирають", null, repo.finish("100045871"))
        repo.start("100045871")
        assertEquals("нічого не зібрано", null, repo.finish("100045871"))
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

    @Test fun goodsPlural() {
        assertEquals("1 товар", goods(1))
        assertEquals("3 товари", goods(3))
        assertEquals("5 товарів", goods(5))
        assertEquals("11 товарів", goods(11))
    }
}
