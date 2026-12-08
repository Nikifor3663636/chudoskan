package ua.chudo.shared

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.ui.ScanKeySize
import ua.chudo.shared.ui.ScanRaise

/** Піднята кнопка «Скан» (веб), як на Android. */
class RaisedScanTest {
    @Test fun bigAndRaised() {
        assertTrue(ScanKeySize >= 56.dp)
        assertTrue(ScanRaise in 12.dp..24.dp)
    }
}
