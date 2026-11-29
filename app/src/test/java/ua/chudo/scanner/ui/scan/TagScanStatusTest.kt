package ua.chudo.scanner.ui.scan

import org.junit.Assert.assertEquals
import org.junit.Test

/** Сканер «Цінник»: що бачить консультант після кожного скану. */
class TagScanStatusTest {
    @Test fun added() = assertEquals("До цінників: Автомобіль базовий", tagScanStatus("Автомобіль базовий", "74299057854", already = false))

    @Test fun alreadyInList() = assertEquals("Уже в цінниках: 74299057854", tagScanStatus("74299057854", "74299057854", already = true))

    @Test fun notIn1C() = assertEquals("Немає в 1С: 4820000000999", tagScanStatus(null, "4820000000999", already = false))
}
