package ua.chudo.scanner.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.scanner.ui.stock.storeLoadingText

class StoreAllItemsTest {
    private fun item(bc: String, name: String, qty: Double) = StoreItem(bc, NetItem(name, "", "", mapOf("22" to qty)), qty)

    @Test fun loadsEveryPageUntilShortOne() = runBlocking {
        val all = (1..2345).map { item(it.toString().padStart(6, '0'), "Товар $it", 1.0) }
        val asked = mutableListOf<String>()
        val progress = mutableListOf<Int>()
        val got = allStorePages(1000, { after ->
            asked += after
            all.filter { it.barcode > after }.take(1000)
        }) { progress += it }
        assertEquals(2345, got.size)
        assertEquals(listOf("", "001000", "002000"), asked)
        assertEquals(listOf(1000, 2000, 2345), progress)
    }

    @Test fun exactlyFullLastPageEndsOnEmptyPage() = runBlocking {
        val all = (1..1000).map { item(it.toString().padStart(6, '0'), "Т", 1.0) }
        var calls = 0
        val got = allStorePages(500, { after -> calls++; all.filter { it.barcode > after }.take(500) })
        assertEquals(1000, got.size)
        assertEquals(3, calls)
    }

    @Test fun sortsBiggestFirstThenByNameAndSkipsZero() {
        val sorted = sortStoreItems(listOf(item("1", "Б", 2.0), item("2", "А", 0.0), item("3", "В", 5.0), item("4", "а", 2.0), item("4", "а", 2.0)))
        assertEquals(listOf("3", "4", "1"), sorted.map { it.barcode })
    }

    @Test fun loadingText() {
        assertEquals("Завантажуємо товари магазину…", storeLoadingText(0))
        assertEquals("Завантажуємо товари магазину… 3 000", storeLoadingText(3000).replace(' ', ' ').replace(' ', ' '))
    }
}
