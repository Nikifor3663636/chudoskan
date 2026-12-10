package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.data.StockSearch

class BarcodeVariantsTest {
    @Test fun upcAAndEan13WithLeadingZeroFindEachOther() {
        // 1С: «840148225510» (UPC-A, Pour Palz); пошук і сканер дають «0840148225510».
        assertEquals(listOf("0840148225510", "840148225510"), StockSearch.barcodeVariants("0840148225510"))
        assertEquals(listOf("840148225510", "0840148225510"), StockSearch.barcodeVariants("840148225510"))
        assertEquals(listOf("4820159391578"), StockSearch.barcodeVariants("4820159391578"))
        assertEquals(listOf("12345670"), StockSearch.barcodeVariants("12345670"))
    }
}
