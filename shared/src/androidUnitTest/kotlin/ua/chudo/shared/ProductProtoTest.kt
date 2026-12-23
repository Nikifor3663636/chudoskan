package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ua.chudo.shared.ui.codeChipText
import ua.chudo.shared.ui.discountBadge
import ua.chudo.shared.ui.visibleCategory

/** Картка товару (веб) за прототипом: мітка «Акція −N%» і підписи пігулок з кодами. */
class ProductProtoTest {
    @Test fun discountBadgeLikePrototype() {
        assertEquals("Акція −33%", discountBadge(33.4))
        assertNull(discountBadge(0.5))
    }

    @Test fun serviceCategoriesHidden() {
        assertEquals("Конструктори", visibleCategory(listOf("Іграшки", "Конструктори", "новинки склад", "Хіти склад ")))
        assertEquals("Складні візочки-книжки", visibleCategory(listOf("Складні візочки-книжки")))
        assertNull(visibleCategory(listOf("новинки склад")))
        assertNull(visibleCategory(emptyList()))
    }

    @Test fun codeChips() {
        assertEquals("арт. 10954", codeChipText("Арт.", "10954"))
        assertEquals("BOC022446", codeChipText("Код", "BOC022446"))
    }
}
