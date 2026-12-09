package ua.chudo.scanner.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

/** «Повідомлення співробітникам»: що показати і що запам'ятати. */
class NoticesTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parsesServerRows() {
        val rows = json.decodeFromString<List<StaffNotice>>(
            """[{"id":7,"at":"2026-12-09T18:00:00Z","title":"Список співробітників","body":"Надішліть список"}]""",
        )
        assertEquals(StaffNotice(7, "Список співробітників", "Надішліть список"), rows.single())
    }

    @Test
    fun onlyNewerOnceInOrder() {
        val rows = listOf(StaffNotice(5, "б", "б"), StaffNotice(3, "а", "а"), StaffNotice(5, "б", "б"), StaffNotice(2, "старе", "x"))
        assertEquals(listOf(3L, 5L), freshNotices(rows, after = 2).map { it.id })
        assertEquals(5L, lastNoticeId(freshNotices(rows, 2), 2))
        assertEquals(9L, lastNoticeId(emptyList(), 9))
    }
}
