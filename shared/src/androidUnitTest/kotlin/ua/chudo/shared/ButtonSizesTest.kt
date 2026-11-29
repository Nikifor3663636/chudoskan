package ua.chudo.shared

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.ui.ButtonHeight
import ua.chudo.shared.ui.ButtonTextSize
import ua.chudo.shared.ui.ChipHeight
import java.io.File

/** iPhone / веб — ті самі розміри кнопок, що на Android: 56 dp, чипи 44 dp, текст 16 sp. */
class ButtonSizesTest {
    @Test fun sameSizesAsAndroid() {
        assertEquals(56.dp, ButtonHeight)
        assertEquals(44.dp, ChipHeight)
        assertEquals(16.sp, ButtonTextSize)
    }

    @Test fun screensUseAppButtons() {
        val ui = listOf(File("src/commonMain/kotlin/ua/chudo/shared/ui"), File("shared/src/commonMain/kotlin/ua/chudo/shared/ui")).first { it.isDirectory }
        val raw = Regex("""(^|[^A-Za-z.])(Button|OutlinedButton|FilterChip|AssistChip)\(""")
        val found = ui.listFiles()!!.filter { it.extension == "kt" && it.name != "Buttons.kt" }.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, l -> if (!l.startsWith("import ") && raw.containsMatchIn(l)) "${f.name}:${i + 1}" else null }
        }
        assertTrue("Кнопки й чипи без розмірів Android:\n" + found.joinToString("\n"), found.isEmpty())
    }
}
