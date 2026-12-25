package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Список «Друк цінників» зберігається на телефоні — свій у кожного співробітника й магазину. */
class LabelQueueTest {
    private val disk = mutableMapOf<String, String>()
    private fun queue(owner: String = "u1|22") = LabelQueue(disk::get) { k, v -> disk[k] = v }.also { it.attach(owner) }
    private fun av(barcode: String) = NetAvailability(barcode, NetItem("Товар $barcode", "BOC$barcode", "A-$barcode", mapOf("22" to 3.0)), "22", 3.0, emptyList(), null, null)

    @Test fun survivesRestart() {
        queue().apply { add(av("1")); add(av("2")); add(av("1")) }
        val again = queue()
        assertEquals(listOf("2", "1"), again.items.value.map { it.barcode })
        assertEquals(2, again.count("1"))
        assertEquals("BOC1", again.items.value.last().item.code)
        assertEquals("Товар 1", again.items.value.last().item.name)
        assertEquals(3, labelTotal(listOf("1", "2"), again.copies.value))
    }

    @Test fun removedStayRemoved() {
        queue().apply { addAll(listOf(av("1"), av("2"), av("1"))); setCopies("1", 5); remove(setOf("1")) }
        val again = queue()
        assertEquals(listOf("2"), again.items.value.map { it.barcode })
        again.add(av("1"))
        assertEquals(1, again.count("1"))
    }

    @Test fun anotherShopHasOwnList() {
        val q = queue()
        q.add(av("1"))
        q.attach("u1|15")
        assertTrue(q.items.value.isEmpty())
        q.attach("u1|22")
        assertEquals(1, q.items.value.size)
    }

    @Test fun brokenFileIsEmptyList() {
        disk["u1|22"] = "не json"
        assertTrue(queue().items.value.isEmpty())
    }

    @Test fun copiesStayInRange() {
        val q = queue()
        q.add(av("1"))
        q.setCopies("1", 500)
        assertEquals(99, q.count("1"))
        q.setCopies("немає", 3)
        assertEquals(1, q.count("немає"))
    }
}
