package ua.chudo.scanner.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Оновлення докачується: дописуємо лише на 206 у відповідь на Range. */
class UpdateResumeTest {
    @Test fun appendOnlyOnPartialContent() {
        assertTrue(appendPart(1_000, 206))
        assertFalse(appendPart(1_000, 200))
        assertFalse(appendPart(0, 206))
        assertFalse(appendPart(0, 200))
    }
}
