package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ua.chudo.shared.data.CardLabel
import ua.chudo.shared.ui.siteBadgeText
import ua.chudo.shared.ui.codeChipText
import ua.chudo.shared.ui.pairPriceSize
import ua.chudo.shared.ui.visibleCategory

/** Картка товару (веб) за прототипом: мітка «Акція −N%» і підписи пігулок з кодами. */
class ProductProtoTest {
    @Test fun badgesLikeSite() {
        assertEquals("NEW", siteBadgeText(CardLabel.NEW, 0.0, short = false))
        assertEquals("-25%", siteBadgeText(CardLabel.PROMO, 25.03, short = true))
        assertEquals("-17% Акція", siteBadgeText(CardLabel.PROMO, 17.7, short = false))
        assertEquals("Акція", siteBadgeText(CardLabel.PROMO, 0.5, short = true))
        assertEquals("Хіт", siteBadgeText(CardLabel.HIT, 0.0, short = false))
    }

    @Test fun serviceCategoriesHidden() {
        assertEquals("Конструктори", visibleCategory(listOf("Іграшки", "Конструктори", "новинки склад", "Хіти склад ")))
        assertEquals("Складні візочки-книжки", visibleCategory(listOf("Складні візочки-книжки")))
        assertNull(visibleCategory(listOf("новинки склад")))
        assertNull(visibleCategory(emptyList()))
    }

    @Test fun twoPricesFitHalfCard() {
        assertEquals(28, pairPriceSize("649 грн", "969 грн"))
        assertEquals(24, pairPriceSize("649 грн", "1 999 грн"))
        assertEquals(20, pairPriceSize("12 999,50 грн", "649 грн"))
    }

    @Test fun codeChips() {
        assertEquals("арт. 10954", codeChipText("Арт.", "10954"))
        assertEquals("BOC022446", codeChipText("Код", "BOC022446"))
    }
}
