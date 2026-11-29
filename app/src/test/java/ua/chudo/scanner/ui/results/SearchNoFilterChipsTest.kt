package ua.chudo.scanner.ui.results

import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

/** На екрані пошуку немає чипів «Є в магазині», «Акції», «Новинки» — власник попросив прибрати. */
class SearchNoFilterChipsTest {
    @Test fun noFilterChips() {
        val src = listOf(
            File("src/main/java/ua/chudo/scanner/ui/results/ResultsScreen.kt"),
            File("app/src/main/java/ua/chudo/scanner/ui/results/ResultsScreen.kt"),
        ).first { it.isFile }.readText()
        listOf("SearchChip(\"Є в магазині\"", "SearchChip(\"Акції\"", "SearchChip(\"Новинки\"").forEach {
            assertFalse("Чип повернувся: $it", it in src)
        }
    }
}
