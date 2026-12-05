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

    @Test fun printedAreRemoved() {
        val q = TagQueue()
        q.add(car)
        q.add(car.copy(barcode = "4820000000103"))
        q.remove(setOf("74299057854"))
        assertEquals(listOf("4820000000103"), q.items.value.map { it.barcode })
    }

    @Test fun statuses() {
        assertEquals("До цінників: Автомобіль базовий", tagScanStatus("Автомобіль базовий", "74299057854", already = false))
        assertEquals("Уже в цінниках: 74299057854", tagScanStatus("74299057854", "74299057854", already = true))
        assertEquals("Немає в залишках: 4820000000999", tagScanStatus(null, "4820000000999", already = false))
    }

    @Test fun printButton() {
        assertEquals("Друкувати цінники", batchPrintText(0))
        assertEquals("Друкувати · 1 товар", batchPrintText(1))
        assertEquals("Друкувати · 3 товари", batchPrintText(3))
        assertEquals("Друкувати · 12 товарів", batchPrintText(12))
    }
}
