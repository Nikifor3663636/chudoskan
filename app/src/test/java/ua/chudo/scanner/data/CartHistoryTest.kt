package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

/** «Історія» кошика: що додавали, по днях. */
class CartHistoryTest {
    private val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 4, 19, 50, 0) }.timeInMillis
    private val hour = 60L * 60 * 1000
    private fun line(bc: String, qty: Int = 1) = CartLine(bc, name = "Товар $bc", priceKop = 35900, qty = qty)

    @Test fun newestFirstAndOneRowPerProduct() {
        var h = emptyList<CartHistoryItem>()
        h = CartHistory.record(h, line("1"), now - 2 * hour)
        h = CartHistory.record(h, line("2"), now - hour)
        h = CartHistory.record(h, line("1", qty = 3), now)
        assertEquals(listOf("1", "2"), h.map { it.line.barcode })
        assertEquals(now, h.first().at)
        assertEquals(1, h.first().line.qty)
    }

    @Test fun skipsLinesStillLoadingOrFailed() {
        val h = CartHistory.record(emptyList(), line("1").copy(loading = true), now)
        assertEquals(0, h.size)
        assertEquals(0, CartHistory.record(emptyList(), line("1").copy(failed = true), now).size)
    }

    @Test fun forgetsOldAndKeepsAtMostMax() {
        val old = CartHistory.record(emptyList(), line("old"), now - (CartHistory.DAYS + 1) * 24 * hour)
        assertEquals(listOf("new"), CartHistory.record(old, line("new"), now).map { it.line.barcode })
        var h = emptyList<CartHistoryItem>()
        repeat(CartHistory.MAX + 20) { h = CartHistory.record(h, line("$it"), now) }
        assertEquals(CartHistory.MAX, h.size)
    }

    @Test fun groupsByDate() {
        var h = emptyList<CartHistoryItem>()
        h = CartHistory.record(h, line("a"), now - 3 * 24 * hour)
        h = CartHistory.record(h, line("b"), now - 24 * hour)
        h = CartHistory.record(h, line("c"), now)
        assertEquals(listOf("Сьогодні", "Учора", "01.12"), CartHistory.byDay(h, now).map { it.first })
        assertEquals("19:50", CartHistory.time(now))
    }
}
