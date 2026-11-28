package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceLabelTest {
    @Test
    fun manufacturerModelAndroidAndApp() {
        assertEquals("Samsung SM-A525F, Android 14, 3.3.22", deviceLabel("samsung", "SM-A525F", "14", "3.3.22"))
    }

    @Test
    fun manufacturerIsNotRepeated() {
        assertEquals("Xiaomi Redmi Note 12, Android 13, 3.3.22", deviceLabel("Xiaomi", "Xiaomi Redmi Note 12", "13", "3.3.22"))
        assertEquals("Pixel 8, Android 15, 3.3.22", deviceLabel("", "Pixel 8", "15", "3.3.22"))
    }

    @Test
    fun emptyPartsAreSkippedAndLengthIsLimited() {
        assertEquals("Nokia X, 3.3.22", deviceLabel("Nokia", "X", " ", "3.3.22"))
        assertEquals(80, deviceLabel("A", "B".repeat(200), "14", "3.3.22").length)
    }
}
