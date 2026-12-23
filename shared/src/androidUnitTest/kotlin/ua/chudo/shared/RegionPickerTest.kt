package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.core.Region
import ua.chudo.shared.ui.regionsForPicker

class RegionPickerTest {
    private val all = listOf(Region("kyiv", "Київ"), Region("odesa", "Одеса"), Region("vin", "Вінниця"), Region("izm", "Ізмаїл"))

    @Test fun selectedFirstThenDirectoryOrder() {
        assertEquals(listOf("Одеса", "Київ", "Вінниця", "Ізмаїл"), regionsForPicker(all, "odesa", "").map { it.name })
    }

    @Test fun searchIgnoresCaseAndSpaces() {
        assertEquals(listOf("Одеса"), regionsForPicker(all, "kyiv", "  оде ").map { it.name })
        assertEquals(emptyList<String>(), regionsForPicker(all, "kyiv", "Львів").map { it.name })
    }

    @Test fun pickerOpensNearlyFullScreenSoResultsStayAboveKeyboard() {
        // Знайдені міста — одразу під пошуком угорі, а не внизу шторки під клавіатурою.
        org.junit.Assert.assertTrue(ua.chudo.shared.ui.PICKER_HEIGHT >= 0.85f)
        val src = listOf(java.io.File("src/commonMain/kotlin/ua/chudo/shared/ui/Screens.kt"), java.io.File("shared/src/commonMain/kotlin/ua/chudo/shared/ui/Screens.kt")).first { it.isFile }.readText()
        val picker = src.substring(src.indexOf("fun RegionPicker("), src.indexOf("internal fun HistoryRow"))
        org.junit.Assert.assertTrue(".fillMaxHeight(PICKER_HEIGHT)" in picker)
        org.junit.Assert.assertFalse("heightIn(max" in picker)
    }
}
