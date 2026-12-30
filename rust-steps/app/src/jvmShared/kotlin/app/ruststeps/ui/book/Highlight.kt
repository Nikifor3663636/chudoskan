package app.ruststeps.ui.book

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import app.ruststeps.ui.kit.Palette
import app.ruststeps.ui.kit.Syntax

private val keywords = setOf(
    "as", "async", "await", "break", "const", "continue", "crate", "dyn", "else", "enum", "extern", "false", "fn", "for", "if", "impl", "in",
    "let", "loop", "match", "mod", "move", "mut", "pub", "ref", "return", "self", "Self", "static", "struct", "super", "trait", "true", "type",
    "unsafe", "use", "where", "while", "union", "macro_rules",
)
private val primitives = setOf(
    "i8", "i16", "i32", "i64", "i128", "isize", "u8", "u16", "u32", "u64", "u128", "usize", "f32", "f64", "bool", "char", "str",
)

private val stringStart = Regex("""(?:[bc]?r#*|[bc])"""")
// `\}` экранируем: без этого выражение понимает Java, но не Android.
private val charLiteral = Regex("""'(?:\\(?:u\{[^}]*\}|x..|.)|[^\\'])'""")

/** Раскраска кода: Rust, TOML и вывод терминала. */
fun highlight(text: String, lang: String, c: Palette): AnnotatedString = when (lang) {
    "rust" -> rust(text, c.syntax)
    "toml" -> toml(text, c.syntax)
    "console", "text", "powershell", "cmd" -> console(text, c)
    else -> AnnotatedString(text)
}

private fun rust(s: String, c: Syntax): AnnotatedString {
    val b = AnnotatedString.Builder(s)
    fun paint(from: Int, to: Int, color: Color) = b.addStyle(SpanStyle(color = color), from, to.coerceAtMost(s.length))

    fun word(at: Int): Int {
        var i = at
        while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '_')) i++
        return i
    }

    /** Конец строки в кавычках, начатой в [at]. */
    fun quoted(at: Int): Int {
        var i = at + 1
        while (i < s.length && s[i] != '"') i += if (s[i] == '\\') 2 else 1
        return i + 1
    }

    var i = 0
    while (i < s.length) {
        val ch = s[i]
        val from = i
        when {
            s.startsWith("//", i) -> {
                i = s.indexOf('\n', i).let { if (it < 0) s.length else it }
                paint(from, i, c.comment)
            }
            s.startsWith("/*", i) -> {
                var depth = 0
                while (i < s.length) {
                    if (s.startsWith("/*", i)) { depth++; i += 2 } else if (s.startsWith("*/", i)) { depth--; i += 2; if (depth == 0) break } else i++
                }
                paint(from, i, c.comment)
            }
            ch == '"' -> { i = quoted(i); paint(from, i, c.string) }
            // r"…", r#"…"#, b"…", c"…"
            (ch == 'r' || ch == 'b' || ch == 'c') && stringStart.matchesAt(s, i) && (i == 0 || !s[i - 1].isLetterOrDigit()) -> {
                val quote = s.indexOf('"', i)
                val hashes = s.substring(i, quote).count { it == '#' }
                i = if ('r' in s.substring(i, quote)) {
                    val end = "\"" + "#".repeat(hashes)
                    s.indexOf(end, quote + 1).let { if (it < 0) s.length else it + end.length }
                } else quoted(quote)
                paint(from, i, c.string)
            }
            // 'a' и '\n' — символ, 'a без закрывающей кавычки — время жизни.
            ch == '\'' -> {
                val char = charLiteral.matchAt(s, i)
                i = if (char != null) i + char.value.length else word(i + 1)
                paint(from, i, if (char != null) c.string else c.lifetime)
            }
            ch == '#' && (s.startsWith("#[", i) || s.startsWith("#![", i)) -> {
                var depth = 0
                while (i < s.length) {
                    if (s[i] == '[') depth++
                    if (s[i] == ']' && --depth == 0) { i++; break }
                    i++
                }
                paint(from, i, c.macro)
            }
            ch.isDigit() -> {
                while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '_' || (s[i] == '.' && i + 1 < s.length && s[i + 1].isDigit() && '.' !in s.substring(from, i)))) i++
                paint(from, i, c.number)
            }
            ch.isLetter() || ch == '_' -> {
                i = word(i)
                val name = s.substring(from, i)
                val next = s.getOrNull(i)
                when {
                    name in keywords -> paint(from, i, c.keyword)
                    next == '!' && s.getOrNull(i + 1) != '=' -> { i++; paint(from, i, c.macro) }
                    name in primitives || name[0].isUpperCase() -> paint(from, i, c.type)
                    next == '(' || (next == ':' && s.startsWith("::<", i)) -> paint(from, i, c.function)
                }
            }
            else -> i++
        }
        if (i > s.length) i = s.length
    }
    return b.toAnnotatedString()
}

private fun toml(s: String, c: Syntax): AnnotatedString {
    val b = AnnotatedString.Builder(s)
    fun paint(r: Regex, color: Color, group: Int = 0) = r.findAll(s).forEach { m -> m.groups[group]?.range?.let { b.addStyle(SpanStyle(color = color), it.first, it.last + 1) } }
    paint(Regex("""(?m)^\s*([\w.-]+)\s*="""), c.type, 1)
    paint(Regex(""""[^"\n]*""""), c.string)
    paint(Regex("""(?m)^\[.*]"""), c.keyword)
    paint(Regex("""(?m)#.*$"""), c.comment)
    return b.toAnnotatedString()
}

fun console(s: String, c: Palette): AnnotatedString {
    val b = AnnotatedString.Builder(s)
    fun paint(r: Regex, color: Color, bold: Boolean = false) =
        r.findAll(s).forEach { b.addStyle(SpanStyle(color = color, fontWeight = if (bold) FontWeight.Bold else null), it.range.first, it.range.last + 1) }
    paint(Regex("""(?m)^\$ .*$"""), c.label, true)
    paint(Regex("""(?m)^\s*(?:-->|=|\|| *\d+ \|).*?(?=\s|$)"""), c.blue.ink)
    paint(Regex("""(?m)^(?:error(?:\[E\d+])?|thread .* panicked at).*$"""), c.red.ink, true)
    paint(Regex("""(?m)^warning.*$"""), c.orange.ink, true)
    paint(Regex("""(?m)\^+|(?<=\| ).*\b-{2,}"""), c.red.ink)
    paint(Regex("""(?m)^\s*(?:help|note):"""), c.syntax.function, true)
    paint(Regex("""(?m)\bok$"""), c.green.ink, true)
    paint(Regex("""(?m)\bFAILED\b"""), c.red.ink, true)
    return b.toAnnotatedString()
}
