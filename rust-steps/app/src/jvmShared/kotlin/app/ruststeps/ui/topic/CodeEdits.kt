package app.ruststeps.ui.topic

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

private const val TAB = 4
private const val OPEN = "{(["
private const val CLOSE = "})]"

/** Мелкая помощь при наборе: отступ на новой строке, парные скобки, удаление отступа целиком. */
object CodeEdits {
    fun typed(old: TextFieldValue, new: TextFieldValue): TextFieldValue {
        if (!new.selection.collapsed || !old.selection.collapsed) return new
        val at = new.selection.start
        val grown = new.text.length - old.text.length
        // Два пробела подряд клавиатура телефона заменяет на «. », одной правкой или двумя. В коде нужны именно пробелы.
        if (grown in 1..2 && at >= 2 && new.text.startsWith(". ", at - 2) && new.text.removeRange(at - 2, at - 2 + grown) == old.text) {
            return put(new.text.replaceRange(at - 2, at - 1, " "), at)
        }
        return when (grown) {
            1 -> if (at > 0 && old.selection.start == at - 1 && old.text.startsWith(new.text.substring(0, at - 1))) inserted(old, new, at) else new
            -1 -> if (old.selection.start == at + 1) erased(old, new, at) else new
            else -> new
        }
    }

    private fun lineStart(s: String, at: Int) = s.lastIndexOf('\n', at - 1) + 1
    private fun indentOf(s: String, at: Int) = lineStart(s, at).let { from -> s.substring(from, at).takeWhile { it == ' ' } }

    private fun inserted(old: TextFieldValue, new: TextFieldValue, at: Int): TextFieldValue {
        val s = new.text
        val ch = s[at - 1]
        val next = s.getOrNull(at)
        val roomy = next == null || next.isWhitespace() || next in CLOSE || next == ',' || next == ';'
        return when {
            ch == '\n' -> {
                val before = old.text.substring(0, at - 1).trimEnd(' ')
                val indent = indentOf(old.text, at - 1)
                val opened = before.lastOrNull()?.let { it in OPEN } == true
                val inner = if (opened) indent + " ".repeat(TAB) else indent
                // Скобку закрываем на своей строке: { | } → {⏎    |⏎}
                val tail = if (opened && next != null && next in CLOSE) "\n$indent" else ""
                put(s.substring(0, at) + inner + tail + s.substring(at), at + inner.length)
            }
            ch in OPEN && roomy -> put(s.substring(0, at) + CLOSE[OPEN.indexOf(ch)] + s.substring(at), at)
            // Закрывающую скобку, которую мы же и поставили, не удваиваем.
            ch in CLOSE && next == ch && balanced(old.text, ch) -> put(old.text, at)
            ch == '}' && s.substring(lineStart(s, at - 1), at - 1).let { it.isNotEmpty() && it.isBlank() } -> {
                val from = lineStart(s, at - 1)
                val cut = minOf(TAB, at - 1 - from)
                put(s.removeRange(from, from + cut), at - cut)
            }
            ch == '"' && next == '"' -> put(old.text, at)
            ch == '"' && roomy && s.getOrNull(at - 2)?.let { it.isLetterOrDigit() || it == '"' || it == '\\' } != true && quotesEven(s.substring(lineStart(s, at - 1), at - 1)) ->
                put(s.substring(0, at) + '"' + s.substring(at), at)
            else -> new
        }
    }

    private fun erased(old: TextFieldValue, new: TextFieldValue, at: Int): TextFieldValue {
        val gone = old.text[at]
        val s = new.text
        if (gone in OPEN && s.getOrNull(at) == CLOSE[OPEN.indexOf(gone)] || gone == '"' && s.getOrNull(at) == '"') return put(s.removeRange(at, at + 1), at)
        val from = lineStart(s, at)
        if (gone == ' ' && at > from && s.substring(from, at).isBlank()) {
            val extra = (at - from) % TAB
            return if (extra == 0) new else put(s.removeRange(at - extra, at), at - extra)
        }
        return new
    }

    private fun balanced(s: String, close: Char) = s.count { it == OPEN[CLOSE.indexOf(close)] } == s.count { it == close }
    private fun quotesEven(s: String) = s.count { it == '"' } % 2 == 0
    private fun put(text: String, at: Int) = TextFieldValue(text, TextRange(at))

    /** Вставка с панели символов: пара «{}» встаёт вокруг выделенного, курсор — между скобками. */
    fun insert(v: TextFieldValue, text: String): TextFieldValue {
        val (from, to) = v.selection.min to v.selection.max
        val pair = text.length == 2 && (text[0] in OPEN || text == "\"\"" || text == "||" || text == "<>")
        if (!pair) return put(v.text.replaceRange(from, to, text), from + text.length)
        return TextFieldValue(v.text.replaceRange(from, to, text[0] + v.text.substring(from, to) + text[1]), TextRange(from + 1, to + 1))
    }

