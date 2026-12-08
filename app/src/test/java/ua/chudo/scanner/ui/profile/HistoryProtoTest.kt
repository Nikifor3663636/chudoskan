package ua.chudo.scanner.ui.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.scanner.data.ActivityKind
import ua.chudo.scanner.data.ShopActivity

/** Історія за прототипом: фільтри, мітки, підрядок і пошук. */
class HistoryProtoTest {
    @Test fun filtersLikePrototype() {
        assertEquals(listOf("Усі", "Скани", "Цінники", "Кошик", "Замовлення"), HISTORY_FILTERS.map { it?.let(::historyFilterTitle) ?: "Усі" })
    }

    @Test fun badgesAndLine() {
        assertEquals("Цінник", historyBadge(ActivityKind.PRINT))
        assertEquals("Скан", historyBadge(ActivityKind.SCAN))
        assertEquals("18:41 · 649 ₴ · 3 шт", historyLine("18:41", "649 ₴ · 3 шт"))
        assertEquals("18:41", historyLine("18:41", " "))
    }

    @Test fun searchByNameOrArticle() {
        val e = ShopActivity(ActivityKind.SCAN, "Скан: LEGO Duplo", "арт. 10954", 0)
        assertTrue(activityMatches(e, "lego"))
        assertTrue(activityMatches(e, "10954"))
        assertTrue(activityMatches(e, "  "))
        assertFalse(activityMatches(e, "барбі"))
    }
}

/** Сповіщення за прототипом: кнопка в пересланому кошику. */
class HandoffActionTest {
    @Test fun label() = assertEquals("Відкрити кошик", HANDOFF_ACTION)
}
