package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.data.StaffNotice
import ua.chudo.shared.data.freshNotices
import ua.chudo.shared.data.parseNotices

/** «Повідомлення співробітникам» у веб-версії. */
class StaffNoticesTest {
    @Test
    fun parsesAndSkipsBroken() {
        val rows = parseNotices("""[{"id":7,"at":"2026-12-09T18:00:00Z","title":"Список","body":"Надішліть"},{"title":"без id"}]""")
        assertEquals(listOf(StaffNotice(7, "Список", "Надішліть")), rows)
        assertEquals(emptyList<StaffNotice>(), parseNotices("""{"message":"denied"}"""))
    }

    @Test
    fun onlyNewerOnceInOrder() {
        val rows = listOf(StaffNotice(5, "б", "б"), StaffNotice(3, "а", "а"), StaffNotice(5, "б", "б"), StaffNotice(2, "старе", "x"))
        assertEquals(listOf(3L, 5L), freshNotices(rows, after = 2).map { it.id })
    }
}
