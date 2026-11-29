package ua.chudo.scanner.ui.common

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.scanner.ui.theme.ButtonHeight
import ua.chudo.scanner.ui.theme.ButtonTextSize
import ua.chudo.scanner.ui.theme.ChipHeight
import java.io.File

/** Усі кнопки однакові: дрібних натискних елементів у розділах немає. */
class ButtonSizesTest {
    @Test fun standardSizes() {
        assertEquals(56.dp, ButtonHeight)
        assertEquals(44.dp, ChipHeight)
        assertEquals(16.sp, ButtonTextSize)
    }

    @Test fun noSmallTappableElements() {
        val ui = listOf(File("src/main/java/ua/chudo/scanner/ui"), File("app/src/main/java/ua/chudo/scanner/ui")).first { it.isDirectory }
        val height = Regex("""(?:\.height\(|heightIn\(min = |\.size\()(\d+)\.dp""")
        val tappable = Regex("""clickable|toggleable|selectable|onClick""")
        val small = ui.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            val lines = f.readLines()
            // Рядки «Icon(…)» — сам значок усередині кнопки, а не площа натискання.
            lines.indices.filterNot { lines[it].trimStart().startsWith("Icon(") }.flatMap { i ->
                // Висота й обробник натискання — у тому самому ланцюжку модифікаторів (той самий або сусідній рядок).
                val around = lines.subList(maxOf(0, i - 1), minOf(lines.size, i + 2)).joinToString(" ")
                height.findAll(lines[i]).map { it.groupValues[1].toInt() }
                    .filter { it in 25 until 44 && tappable.containsMatchIn(around) }
                    .map { "${f.name}:${i + 1} — $it dp" }.toList()
            }
        }.toList()
        assertTrue("Дрібні кнопки (менше 44 dp):\n" + small.joinToString("\n"), small.isEmpty())
    }
}
