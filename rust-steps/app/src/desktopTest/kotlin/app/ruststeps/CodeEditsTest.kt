package app.ruststeps

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import app.ruststeps.ui.practice.CodeEdits
import org.junit.Assert.assertEquals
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

    @Test fun программа_набирается_одной_строкой_без_лишних_скобок() {
        val line = "fn count() -> u32 { let mut v = 0; v += 1; if v > 0 { v += 2; } v } fn main() { println!(\"{}\", count()); }"
        assertEquals("$line|", type("|", line))
    }
}
