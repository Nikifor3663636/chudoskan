package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.scanner.ui.scan.ScanSummary
import ua.chudo.scanner.ui.scan.ScanSummaryCache
import ua.chudo.scanner.ui.scan.quickScanSummary

/** Картка скану одразу — з даних на телефоні, поки йдуть запити. */
class QuickScanSummaryTest {
    private val full = ScanSummary("Лего Сіті", "lego-city", 999.0, null, null, "60337", "https://x/1.jpg", 2.0, null, null, emptyList())

    @Test fun recentFullCardIsShownAtOnce() {
        val q = quickScanSummary("482", full, null, null)!!
        assertEquals("lego-city", q.urlKey)
        assertTrue(q.loading)
    }

    @Test fun offlineRowGivesNameArticleAndOwnQty() {
        val net = NetAvailability("482", NetItem("Ролики A4149", "00123", "A4149", mapOf("22" to 2.0)), "22", 2.0, emptyList(), null, null)
        val q = quickScanSummary("482", null, net, RecentScan("482", "", "", "https://x/2.jpg"))!!
        assertEquals("Ролики A4149", q.title)
        assertEquals("https://x/2.jpg", q.image)
        assertEquals(2.0, q.own!!, 0.0)
        assertNull(q.urlKey)
    }

    @Test fun nothingKnownShowsSpinner() {
        assertNull(quickScanSummary("482", null, null, null))
        assertNull(quickScanSummary("482", null, null, RecentScan("482")))
        assertEquals("Лего", quickScanSummary("482", null, null, RecentScan("482", "Лего"))!!.title)
    }

    @Test fun cacheKeepsLastSixty() {
        ScanSummaryCache.clear()
        (1..61).forEach { ScanSummaryCache.put("$it", full.copy(loading = true)) }
        assertNull(ScanSummaryCache.get("1"))
        assertEquals(false, ScanSummaryCache.get("61")!!.loading)
        ScanSummaryCache.clear()
    }
}
