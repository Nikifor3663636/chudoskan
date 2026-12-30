package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Test

class HighlightSortTest {
    /** Ключі знає сервер (list_product_highlights): інший ключ тихо дав би звичайний порядок. */
    @Test fun keysMatchServer() {
        assertEquals(
            listOf("popular" to "Популярні", "added" to "Нові", "name" to "За алфавітом"),
            HighlightSort.entries.map { it.key to it.title },
        )
    }
}
