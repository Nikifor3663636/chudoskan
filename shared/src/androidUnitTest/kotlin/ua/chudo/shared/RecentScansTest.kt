package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.data.RecentScan
import ua.chudo.shared.data.RecentScans

class RecentScansTest {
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

    @Test fun zoomCycle() {
        assertEquals(2f, ScannerCamera.nextZoom(1f, 5f))
        assertEquals(3f, ScannerCamera.nextZoom(2f, 5f))
        assertEquals(1f, ScannerCamera.nextZoom(3f, 5f))
        assertEquals(1f, ScannerCamera.nextZoom(2f, 2f))
        assertEquals(1f, ScannerCamera.nextZoom(1f, 1f))
    }

    @Test fun rescanKeepsKnownArticleAndPhoto() {
        var list = RecentScans.push(emptyList(), RecentScan("5", "Лего", "5785", "https://x/1.jpg"))
        list = RecentScans.push(list, RecentScan("5"))
        assertEquals(RecentScan("5", "Лего", "5785", "https://x/1.jpg"), list.single())
    }
}
