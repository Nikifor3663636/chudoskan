package ua.chudo.shared

import androidx.compose.ui.text.input.KeyboardType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.ui.nativeKindFor
import java.io.File

/**
 * iPhone у браузері й на екрані «Додому»: клавіатура відкривається лише від дотику до справжнього HTML-поля.
 * Поле Compose з обхідним «запалом» (keyboardTarget) на екрані «Додому» клавіатуру не відкриває.
 */
class IphoneKeyboardTest {
    private val ui = listOf(File("src/commonMain/kotlin/ua/chudo/shared/ui"), File("shared/src/commonMain/kotlin/ua/chudo/shared/ui"))
        .first { it.isDirectory }

    @Test fun everyFieldIsRealHtmlInputOnIphone() {
        // keyboardTarget() лишається тільки запасним шляхом у typing() і authInput() для браузерів без справжніх полів.
        val allowed = setOf("Buttons.kt", "AuthParts.kt")
        val found = ui.listFiles()!!.filter { it.extension == "kt" && it.name !in allowed }.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, l -> if (!l.startsWith("import ") && "keyboardTarget()" in l) "${f.name}:${i + 1}" else null }
        }
        assertTrue("Поля без справжнього HTML-поля на iPhone:\n" + found.joinToString("\n"), found.isEmpty())
    }

    @Test fun screensDoNotUseMaterialTextFields() {
        // OutlinedTextField / TextField не мають справжнього поля на iPhone — тільки AuthTextInput, MinePasswordField, typing().
        val raw = Regex("""(^|[^A-Za-z.])(OutlinedTextField|TextField)\(""")
        val found = ui.listFiles()!!.filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, l -> if (!l.startsWith("import ") && raw.containsMatchIn(l)) "${f.name}:${i + 1}" else null }
        }
        assertTrue("Поля Material без справжнього поля на iPhone:\n" + found.joinToString("\n"), found.isEmpty())
    }

    @Test fun copyHappensDuringTouchOnIphone() {
        // iPhone дає записати в буфер лише під час дотику: кожне копіювання — разом із copyOnTap.
        val found = ui.listFiles()!!.filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, l -> if ("setText(" in l && "copyOnTap(" !in l) "${f.name}:${i + 1}" else null }
        }
        assertTrue("Копіювання без copyOnTap (на iPhone не спрацює):\n" + found.joinToString("\n"), found.isEmpty())
    }

    @Test fun printDialogOpensDuringTouchOnIphone() {
        // window.print() поза дотиком iPhone ігнорує: на iPhone вікно відкриває printOnTap, а не натискання Compose.
        val sheet = File(ui, "PrintSheet.kt").readText()
        assertTrue("кнопка друку без printOnTap", ".printOnTap(" in sheet)
        val calls = sheet.lines().filter { "openSystemPrint()" in it && !it.trimStart().startsWith("import") }
        assertTrue("openSystemPrint() без перевірки iPhone: $calls", calls.all { "nativeTextInputs" in it })
    }

    @Test fun fieldTextUsesSameFontAsHtmlInput() {
        // Курсор справжнього поля стоїть там, де текст за шрифтом IBM Plex; Compose має малювати тим самим шрифтом,
        // інакше курсор відходить від тексту (зміна пароля, ім'я, пошук).
        val bad = ui.listFiles()!!.filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, l ->
                if ("textStyle = TextStyle(fontSize" in l || "textStyle = androidx.compose.ui.text.TextStyle(fontSize" in l || "bodyLarge.copy(color = typedColor" in l) "${f.name}:${i + 1}" else null
            }
        }
        assertTrue("Поле без fieldTextStyle:\n" + bad.joinToString("\n"), bad.isEmpty())
        assertEquals(3, File(ui, "AuthParts.kt").readText().split("fieldTextStyle(17.sp").size - 1)
    }

    @Test fun ipFieldOpensDigitKeyboard() {
        assertEquals(NativeInputKind.DECIMAL, nativeKindFor(KeyboardType.Decimal))
        assertEquals(NativeInputKind.DECIMAL, nativeKindFor(KeyboardType.Number))
        assertEquals(NativeInputKind.PHONE, nativeKindFor(KeyboardType.Phone))
        assertEquals(NativeInputKind.TEXT, nativeKindFor(KeyboardType.Text))
    }
}
