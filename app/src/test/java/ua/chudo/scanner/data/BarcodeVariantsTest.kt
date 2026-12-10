package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Test

class BarcodeVariantsTest {
    @Test fun upcAAndEan13WithLeadingZeroFindEachOther() {
        assertEquals(listOf("0840148225510", "840148225510"), NetworkAvailability.barcodeVariants("0840148225510"))
        assertEquals(listOf("840148225510", "0840148225510"), NetworkAvailability.barcodeVariants("840148225510"))
        assertEquals(listOf("4820159391578"), NetworkAvailability.barcodeVariants("4820159391578"))
    }
}
