package ua.chudo.scanner.ui.print

import org.junit.Assert.assertEquals
import org.junit.Test

/** Розміри у вікні друку — сегменти з розміром, як у прототипі. */
class PrintSegmentsTest {
    @Test fun titlesAndSizes() {
        assertEquals(listOf("Етикетка", "Цінник", "Великий"), ShownTemplates.map(::segmentTitle))
        assertEquals(listOf("40×24", "68×38", "140×100"), ShownTemplates.map(::formatSize))
    }
}
