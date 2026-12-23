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
}
