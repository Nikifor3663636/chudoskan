package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.ui.ShownTemplates
import ua.chudo.shared.ui.formatSize
import ua.chudo.shared.ui.segmentTitle

/** Розміри у вікні друку (веб) — сегменти з розміром, як у прототипі. */
class PrintSegmentsTest {
    @Test fun titlesAndSizes() {
        assertEquals(listOf("Етикетка", "Цінник", "Великий"), ShownTemplates.map(::segmentTitle))
        assertEquals(listOf("40×24", "68×38", "140×100"), ShownTemplates.map(::formatSize))
    }
}
