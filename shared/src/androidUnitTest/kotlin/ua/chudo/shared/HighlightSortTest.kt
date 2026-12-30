package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.auth.HighlightSort

class HighlightSortTest {
    /** Ключі знає сервер (list_product_highlights): інший ключ тихо дав би звичайний порядок. */
    @Test fun keysMatchServer() {
        assertEquals(
            listOf("popular" to "Популярні", "added" to "Нові", "name" to "За алфавітом", "cheap" to "Ціна: за зростанням", "expensive" to "Ціна: за спаданням"),
            HighlightSort.entries.map { it.key to it.title },
        )
    }

    @Test fun priceChipSwitchesOrder() {
        assertEquals(HighlightSort.CHEAP, HighlightSort.POPULAR.nextPrice())
        assertEquals(HighlightSort.EXPENSIVE, HighlightSort.CHEAP.nextPrice())
        assertEquals(HighlightSort.CHEAP, HighlightSort.EXPENSIVE.nextPrice())
        assertEquals(listOf(HighlightSort.CHEAP, HighlightSort.EXPENSIVE), HighlightSort.entries.filter { it.byPrice })
    }
}
