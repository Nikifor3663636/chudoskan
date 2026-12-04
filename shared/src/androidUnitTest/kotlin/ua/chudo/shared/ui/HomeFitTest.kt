package ua.chudo.shared.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Головна без прокрутки: «Нещодавні» — лише ті рядки, що вміщаються над плитками. */
class HomeFitTest {
    private val parts = listOf(60, 64, 64, 64) // заголовок і три рядки

    @Test fun allFit() = assertEquals(parts, fitHeights(parts, { it }, 300))

    @Test fun onlyTwoRowsFit() = assertEquals(listOf(60, 64, 64), fitHeights(parts, { it }, 200))

    @Test fun noRowFitsDropsTitleToo() = assertEquals(emptyList<Int>(), fitHeights(parts, { it }, 100))

    @Test fun noHistory() = assertEquals(emptyList<Int>(), fitHeights(emptyList<Int>(), { it }, 500))
}
