package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.ui.SCAN_MODES
import ua.chudo.shared.ui.ScanTab
import ua.chudo.shared.ui.scanButtonsInOneRow
import ua.chudo.shared.ui.scanTitle

/** Сканер (веб) за прототипом: режими, заголовок за режимом, кнопки картки під будь-який екран. */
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
        assertTrue(scanButtonsInOneRow(361f, 1f))
        assertFalse(scanButtonsInOneRow(300f, 1f))
        assertFalse(scanButtonsInOneRow(361f, 1.3f))
    }
}
