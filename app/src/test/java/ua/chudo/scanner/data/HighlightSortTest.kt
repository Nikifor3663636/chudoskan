package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Test

class HighlightSortTest {
    /** Ключі знає сервер (list_product_highlights): інший ключ тихо дав би звичайний порядок. */
    @Test fun keysMatchServer() {
        assertEquals(
            listOf("popular" to "Популярні", "added" to "Нові", "name" to "За алфавітом", "cheap" to "Спершу дешевші", "expensive" to "Спершу дорожчі"),
            HighlightSort.entries.map { it.key to it.title },
        )
    }

    @Test fun priceChip() {
        assertEquals("Ціна", priceChipLabel(PriceRange(), HighlightSort.NAME))
        assertEquals("Спершу дешевші", priceChipLabel(PriceRange(), HighlightSort.CHEAP))
        assertEquals("Спершу дорожчі · до 500 ₴", priceChipLabel(PriceRange(to = 500), HighlightSort.EXPENSIVE))
        assertEquals(listOf(HighlightSort.CHEAP, HighlightSort.EXPENSIVE), HighlightSort.entries.filter { it.byPrice })
    }
}
