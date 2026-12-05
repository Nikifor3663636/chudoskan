package ua.chudo.scanner.ui.scan

import org.junit.Assert.assertEquals
import org.junit.Test

/** Сканер «Цінник»: що бачить консультант після кожного скану. */
class TagScanStatusTest {
    @Test fun added() = assertEquals("До цінників: Автомобіль базовий", tagScanStatus("Автомобіль базовий", "74299057854", already = false))

    @Test fun alreadyInList() = assertEquals("Ще один цінник: 74299057854 · 2 шт", tagScanStatus("74299057854", "74299057854", already = true, copies = 2))

    @Test fun notIn1C() = assertEquals("Немає в залишках: 4820000000999", tagScanStatus(null, "4820000000999", already = false))

    // Кнопка «До цінників» на картці сканера.
    @Test fun buttonAdd() = assertEquals(TagButton("+ До цінників", added = false, enabled = true), tagButtonState("1", emptySet(), adding = false, missing = false))

    @Test fun buttonAdding() = assertEquals(TagButton("Додаю…", added = false, enabled = false), tagButtonState("1", emptySet(), adding = true, missing = false))

    @Test fun buttonInList() = assertEquals(TagButton("✓ У цінниках · 3 шт  +1", added = true, enabled = true), tagButtonState("1", setOf("1"), adding = false, missing = true, copies = 3))

    @Test fun buttonNotIn1C() = assertEquals(TagButton("Немає в залишках", added = false, enabled = true), tagButtonState("1", setOf("2"), adding = false, missing = true))
}
