package ua.chudo.scanner.ui.stock

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.scanner.ui.common.UiError

class StockBackStackTest {
    private val pick = StockState.Pick("lego", emptyList())

    @Test fun backFromProductOpenedFromStoreListReturnsToList() {
        val stack = StockBackStack()
        stack.push(StockState.Idle)
        assertEquals(StockState.Idle, stack.pop())
    }

    @Test fun backFromProductOpenedFromPickReturnsToPickThenList() {
        val stack = StockBackStack()
        stack.push(StockState.Idle)
        stack.push(pick)
        assertEquals(pick, stack.pop())
        assertEquals(StockState.Idle, stack.pop())
    }

    @Test fun productLoadingAndErrorsAreNotRemembered() {
        val stack = StockBackStack()
        stack.push(StockState.Loading("…"))
        stack.push(StockState.Failed(UiError("Немає інтернету", "")))
        stack.push(StockState.NotFound("x"))
        assertEquals(0, stack.size)
        assertEquals(StockState.Idle, stack.pop()) // порожній стек — до списку магазину
    }

    @Test fun sameListTwiceIsOneStep() {
        val stack = StockBackStack()
        stack.push(pick)
        stack.push(pick)
        assertEquals(1, stack.size)
    }

    @Test fun newSearchForgetsOldPath() {
        val stack = StockBackStack()
        stack.push(pick)
        stack.clear()
        assertEquals(StockState.Idle, stack.pop())
    }
}
