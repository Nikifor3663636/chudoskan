package ua.chudo.scanner.ui.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Поле внизу сканера: штрихкод відкриваємо як скан, назву — шукаємо; «N товарів». */
class ScanFieldTest {
    @Test fun goodsCountUkrainian() {
        assertEquals("1 товар", scanGoodsCount(1))
        assertEquals("4 товари", scanGoodsCount(4))
        assertEquals("5 товарів", scanGoodsCount(5))
        assertEquals("11 товарів", scanGoodsCount(11))
        assertEquals("21 товар", scanGoodsCount(21))
    }

    @Test fun typedDigitsAreBarcodeNamesAreSearch() {
        assertTrue(typedBarcode("2000999177385"))
        assertTrue(typedBarcode("48231159"))
        assertFalse("короткий — артикул", typedBarcode("39217"))
        assertFalse(typedBarcode("ролики lumi"))
        assertFalse(typedBarcode("LSW-HA33-GREEN"))
    }
}
