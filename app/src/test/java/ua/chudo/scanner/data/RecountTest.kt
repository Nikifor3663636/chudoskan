package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.scanner.ui.scan.nextZoom
import ua.chudo.scanner.ui.scan.zoomLabel

class RecountTest {
    @Test fun scanCountsUpAndMovesToTop() {
        var lines = emptyList<RecountLine>()
        listOf("A", "B", "A").forEach { lines = Recount.add(lines, it).first }
        assertEquals(listOf("A", "B"), lines.map { it.barcode })
        assertEquals(2, lines.first().counted)
        assertEquals(3, Recount.units(lines))
        assertEquals(listOf("B"), Recount.setCount(lines, "A", 0).map { it.barcode })
    }

    @Test fun noteRespectsHiddenCounts() {
        val short = RecountLine("A", "Лего", counted = 2, inShop = 3.0)
        assertEquals("1С: 3 · не вистачає 1", Recount.note(short, counts = true))
        assertEquals("1С: 3 · зайве +2", Recount.note(short.copy(counted = 5), counts = true))
        assertEquals("1С: 3 · збігається", Recount.note(short.copy(counted = 3), counts = true))
        assertEquals("A", Recount.note(short, counts = false))
        assertEquals("A", Recount.note(short.copy(inShop = null), counts = true))
    }

    @Test fun shareTextPutsMismatchesFirst() {
        val lines = listOf(RecountLine("111", "М'яч", counted = 1, inShop = 1.0), RecountLine("482", "Лего", counted = 2, inShop = 3.0))
        val text = Recount.shareText(lines, "ЧО 22", "01.12.2026 10:00", counts = true)
        assertTrue(text.contains("розбіжностей: 1"))
        assertTrue(text.indexOf("Лего") < text.indexOf("М'яч"))
        assertFalse(Recount.shareText(lines, "ЧО 22", "01.12.2026 10:00", counts = false).contains("1С"))
    }

    @Test fun recentKeepsTenWithoutDuplicates() {
        var list = emptyList<RecentScan>()
        (1..12).forEach { list = RecentScans.push(list, RecentScan("$it")) }
        assertEquals(10, list.size)
        list = RecentScans.push(list, RecentScan("5", "Лего"))
        list = RecentScans.push(list, RecentScan("5"))
        assertEquals("Лего", list.first().name)
        assertEquals(10, list.size)
    }

    @Test fun goodsPlural() {
        assertEquals(listOf("1 товар", "3 товари", "5 товарів", "11 товарів", "21 товар", "22 товари", "112 товарів"),
            listOf(1, 3, 5, 11, 21, 22, 112).map(Recount::goods))
    }

    @Test fun zoomButton() {
        assertEquals(2f, nextZoom(1f, 8f))
        assertEquals(3f, nextZoom(2f, 8f))
        assertEquals(1f, nextZoom(3f, 8f))
        assertEquals(1f, nextZoom(2f, 2f))
        assertEquals("2×", zoomLabel(2f))
        assertEquals("1.5×", zoomLabel(1.5f))
    }
}
