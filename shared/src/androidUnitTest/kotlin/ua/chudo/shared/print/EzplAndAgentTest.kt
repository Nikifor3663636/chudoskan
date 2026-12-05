package ua.chudo.shared.print

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.ui.labelButtonText

/** Етикетки 40×24 з вебу / iPhone — той самий EZPL і завдання для ПК, що на Android. */
class EzplAndAgentTest {
    @Test fun windowsRasterMatchesAgentFixture() {
        val image = MonoImage(8, 4, byteArrayOf(0x80.toByte(), 0x80.toByte(), 0, 0xff.toByte()))
        val wire = byteaHex(windowsRaster(listOf(PrintPage(image, 2)), label = true))
        assertEquals("\\x575052310100000001000000080000000400000002ff800100ff", wire)
    }
    private val crlf = "\r\n"

    @Test fun ezplHeaderLikeAndroid() {
        assertEquals("^Q24,2$crlf^W40$crlf^P2$crlf^L$crlf", EzplGraphic().header(2))
        assertEquals("^Q24,2$crlf^W40$crlf^H05$crlf^S2$crlf^P1$crlf^L$crlf", EzplGraphic(EzplSettings(darkness = 5, speed = 2)).header(1))
        assertEquals("^Q24,0,0$crlf^W40$crlf^P1$crlf^L$crlf", EzplGraphic(EzplSettings(gapMm = 0)).header(1))
        assertTrue(EzplGraphic(EzplSettings(darkness = 40, speed = 99)).header(0).contains("^H19$crlf^S7$crlf^P1$crlf"))
    }

    @Test fun ezplLabelIsHeaderGraphicAndEnd() {
        val img = MonoImage(8, 1, byteArrayOf(0xF0.toByte()))
        val expected = ("^Q24,2$crlf^W40$crlf^P3$crlf^L${crlf}Q0,0,1,1$crlf").encodeToByteArray() + byteArrayOf(0xF0.toByte()) + "${crlf}E$crlf".encodeToByteArray()
        assertArrayEquals(expected, EzplGraphic().render(PrintJob(listOf(PrintPage(img, 3)))))
    }

    @Test fun byteaForPostgrest() = assertEquals("\\x00ff0a", byteaHex(byteArrayOf(0, -1, 10)))

    @Test fun godexThroughShopPc() {
        val godex = ShopPrinter("g1", "Godex G500", "", LabelKind.STICKY, "", transport = "agent", agentId = "pc22", printerName = "Godex G500")
        val brother = ShopPrinter("b1", "Brother", "", LabelKind.PLAIN, "192.168.1.40")
        assertEquals("g1", Printers.forLabels(listOf(brother, godex))?.id)
        assertNull(Printers.forLabels(listOf(brother, godex.copy(agentId = ""))))
    }

    @Test fun labelButton() {
        assertEquals("Друкувати 1 етикетку", labelButtonText(1))
        assertEquals("Друкувати 3 етикетки", labelButtonText(3))
        assertEquals("Друкувати 5 етикеток", labelButtonText(5))
    }

    /** 40×24 мм при 203 dpi — 320×192 точки, як на Android. */
    @Test fun godexLabelSize() = assertEquals(320 to 192, TagLayout.sizeDots(LabelFormat.Label40x24, GODEX_DPI))
}
