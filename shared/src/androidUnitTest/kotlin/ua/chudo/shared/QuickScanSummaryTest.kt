package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.OfflineItem
import ua.chudo.shared.data.RecentScan
import ua.chudo.shared.ui.ScanSummary
import ua.chudo.shared.ui.ScanSummaryCache
import ua.chudo.shared.ui.quickScanSummary

/** Картка скану одразу — з даних на телефоні, поки йдуть запити. */
class QuickScanSummaryTest {
    private val full = ScanSummary("Лего Сіті", "lego-city", null, "60337", "https://x/1.jpg", null, "01.12")

    @Test fun recentFullCardIsShownAtOnce() {
        val q = quickScanSummary("482", full, null, null, null)!!
        assertEquals("lego-city", q.urlKey)
        assertTrue("догружаємо", q.loading)
    }

    @Test fun offlineRowGivesNameArticleAndOwnQty() {
        val q = quickScanSummary("482", null, OfflineItem("482", "Ролики A4149", "A4149", "00123", 2.0), "22", RecentScan("482", "", "", "https://x/2.jpg"))!!
        assertEquals("Ролики A4149", q.title)
        assertEquals("A4149", q.article)
        assertEquals("https://x/2.jpg", q.image)
        assertEquals(2.0, q.net!!.own!!, 0.0)
        assertEquals(mapOf("22" to 2.0), q.net!!.item.q)
        assertNull("сайт ще не знаємо", q.urlKey)
    }

    @Test fun recentNameAloneIsEnough() {
        assertEquals("Лего", quickScanSummary("482", null, null, null, RecentScan("482", "Лего"))!!.title)
    }

    @Test fun nothingKnownShowsSpinner() {
        assertNull(quickScanSummary("482", null, null, null, null))
        assertNull(quickScanSummary("482", null, null, null, RecentScan("482")))
    }

    @Test fun cacheKeepsLastSixtyAndStoresFinished() {
        ScanSummaryCache.clear()
        (1..61).forEach { ScanSummaryCache.put("$it", full.copy(loading = true)) }
        assertNull(ScanSummaryCache.get("1"))
        assertEquals(false, ScanSummaryCache.get("61")!!.loading)
        ScanSummaryCache.clear()
    }
}
