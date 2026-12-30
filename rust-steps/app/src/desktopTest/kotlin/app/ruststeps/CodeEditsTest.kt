package app.ruststeps

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeysDown
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Density
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.topic.CodeEdits
import app.ruststeps.ui.topic.Editor
import app.ruststeps.ui.topic.EditorState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Помощь при наборе. Курсор в строках отмечен знаком `|`. */
class CodeEditsTest {
    private fun at(s: String) = TextFieldValue(s.replace("|", ""), TextRange(s.indexOf('|')))
    private fun show(v: TextFieldValue) = v.text.substring(0, v.selection.start) + "|" + v.text.substring(v.selection.start)

    /** Печатает [keys] по одному знаку; `⌫` — стереть. */
    private fun type(from: String, keys: String): String {
        var v = at(from)
        for (k in keys) {
            val p = v.selection.start
            val raw = if (k == '⌫') TextFieldValue(v.text.removeRange(p - 1, p), TextRange(p - 1))
            else TextFieldValue(v.text.substring(0, p) + k + v.text.substring(p), TextRange(p + 1))
            v = CodeEdits.typed(v, raw)
        }
        return show(v)
    }

    @Test fun скобки_и_кавычки_закрываются_сами() {
        assertEquals("fn a(|)", type("fn a|", "("))
        assertEquals("fn a()|", type("fn a|", "()"))
        assertEquals("let s = \"|\"", type("let s = |", "\""))
        assertEquals("let s = \"да\"|", type("let s = |", "\"да\""))
        assertEquals("println!(\"{}\", x)|", type("println!|", "(\"{}\", x)"))
    }

    @Test fun перед_словом_скобка_не_удваивается() = assertEquals("(|abc", type("|abc", "("))

    @Test fun лишняя_закрывающая_скобка_ставится() = assertEquals("f(()|)", type("f((|)", ")"))

    @Test fun новая_строка_держит_отступ() {
        assertEquals("    let a = 1;\n    |", type("    let a = 1;|", "\n"))
        assertEquals("fn main() {\n    |\n}", type("fn main() |", "{\n"))
    }

    @Test fun закрывающая_скобка_сдвигается_влево() = assertEquals("fn a() {\n    b();\n}|", type("fn a() {\n    b();\n    |", "}"))

    @Test fun стирание_убирает_пару_и_отступ() {
        assertEquals("f|", type("f|", "(⌫"))
        assertEquals("    |x", type("        |x", "⌫"))
        assertEquals("a|", type("ab|", "⌫"))
    }

    @Test fun два_пробела_не_становятся_точкой() {
        fun keyboard(from: String, to: String) = show(CodeEdits.typed(at(from), at(to)))
        assertEquals("let mut  |{}", keyboard("let mut |{}", "let mut. |{}"))
        assertEquals("пробел сначала стёрт", "let mut  |{}", keyboard("let mut|{}", "let mut. |{}"))
        assertEquals("точка, набранная самим человеком, остаётся", "// Так. |", type("// Так|", ". "))
        assertEquals("a.| b", type("a| b", "."))
    }

    @Test fun программа_набирается_одной_строкой_без_лишних_скобок() {
        val line = "fn count() -> u32 { let mut v = 0; v += 1; if v > 0 { v += 2; } v } fn main() { println!(\"{}\", count()); }"
        assertEquals("$line|", type("|", line))
    }

    /** Настоящее поле ввода с курсором внутри. */
    @OptIn(ExperimentalTestApi::class)
    private fun editor(state: EditorState, run: ComposeUiTest.(type: (String) -> Unit) -> Unit) = runDesktopComposeUiTest(800, 600) {
        setContent { CompositionLocalProvider(LocalDensity provides Density(1f)) { Look(desktop = true, dark = false) { Editor(state) } } }
        val field = onNodeWithContentDescription("Редактор кода")
        field.performClick()
        val insert = field.fetchSemanticsNode().config[SemanticsActions.InsertTextAtCursor].action!!
        run { part -> runOnIdle { part.forEach { insert(AnnotatedString("$it")) } } }
    }

    /** Буквы приходят быстрее, чем рисуется экран: слабый телефон или быстрые пальцы. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun быстрый_набор_даёт_тот_же_код() {
        val line = "fn count() -> u32 { let mut v = vec![(1, 2)]; if v.len() > 0 { v.clear(); } 3 } fn main() { println!(\"{}\", count()); }"
        for (burst in listOf(1, 2, 3, 5, line.length)) EditorState("").let { state -> editor(state) { type ->
            line.chunked(burst).forEach(type)
            waitForIdle()
            assertEquals("по $burst за кадр", line, state.text)
        } }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun правки_отменяются_и_возвращаются() {
        var time = 0L
        val state = EditorState("let a = 1;") { time }
        editor(state) { type ->
            val field = onNodeWithContentDescription("Редактор кода")
            fun keys(key: Key, with: List<Key> = emptyList()) { field.performKeyInput { withKeysDown(with) { pressKey(key) } }; waitForIdle() }
            val ctrl = listOf(Key.CtrlLeft)
            keys(Key.MoveEnd)
            type("\nlet b")
            time += 5_000
            type(" = 2")
            assertEquals("let a = 1;\nlet b = 2", state.text)
            keys(Key.Z, ctrl)
            assertEquals("набранное подряд отменяется вместе", "let a = 1;\nlet b", state.text)
            keys(Key.Z, ctrl)
            assertEquals("let a = 1;", state.text)
            assertFalse(state.canUndo)
            keys(Key.Z, ctrl + Key.ShiftLeft)
            keys(Key.Y, ctrl)
            assertEquals("let a = 1;\nlet b = 2", state.text)
            keys(Key.Slash, ctrl)
            assertEquals("let a = 1;\n// let b = 2", state.text)
            keys(Key.Tab)
            keys(Key.Tab, listOf(Key.ShiftLeft))
            keys(Key.A, ctrl)
            runOnIdle { state.replace(state.text) } // так возвращается наш же код, сохранённый в прогресс
            type("x")
            assertEquals("x", state.text)

            // Пока код открыт здесь, его сохранили в RustRover.
            runOnIdle { state.replace("fn main() {}") }
            type("y")
            assertEquals("курсор остаётся на месте", "fyn main() {}", state.text)
            runOnIdle { repeat(2) { state.undo() } }
            assertEquals("замену тоже можно отменить", "x", state.text)
        }
    }
}
