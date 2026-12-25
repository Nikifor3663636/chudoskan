package ua.chudo.shared.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Сканер «Цінник» на iPhone — як на Android: набір товарів без дублів, «Цінники · N», підписи. */
class TagQueueTest {
    private val car = TagCandidate("74299057854", "Автомобіль базовий", "ODR019749", "5785")

    @Test fun repeatedScanDoesNotRemove() {
        val q = TagQueue()
        assertTrue(q.add(car))
        assertFalse(q.add(car))
        assertEquals(1, q.items.value.size)
    }

    @Test fun repeatedScanAddsCopy() {
        val q = TagQueue()
        q.add(car)
        assertEquals(1, q.count(car.barcode))
        q.addCopy(car.barcode)
        q.addCopy(car.barcode)
        assertEquals(3, q.count(car.barcode))
        q.setCopies(car.barcode, 0)
        assertEquals(1, q.count(car.barcode))
        q.addCopy("нема")
        assertEquals(emptyMap<String, Int>(), q.copies.value - car.barcode)
        q.remove(setOf(car.barcode))
        assertEquals(emptyMap<String, Int>(), q.copies.value)
    }

    @Test fun printedAreRemoved() {
        val q = TagQueue()
        q.add(car)
        q.add(car.copy(barcode = "4820000000103"))
        q.remove(setOf("74299057854"))
        assertEquals(listOf("4820000000103"), q.items.value.map { it.barcode })
    }

    @Test fun statuses() {
        assertEquals("До цінників: Автомобіль базовий", tagScanStatus("Автомобіль базовий", "74299057854", already = false))
        assertEquals("Ще один цінник: 74299057854 · 2 шт", tagScanStatus("74299057854", "74299057854", already = true, copies = 2))
        assertEquals("Немає в залишках: 4820000000999", tagScanStatus(null, "4820000000999", already = false))
    }

    @Test fun listSurvivesRestartPerShop() {
        val disk = mutableMapOf<String, String>()
        fun queue(owner: String) = TagQueue(disk::get) { k, v -> disk[k] = v }.also { it.attach(owner) }
        queue("u1|22").apply { add(car); add(car.copy(barcode = "2")); addCopy(car.barcode) }
        val again = queue("u1|22")
        // Повторно відсканований — останній (у сканері він угорі).
        assertEquals(listOf(car.copy(barcode = "2"), car), again.items.value)
        assertEquals(2, again.count(car.barcode))
        assertTrue(queue("u1|15").items.value.isEmpty())
        assertEquals("2 товари · 3 цінники", tagListTitle(again.items.value.map { it.barcode }, again.copies.value))
    }

    @Test fun productButton() {
        assertEquals("+ До цінників", productTagText(added = false, copies = 1, known = true, loading = false))
        assertEquals("✓ У цінниках · 2 шт  +1", productTagText(added = true, copies = 2, known = true, loading = false))
        assertEquals("Немає в залишках", productTagText(added = false, copies = 1, known = false, loading = false))
    }

    @Test fun printButton() {
        assertEquals("Друкувати цінники", batchPrintText(0))
        assertEquals("Друкувати · 1 товар", batchPrintText(1))
        assertEquals("Друкувати · 3 товари", batchPrintText(3))
        assertEquals("Друкувати · 12 товарів", batchPrintText(12))
    }
}
