package ua.chudo.scanner.ui.stock

import org.junit.Assert.assertEquals
import org.junit.Test

/** Новинки — по дві в ряд; непарна остання — сама. */
class NewGridTest {
    @Test fun pairs() {
        assertEquals(listOf(listOf(1, 2), listOf(3, 4), listOf(5)), newGridRows(listOf(1, 2, 3, 4, 5)))
        assertEquals(emptyList<List<Int>>(), newGridRows(emptyList<Int>()))
    }
}
