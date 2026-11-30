package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Test
import uniffi.chudo_core.ProductSummary
import uniffi.chudo_core.Spec
import uniffi.chudo_core.StockStatus

class ProductCardTest {
    private fun p(id: Long) = ProductSummary(id, "A$id", "Товар $id", "k$id", ".html", StockStatus.IN_STOCK, null, null, false)

    @Test fun labelsInSiteOrder() {
        assertEquals(listOf(CardLabel.NEW, CardLabel.HIT, CardLabel.PROMO), cardLabels(listOf("Акція", "Хіт", "Новинка")))
        assertEquals(listOf(CardLabel.PROMO), cardLabels(listOf("Акція", "Щось інше")))
        // Новинка з адмінки мережі — теж «Новинка», без повтору.
        assertEquals(listOf(CardLabel.NEW, CardLabel.PROMO), cardLabels(listOf("Акція"), highlightNew = true))
        assertEquals(listOf(CardLabel.NEW), cardLabels(listOf("Новинка"), highlightNew = true))
        assertEquals(emptyList<CardLabel>(), cardLabels(emptyList()))
    }

    @Test fun similarWithoutSelfAndRepeats() {
        val list = listOf(p(1), p(2), p(2), p(3)) + (4L..20L).map(::p)
        val similar = similarOf(list, selfId = 2)
        assertEquals(SIMILAR_LIMIT, similar.size)
        assertEquals(listOf(1L, 3L, 4L), similar.take(3).map { it.id })
    }

    @Test fun specsCollapsedToFour() {
        val specs = (1..6).map { Spec("Назва $it", "Значення $it") }
        assertEquals(4, visibleSpecs(specs, expanded = false).size)
        assertEquals(6, visibleSpecs(specs, expanded = true).size)
        assertEquals(2, visibleSpecs(specs.take(2), expanded = false).size)
    }
}
