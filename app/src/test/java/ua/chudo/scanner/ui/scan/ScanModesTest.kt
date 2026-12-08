package ua.chudo.scanner.ui.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Сканер за прототипом: режими «Товар / У цінники / У кошик», заголовок за режимом, кнопки картки під будь-який екран. */
class ScanModesTest {
    @Test fun modesInPrototypeOrder() {
        assertEquals(listOf("Товар", "У цінники", "У кошик"), SCAN_MODES.map { it.second })
        assertEquals(listOf(ScanTab.PRODUCT, ScanTab.PRICE, ScanTab.CART), SCAN_MODES.map { it.first })
    }

    @Test fun titleFollowsMode() {
        assertEquals("Наведіть на штрихкод", scanTitle(ScanTab.PRODUCT))
        assertEquals("Скан → у цінники", scanTitle(ScanTab.PRICE))
        assertEquals("Скан → у кошик", scanTitle(ScanTab.CART))
    }

    @Test fun threeButtonsInRowOnlyWhenTheyFit() {
        assertTrue(scanButtonsInOneRow(400f, 1f))   // звичайний телефон
        assertFalse(scanButtonsInOneRow(328f, 1f))  // вузький (360 dp без полів)
        assertFalse(scanButtonsInOneRow(400f, 1.3f)) // великий системний шрифт
    }
}
