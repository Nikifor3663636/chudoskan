package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test


/** Товар 1С без артикула → товар сайту за назвою: лише однозначний збіг. */
class NameMatchTest {
    private val lumi = listOf(
        "Роликові ковзани 2E Lumi (33-36) (LSW-HA33-PINK)" to "LSW-HA33-PINK",
        "Роликові ковзани 2E Lumi (28-31) (LSW-HP28-VIOLET)" to "LSW-HP28-VIOLET",
        "Роликові ковзани 2E Lumi (36-39) (LSW-HA36-GREEN)" to "LSW-HA36-GREEN",
        "Роликові ковзани 2E Lumi (28-31) (LSW-HP28-BLUE)" to "LSW-HP28-BLUE",
        "Роликові ковзани 2E Lumi (33-36) (LSW-HA33-GREEN)" to "LSW-HA33-GREEN",
    )

    @Test fun queryIsNameBeforeComma() {
        assertEquals("Роликові ковзани 2E Lumi", NameMatch.query("Роликові ковзани 2E Lumi, розмір 33-36, Зелений"))
        assertNull("одне слово — надто загально", NameMatch.query("Пакет"))
    }

    @Test fun sizeAndColourPickOne() {
        assertEquals(4, NameMatch.pick("Роликові ковзани 2E Lumi, розмір 33-36, Зелений", lumi))
        assertEquals(0, NameMatch.pick("Роликові ковзани 2E Lumi, розмір 33-36, Рожевий", lumi))
    }

    @Test fun ambiguousOrMissingGivesNothing() {
        assertNull("без кольору — два товари 33-36", NameMatch.pick("Роликові ковзани 2E Lumi, розмір 33-36", lumi))
        assertNull("такого розміру немає", NameMatch.pick("Роликові ковзани 2E Lumi, розмір 40-43, Зелений", lumi))
        assertNull("інший товар", NameMatch.pick("Самокат 2E Lumi, розмір 33-36, Зелений", lumi))
        assertNull(NameMatch.pick("Роликові ковзани 2E Lumi, розмір 33-36, Зелений", emptyList()))
    }

    @Test fun singleCandidateStillNeedsNameAndNumbers() {
        val one = listOf("Лялька Barbie Мрійниця 29 см" to "HGT56")
        assertEquals(0, NameMatch.pick("Лялька Barbie Мрійниця, 29 см", one))
        assertNull(NameMatch.pick("Лялька Barbie Мрійниця, 30 см", one))
    }
}

class ScanSheetHideTest {
    @Test fun pullDownPastThresholdOrFlingHides() {
        assertEquals(true, ua.chudo.scanner.ui.scan.sheetShouldHide(300f, 0f, 250f))
        assertEquals(false, ua.chudo.scanner.ui.scan.sheetShouldHide(100f, 0f, 250f))
        assertEquals(true, ua.chudo.scanner.ui.scan.sheetShouldHide(40f, 2000f, 250f))
        assertEquals(false, ua.chudo.scanner.ui.scan.sheetShouldHide(0f, 2000f, 250f))
    }

    @Test fun hiddenCodeIsHeldShortly() {
        val hold = ua.chudo.scanner.ui.scan.HiddenCodeHold(3000)
        hold.hide("482", now = 1000)
        assertEquals(true, hold.blocks("482", 2000))
        assertEquals(false, hold.blocks("483", 2000))
        assertEquals(false, hold.blocks("482", 4000))
    }

    @Test fun recentShowsArticleOrBarcode() {
        assertEquals("арт. 5785", ua.chudo.scanner.ui.scan.recentSubtitle(RecentScan("482", "Лего", "5785")))
        assertEquals("482", ua.chudo.scanner.ui.scan.recentSubtitle(RecentScan("482", "Лего")))
    }
}