    /** Tab: отступ на курсоре или сдвиг выделенных строк. */
    fun indent(v: TextFieldValue, back: Boolean): TextFieldValue {
        if (v.selection.collapsed && !back) {
            val at = v.selection.start
            val add = TAB - (at - lineStart(v.text, at)) % TAB
            return insert(v, " ".repeat(add))
        }
        return lines(v) { line -> if (back) line.removePrefix(" ".repeat(line.takeWhile { it == ' ' }.length.coerceAtMost(TAB))) else if (line.isBlank()) line else " ".repeat(TAB) + line }
    }

    /** Ctrl+/: закомментировать строки или вернуть обратно. */
    fun comment(v: TextFieldValue): TextFieldValue {
        val from = lineStart(v.text, v.selection.min)
        val to = v.text.indexOf('\n', v.selection.max).let { if (it < 0) v.text.length else it }
        val all = v.text.substring(from, to).lines().filter { it.isNotBlank() }.all { it.trimStart().startsWith("//") }
        return lines(v) { line ->
            val pad = line.takeWhile { it == ' ' }
            if (line.isBlank()) line else if (all) pad + line.trimStart().removePrefix("//").removePrefix(" ") else "$pad// ${line.trimStart()}"
        }
    }

    private fun lines(v: TextFieldValue, change: (String) -> String): TextFieldValue {
        val from = lineStart(v.text, v.selection.min)
        val to = v.text.indexOf('\n', v.selection.max).let { if (it < 0) v.text.length else it }
        val was = v.text.substring(from, to)
        val now = was.lines().joinToString("\n", transform = change)
        val first = change(was.lines().first()).length - was.lines().first().length
        val text = v.text.replaceRange(from, to, now)
        return if (v.selection.collapsed) TextFieldValue(text, TextRange((v.selection.start + first).coerceIn(from, text.length)))
        else TextFieldValue(text, TextRange((v.selection.min + first).coerceAtLeast(from), v.selection.max + now.length - was.length))
    }
}

/** Текст редактора с отменой действий. */
class EditorState(text: String, private val now: () -> Long = System::currentTimeMillis) {
    /** Поле ввода. Код в нём меняем только отсюда, иначе правка не попадёт в историю. */
    val field = TextFieldState(text, TextRange.Zero)
    private val past = ArrayDeque<TextFieldValue>()
    private val future = ArrayDeque<TextFieldValue>()
    private var steps by mutableIntStateOf(0)
    private var lastEdit = 0L

    private val value get() = TextFieldValue(text, field.selection)
    val text get() = field.text.toString()
    val canUndo get() = steps >= 0 && past.isNotEmpty()
    val canRedo get() = steps >= 0 && future.isNotEmpty()

    /**
     * Ввод с клавиатуры. Скобки и отступы добавляем прямо в поле, пока правка не принята: если ждать,
     * когда экран перерисуется, следующая буква быстрого набора попадёт в ещё не исправленный текст.
     */
    fun typed(input: TextFieldBuffer) {
        val old = TextFieldValue(input.originalText.toString(), input.originalSelection)
        val raw = TextFieldValue(input.toString(), input.selection)
        val new = CodeEdits.typed(old, raw)
        if (new != raw) input.put(new)
        note(old, new, false)
    }

    fun insert(text: String) = set(CodeEdits.insert(value, text))
    fun indent(back: Boolean) = set(CodeEdits.indent(value, back))
    fun comment() = set(CodeEdits.comment(value))

    /** Код пришёл извне: из RustRover, с другого устройства или после сброса. */
    fun replace(text: String) {
        if (text != this.text) set(TextFieldValue(text, TextRange(field.selection.start.coerceAtMost(text.length))))
    }

    fun undo() = step(past, future)
    fun redo() = step(future, past)

    private fun set(new: TextFieldValue) {
        note(value, new, true)
        field.edit { put(new) }
    }

    private fun note(old: TextFieldValue, new: TextFieldValue, apart: Boolean) {
        if (new.text == old.text) return
        // Быстрый набор отменяется одним шагом, а не по букве.
        val t = now()
        if (apart || past.isEmpty() || t - lastEdit > 800 || kotlin.math.abs(new.text.length - old.text.length) > 1) {
            past.addLast(old)
            if (past.size > 200) past.removeFirst()
        }
        lastEdit = if (apart) 0 else t
        future.clear()
        steps++
    }

    private fun step(from: ArrayDeque<TextFieldValue>, to: ArrayDeque<TextFieldValue>) {
        val v = from.removeLastOrNull() ?: return
        to.addLast(value)
        field.edit { put(v) }
        lastEdit = 0
        steps++
    }

    private fun TextFieldBuffer.put(new: TextFieldValue) {
        if (toString() != new.text) replace(0, length, new.text)
        selection = new.selection
    }
}
