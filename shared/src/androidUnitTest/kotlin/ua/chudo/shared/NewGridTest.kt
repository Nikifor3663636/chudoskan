package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.ui.newGridRows

/** Новинки (веб) — по дві в ряд; непарна остання — сама. */
class NewGridTest {
    @Test fun pairs() = assertEquals(listOf(listOf(1, 2), listOf(3)), newGridRows(listOf(1, 2, 3)))
}
