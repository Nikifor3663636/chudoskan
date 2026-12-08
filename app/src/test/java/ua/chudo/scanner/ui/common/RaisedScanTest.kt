package ua.chudo.scanner.ui.common

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Test

/** Піднята кнопка «Скан», як у прототипі: велика під палець і помітно над панеллю. */
class RaisedScanTest {
    @Test fun bigAndRaised() {
        assertTrue(ScanKeySize >= 56.dp)
        assertTrue(ScanRaise in 12.dp..24.dp)
    }
}
