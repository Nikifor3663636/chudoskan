package ua.chudo.scanner.ui.scan

import com.google.mlkit.vision.barcode.common.Barcode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanReadTest {
    @Test fun gtinCheckDigit() {
        assertTrue(gtinValid("4823115906120")) // EAN-13 зі звіту 1С
        assertTrue(gtinValid("2900002946110".let { it.dropLast(1) + Ean13Check(it) })) // внутрішній 290000…
        assertTrue(gtinValid("96385074")) // EAN-8
        assertTrue(gtinValid("036000291452")) // UPC-A
        assertTrue(gtinValid("14823115906127")) // ITF-14 = 1 + EAN-13 з новою контрольною
        assertFalse(gtinValid("4823115906121"))
        assertFalse(gtinValid("48231159061"))
        assertFalse(gtinValid("BOC294611"))
    }

    @Test fun eanWithValidCheckDigitIsTakenAtOnce() {
        assertEquals(ScanTrust.NOW, scanTrust(Barcode.FORMAT_EAN_13, "4823115906120"))
        assertEquals(ScanTrust.REJECT, scanTrust(Barcode.FORMAT_EAN_13, "4823115906121"))
        assertEquals(ScanTrust.NOW, scanTrust(Barcode.FORMAT_EAN_8, "96385074"))
    }

    @Test fun codesWithoutCheckableDigitNeedTwoFrames() {
        assertEquals(ScanTrust.CONFIRM, scanTrust(Barcode.FORMAT_CODE_128, "BOC294611"))
        assertEquals(ScanTrust.CONFIRM, scanTrust(Barcode.FORMAT_CODE_39, "AB-1234"))
        assertEquals(ScanTrust.REJECT, scanTrust(Barcode.FORMAT_CODABAR, "A1B"))
    }

    @Test fun itfOnBoxes() {
        assertEquals(ScanTrust.NOW, scanTrust(Barcode.FORMAT_ITF, "14823115906127"))
        assertEquals(ScanTrust.REJECT, scanTrust(Barcode.FORMAT_ITF, "14823115906128"))
        assertEquals(ScanTrust.REJECT, scanTrust(Barcode.FORMAT_ITF, "1234")) // смугастий фон
        assertEquals(ScanTrust.CONFIRM, scanTrust(Barcode.FORMAT_ITF, "12345678"))
    }

    @Test fun pickPrefersTrustedCode() {
        val picked = pickScan(listOf(Barcode.FORMAT_CODE_128 to "BOC294611", Barcode.FORMAT_EAN_13 to "4823115906120"))
        assertEquals("4823115906120" to ScanTrust.NOW, picked)
        assertNull(pickScan(listOf(Barcode.FORMAT_EAN_13 to "4823115906121", Barcode.FORMAT_EAN_13 to null)))
    }

    @Test fun acceptRules() {
        assertEquals("4823115906120", acceptScan("4823115906120" to ScanTrust.NOW, null))
        assertNull(acceptScan("BOC294611" to ScanTrust.CONFIRM, null))
        assertEquals("BOC294611", acceptScan("BOC294611" to ScanTrust.CONFIRM, "BOC294611"))
        assertNull(acceptScan(null, "BOC294611"))
    }

    @Test fun negativeAndBrightness() {
        // 4×2 кадр із rowStride 6 (зайві байти в кінці рядка).
        val y = byteArrayOf(0, 10, 20, 30, 99, 99, 255.toByte(), 200.toByte(), 100, 50, 99, 99)
        val out = ByteArray(4 * 2 * 3 / 2)
        invertLuma(y, 4, 2, 6, out)
        assertEquals(listOf(255, 245, 235, 225, 0, 55, 155, 205), out.take(8).map { it.toInt() and 0xFF })
        assertEquals(0, lumaMean(ByteArray(64 * 64), 64, 64, 64))
        assertEquals(255, lumaMean(ByteArray(64 * 64) { 255.toByte() }, 64, 64, 64))
    }

    private fun Ean13Check(code: String): Char {
        val sum = code.take(12).reversed().withIndex().sumOf { (i, c) -> (c - '0') * if (i % 2 == 0) 3 else 1 }
        return '0' + (10 - sum % 10) % 10
    }
}
