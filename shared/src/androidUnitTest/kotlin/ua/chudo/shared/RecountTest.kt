package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.Recount
import ua.chudo.shared.data.RecountLine
import ua.chudo.shared.data.RecountRepository
import ua.chudo.shared.data.RecountStatus
import ua.chudo.shared.data.RecountSummary

/** «Перерахунок» полиці: скан +1, порівняння з 1С свого магазину, підсумок і текст для адміна. */
class RecountTest {
    private val fmt: (Double) -> String = { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }

    @Test fun eachScanAddsOneNewOnTop() {
        var l = Recount.add(emptyList(), "111")
        l = Recount.add(l, "222")
        l = Recount.add(l, "111")
        assertEquals(listOf("222", "111"), l.map { it.barcode })
        assertEquals(2, l.first { it.barcode == "111" }.counted)
        assertEquals(3, Recount.units(l))
    }

    @Test fun qtyZeroRemovesAndIsCapped() {
        val l = Recount.add(emptyList(), "111")
        assertTrue(Recount.setQty(l, "111", 0).isEmpty())
        assertEquals(Recount.MAX_QTY, Recount.setQty(l, "111", 100_000).single().counted)
    }

    @Test fun statusAgainstStock() {
        fun st(counted: Int, expected: Double?, inStock: Boolean? = true) = Recount.status(RecountLine("1", counted = counted, expected = expected, inStock = inStock))
        assertEquals(RecountStatus.MATCH, st(3, 3.0))
        assertEquals(RecountStatus.SHORTAGE, st(2, 3.0))
        assertEquals(RecountStatus.SURPLUS, st(4, 3.0))
        assertEquals("у 1С 0 — усе знайдене зайве", RecountStatus.SURPLUS, st(1, 0.0))
        assertEquals(RecountStatus.UNKNOWN, st(1, null, false))
        assertEquals(RecountStatus.PENDING, st(1, null, null))
    }

    @Test fun resolveFillsNameAndExpected() {
        val l = Recount.resolve(Recount.add(emptyList(), "111"), "111", found = true, name = "Лялька", article = "A1", expected = 2.0)
        assertEquals(RecountLine("111", "Лялька", "A1", 1, 2.0, true), l.single())
        assertEquals(RecountStatus.UNKNOWN, Recount.status(Recount.resolve(l, "111", found = false).single()))
    }

    @Test fun summaryCountsStates() {
        val l = listOf(
            RecountLine("1", counted = 2, expected = 2.0, inStock = true),
            RecountLine("2", counted = 1, expected = 3.0, inStock = true),
            RecountLine("3", counted = 5, expected = 1.0, inStock = true),
            RecountLine("4", inStock = false),
            RecountLine("5"),
        )
        assertEquals(RecountSummary(match = 1, shortage = 1, surplus = 1, unknown = 1, pending = 1), Recount.summary(l))
        assertEquals(2, Recount.summary(l).mismatched)
    }

    @Test fun detailHides1cNumbersWhenCountsHidden() {
        val line = RecountLine("1", counted = 2, expected = 5.0, inStock = true)
        assertEquals("порахували 2 · у 1С 5", Recount.detail(line, counts = true, fmt))
        assertEquals("порахували 2", Recount.detail(line, counts = false, fmt))
    }

    @Test fun reportListsMismatchesFirstWithoutHiddenNumbers() {
        val l = listOf(
            RecountLine("1", "Лялька", "A1", counted = 2, expected = 2.0, inStock = true),
            RecountLine("2", "М'яч", counted = 1, expected = 3.0, inStock = true),
            RecountLine("3", counted = 1, inStock = false),
        )
        val text = Recount.report(l, "ЧО 22", "03.12 19:00", counts = false, fmt)
        assertTrue(text.startsWith("Перерахунок · ЧО 22 · 03.12 19:00\nТоварів: 3, штук: 4. Збігається: 1, розбіжностей: 1, немає в 1С: 1"))
        assertTrue(text.indexOf("Розбіжності:") < text.indexOf("Немає в 1С:"))
        assertTrue("• М'яч — недостача, порахували 1 · 2" in text)
        assertFalse("кількість 1С прихована", "у 1С" in text)
        assertFalse("що збіглося — лише числом", "Лялька" in text)
    }

    @Test fun repositoryKeepsEachShopSeparately() {
        val mem = HashMap<String, String?>()
        val repo = RecountRepository({ mem[it] }, { k, v -> mem[k] = v })
        repo.attach("shop_a")
        repo.add("111"); repo.add("111")
        repo.attach("shop_b")
        assertTrue(repo.lines.value.isEmpty())
        repo.attach("shop_a")
        assertEquals(2, repo.lines.value.single().counted)
        // Після перезапуску — те саме зі сховища.
        val again = RecountRepository({ mem[it] }, { k, v -> mem[k] = v }).also { it.attach("shop_a") }
        assertEquals(2, again.lines.value.single().counted)
    }
}
