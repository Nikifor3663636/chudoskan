package ua.chudo.shared.print

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ті самі перевірки, що на Android: EAN-13, PackBits і PCL для Brother. */
class PclAndEanTest {
    @Test fun ean13CheckDigit() {
        assertEquals(4, Ean13.checkDigit("570201691111"))
        assertEquals(1, Ean13.checkDigit("400638133393"))
        assertEquals(0, Ean13.checkDigit("482000000000"))
        assertEquals(3, Ean13.checkDigit("200099900000"))
    }

    @Test fun ean13Normalize() {
        assertEquals("5702016911114", Ean13.normalize("570201691111"))
        assertEquals("5702016911114", Ean13.normalize("5702016911114"))
    }

    @Test fun packBitsMatchesAppleExample() {
        val raw = hex("AAAAAA80002AAAAAAAAA80002A22AAAAAAAAAAAAAAAAAAAA")
        assertArrayEquals(hex("FEAA0280002AFDAA0380002A22F7AA"), PackBits.encode(raw))
    }

    @Test fun pclPageStructure() {
        val img = MonoImage.of(80, 3) { x, y -> y == 1 && x == 72 }
        val s = PclRaster().render(PrintJob(listOf(PrintPage(img)))).map { (it.toInt() and 0xFF).toChar() }.joinToString("")
        val esc = "\u001B"
        val crlf = "\r\n"
        assertTrue(s.startsWith("$esc%-12345X@PJL JOB NAME=\"ChudoScan\"$crlf@PJL ENTER LANGUAGE=PCL$crlf${esc}E$esc&l26A$esc&l0O$esc&l0E$esc*t300R"))
        assertTrue(s.contains("$esc&l1X$esc*p0x0Y$esc*r9S$esc*r3T$esc*b2M$esc*r1A"))
        assertTrue(s.contains("$esc*b1Y$esc*b2W\u0000@$esc*rC\u000C"))
        assertTrue(s.endsWith("${esc}E$esc%-12345X@PJL EOJ NAME=\"ChudoScan\"$crlf$esc%-12345X"))
    }

    @Test fun formatPriceLikeAndroid() {
        assertEquals("129", formatPrice(129.0))
        assertEquals("129,90", formatPrice(129.9))
        assertEquals("1259,05", formatPrice(1259.05))
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
