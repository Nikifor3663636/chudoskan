package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.RecentScan
import ua.chudo.shared.data.RecentScans
import ua.chudo.shared.data.Recount
import ua.chudo.shared.data.RecountLine
import ua.chudo.shared.data.StockCounts
import ua.chudo.shared.ui.recountNote

class RecountTest {
    @Test fun scanAddsAndCountsUpOnTop() {
        val (one, new1) = Recount.add(emptyList(), "A")
        assertTrue(new1)
        val (two, new2) = Recount.add(one, "B")
        val (three, new3) = Recount.add(two, "A")
        assertTrue(new2)
        assertFalse(new3)
        assertEquals(listOf("A", "B"), three.map { it.barcode })
        assertEquals(2, three.first().counted)
        assertEquals(3, Recount.units(three))
    }

    @Test fun setCountZeroRemoves() {
        val lines = listOf(RecountLine("A", counted = 3), RecountLine("B"))
        assertEquals(5, Recount.setCount(lines, "A", 5).first().counted)
        assertEquals(listOf("B"), Recount.setCount(lines, "A", 0).map { it.barcode })
    }

    @Test fun diffAndMismatch() {
        assertNull(Recount.diff(RecountLine("A", counted = 2)))
        assertFalse(Recount.mismatch(RecountLine("A", counted = 2)))
        assertEquals(-1.0, Recount.diff(RecountLine("A", counted = 2, inShop = 3.0))!!, 0.0)
        assertTrue(Recount.mismatch(RecountLine("A", counted = 2, inShop = 3.0)))
        assertFalse(Recount.mismatch(RecountLine("A", counted = 3, inShop = 3.0)))
    }

    @Test fun shareTextHidesStockWhenCountsHidden() {
        val lines = listOf(RecountLine("482", "Лего", counted = 2, inShop = 3.0), RecountLine("111", "М'яч", counted = 1, inShop = 1.0))
        val withCounts = Recount.shareText(lines, "ЧО 22", "01.12 о 10:00", counts = true)
        assertTrue(withCounts.contains("розбіжностей: 1"))
        assertTrue(withCounts.contains("Лего (482): 2 шт · 1С: 3 · -1"))
        // Розбіжності — першими.
        assertTrue(withCounts.indexOf("Лего") < withCounts.indexOf("М'яч"))
        val hidden = Recount.shareText(lines, "ЧО 22", "01.12 о 10:00", counts = false)
        assertFalse(hidden.contains("1С"))
        assertTrue(hidden.contains("Лего (482): 2 шт"))
    }

    @Test fun noteOnScanner() {
        StockCounts.visible = true
        assertEquals("1С: 3 · не вистачає 1", recountNote(RecountLine("A", counted = 2, inShop = 3.0)))
        assertEquals("1С: 3 · зайве +2", recountNote(RecountLine("A", counted = 5, inShop = 3.0)))
        assertEquals("1С: 3 · збігається", recountNote(RecountLine("A", counted = 3, inShop = 3.0)))
        assertEquals("A", recountNote(RecountLine("A", counted = 3)))
        StockCounts.visible = false
        assertEquals("A", recountNote(RecountLine("A", counted = 2, inShop = 3.0)))
        StockCounts.visible = true
    }

    @Test fun recentKeepsTenNewestWithoutDuplicates() {
        var list = emptyList<RecentScan>()
        (1..12).forEach { list = RecentScans.push(list, RecentScan("$it")) }
        assertEquals(10, list.size)
        assertEquals("12", list.first().barcode)
        list = RecentScans.push(list, RecentScan("5", "Лего"))
        assertEquals("5", list.first().barcode)
        assertEquals(10, list.size)
        // Повторний скан без назви не стирає відому назву.
        list = RecentScans.push(list, RecentScan("5"))
        assertEquals("Лего", list.first().name)
    }

    @Test fun goodsPlural() {
        assertEquals(listOf("1 товар", "3 товари", "5 товарів", "11 товарів", "21 товар"), listOf(1, 3, 5, 11, 21).map(Recount::goods))
    }

    @Test fun zoomCycle() {
        assertEquals(2f, ScannerCamera.nextZoom(1f, 5f))
        assertEquals(3f, ScannerCamera.nextZoom(2f, 5f))
        assertEquals(1f, ScannerCamera.nextZoom(3f, 5f))
        assertEquals(1f, ScannerCamera.nextZoom(2f, 2f))
        assertEquals(1f, ScannerCamera.nextZoom(1f, 1f))
    }
}
