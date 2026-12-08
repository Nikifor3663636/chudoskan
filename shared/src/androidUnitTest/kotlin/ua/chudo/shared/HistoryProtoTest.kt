package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.ActivityKind
import ua.chudo.shared.ui.HISTORY_FILTERS
import ua.chudo.shared.ui.activityMatches
import ua.chudo.shared.ui.historyBadge
import ua.chudo.shared.ui.historyFilterTitle
import ua.chudo.shared.ui.historyLine

/** Історія (веб) за прототипом. */
class HistoryProtoTest {
    @Test fun filters() = assertEquals(listOf("Усі", "Скани", "Цінники", "Кошик", "Замовлення"), HISTORY_FILTERS.map { it?.let(::historyFilterTitle) ?: "Усі" })

    @Test fun badgesLineSearch() {
        assertEquals("Цінник", historyBadge(ActivityKind.PRINT))
        assertEquals("10:05 · у магазині 12 шт", historyLine("10:05", "у магазині 12 шт"))
        assertTrue(activityMatches("Скан: LEGO", "арт. 10954", "10954"))
        assertFalse(activityMatches("Скан: LEGO", "", "барбі"))
    }
}

/** Сповіщення (веб) за прототипом: кнопка в пересланому кошику. */
class HandoffActionTest {
    @Test fun label() = assertEquals("Відкрити кошик", ua.chudo.shared.ui.HANDOFF_ACTION)
}
