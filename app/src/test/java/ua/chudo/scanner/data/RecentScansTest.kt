package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.scanner.ui.scan.nextZoom
import ua.chudo.scanner.ui.scan.zoomLabel

class RecentScansTest {
    @Test fun recentKeepsTenWithoutDuplicates() {
        var list = emptyList<RecentScan>()
        (1..12).forEach { list = RecentScans.push(list, RecentScan("$it")) }
        assertEquals(10, list.size)
        list = RecentScans.push(list, RecentScan("5", "Лего"))
        list = RecentScans.push(list, RecentScan("5"))
        assertEquals("Лего", list.first().name)
        assertEquals(10, list.size)
    }

    @Test fun rescanKeepsKnownArticleAndPhoto() {
        var list = RecentScans.push(emptyList(), RecentScan("5", "Лего", "5785", "https://x/1.jpg"))
        list = RecentScans.push(list, RecentScan("5"))
        assertEquals(RecentScan("5", "Лего", "5785", "https://x/1.jpg"), list.single())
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
