package ua.chudo.scanner.print

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Розташування на цінниках: штрихкод етикетки 40×24 — по центру, вертикальний штрихкод — посередині висоти. */
class LabelGeometryTest {
    @Test fun label40x24BarcodeIsCentered() {
        for ((dpi, s) in listOf(203.2f to 1f, 300f to 300f / 203.2f)) {
            val m = LabelRenderer.moduleFor(dpi)
            val w = 320f * s
            val barsX = LabelRenderer.labelBarsX(w, m, s)
            // Символ: від першої цифри (≈13 px макету ліворуч від штрихів) до кінця штрихів.
            val left = barsX - 13f * s
            val right = barsX + Ean13.MODULES * m
            assertTrue("dpi $dpi: ліве поле ${left} ≈ праве ${w - right}", abs(left - (w - right)) <= 1.5f)
        }
    }

    /** Каса не читала штрихкод Godex: модуль 3 точки не лишав тихих зон. Тепер 11 модулів ліворуч і 7 праворуч. */
    @Test fun label40x24BarcodeKeepsQuietZones() {
        assertEquals(2, LabelRenderer.labelModule(1f))
        assertEquals(4, LabelRenderer.labelModule(300f / 203.2f))
        for (s in listOf(1f, 300f / 203.2f)) {
            val m = LabelRenderer.labelModule(s)
            val w = 320f * s
            val barsX = LabelRenderer.labelBarsX(w, m, s)
            assertTrue("s $s: ліва тиха зона $barsX", barsX >= LabelRenderer.LABEL_QUIET_LEFT * m)
            assertTrue("s $s: права тиха зона", w - (barsX + Ean13.MODULES * m) >= LabelRenderer.LABEL_QUIET_RIGHT * m)
        }
    }

    @Test fun verticalBarcodeCenteredOnTagHeight() {
        assertEquals(54, LabelRenderer.centeredTop(304f, 196)) // 68×38: 54 зверху, 54 знизу
        assertEquals(302, LabelRenderer.centeredTop(840f, 236)) // 148×105
        assertEquals(282, LabelRenderer.centeredTop(800f, 236)) // 140×100
    }

    /** Як «Принтер етикеток» у 1С: ліворуч бренд і «арт.…», праворуч «ТМ бренд, назва» до 3 рядків. */
    @Test fun labelColumnsLikeOneC() {
        val item = LabelItem(article = "18-FB26", brand = "#Sbabam", name = "Колекційна фігурка-сюрприз YOU YOU – КРИЖАНА КОМАНДА іу")
        val (left, right) = LabelRenderer.labelColumns(item) { it.length <= 26 }
        assertEquals(listOf("#Sbabam", "арт.18-FB26"), left)
        assertEquals(3, right.size)
        assertTrue(right.first().startsWith("ТМ #Sbabam,"))
    }

    @Test fun longNameEndsWithEllipsisOnThirdLine() {
        val (_, right) = LabelRenderer.labelColumns(LabelItem(name = "один два три чотири пʼять шість сім")) { it.length <= 9 }
        assertEquals(3, right.size)
        assertTrue(right.last().endsWith("…"))
    }

    @Test fun brandFromOneCName() {
        assertEquals(listOf("#Sbabam", "арт.18-FB26"), LabelRenderer.labelLeft(LabelItem(article = "18-FB26", name = "ТМ #Sbabam, Колекційна фігурка")))
        assertEquals("", LabelRenderer.brandFromName("Конструктор LEGO, 500 деталей"))
    }

    @Test fun leftColumnSkipsEmpty() {
        assertEquals(listOf("", "арт.91042"), LabelRenderer.labelLeft(LabelItem(article = "91042", name = "Мʼяч")))
        assertTrue(LabelRenderer.labelLeft(LabelItem(name = "Мʼяч")).isEmpty())
    }
}
