package ua.chudo.scanner.print

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import ua.chudo.scanner.ui.print.ShownTemplates
import ua.chudo.scanner.ui.print.formatTitle
import ua.chudo.scanner.ui.print.shownTemplate

/** Вибір розміру цінника: назви без розмірів, 148×105 прибрано. */
class ShownTemplatesTest {
    @Test fun titlesWithoutSizes() {
        assertEquals(listOf("Етикетка", "Цінник", "Крупногабарит"), ShownTemplates.map(::formatTitle))
    }

    @Test fun big148Hidden() {
        assertFalse(Template.BIG in ShownTemplates)
        assertEquals(Template.BIG_140x100, shownTemplate(Template.BIG))
        assertEquals(Template.TAG_68x38, shownTemplate(Template.TAG_68x38))
    }
}
