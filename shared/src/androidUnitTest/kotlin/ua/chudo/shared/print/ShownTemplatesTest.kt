package ua.chudo.shared.print

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import ua.chudo.shared.ui.PhoneTemplates
import ua.chudo.shared.ui.ShownTemplates
import ua.chudo.shared.ui.formatTitle

/** Вибір розміру цінника на вебі: назви без розмірів, 148×105 прибрано. */
class ShownTemplatesTest {
    @Test fun titlesWithoutSizes() {
        assertEquals(listOf("Етикетка", "Цінник", "Крупногабарит"), ShownTemplates.map(::formatTitle))
    }

    @Test fun big148Hidden() {
        assertFalse(Template.BIG in ShownTemplates)
        assertFalse(Template.BIG in PhoneTemplates)
    }
}
