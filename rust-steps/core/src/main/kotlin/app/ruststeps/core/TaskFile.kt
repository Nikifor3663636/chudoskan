package app.ruststeps.core

/**
 * Файл задания для RustRover.
 *
 *     // условие
 *     // ───────── Ваш код ─────────
 *     fn main() { … }
 *     // ───────── Проверка: ниже ничего менять не нужно ─────────
 *     #[cfg(test)] mod tests { … }
 *
 * Обратно читается только часть между метками, а если их стёрли, вставив решение поверх всего файла, — весь код
 * до тестов. Проверка всегда идёт с исходными тестами, поэтому случайная правка внизу файла ничего не сломает.
 */
object TaskFile {
    private const val CODE_MARK = "// ───────── Ваш код ─────────"
    private const val TESTS = "#[cfg(test)]\nmod tests {"
    private const val WRAP = 96

    /** Программа целиком: код пользователя с первой строки, чтобы номера строк в ошибках совпадали с редактором. */
    fun program(mark: String, task: Task, code: String) = buildString {
        append(code.trimEnd()).append("\n\n").append(mark).append("\n$TESTS\n    use super::*;\n\n")
        task.tests.lines().forEach { append(if (it.isBlank()) "" else "    $it").append('\n') }
        append("}\n")
    }

    fun render(mark: String, task: Task, page: Page?, code: String) = buildString {
        append("// ${task.title}\n")
        if (page != null) append("// Книга: ${listOfNotNull(page.num, page.title(Lang.RU)).joinToString(" ")}\n")
        append("//\n")
        for (paragraph in task.text.split("\n")) {
            if (paragraph.isBlank()) append("//\n") else wrap(paragraph).forEach { append("// $it\n") }
        }
        append("//\n// Сохраните файл — «Rust по шагам» проверит решение и отметит его на всех устройствах.\n")
        append(CODE_MARK).append('\n')
        append(program(mark, task, code))
    }

    /** Код пользователя из файла. */
    fun extract(mark: String, file: String): String {
        val text = file.replace("\r\n", "\n")
        val from = text.indexOf(CODE_MARK).let { if (it < 0) 0 else it + CODE_MARK.length }
        val to = listOf(mark, TESTS).map { text.indexOf(it, from) }.filter { it >= 0 }.minOrNull() ?: text.length
        return tidy(text.substring(from, to))
    }

    /** Код таким, каким он вернётся из файла: без пустых строк по краям и с обычными переносами. */
    fun tidy(code: String) = code.replace("\r\n", "\n").trim('\n').trimEnd()

    /** Номер строки (с единицы), с которой начинается код: туда ставим курсор. */
    fun codeLine(file: String) = file.lineSequence().indexOfFirst { it.trimEnd() == CODE_MARK } + 2

    private fun wrap(text: String): List<String> {
        val out = mutableListOf<String>()
        var line = ""
        for (word in text.split(" ")) {
            if (line.isNotEmpty() && line.length + word.length + 1 > WRAP) {
                out += line
                line = word
            } else {
                line = if (line.isEmpty()) word else "$line $word"
            }
        }
        return out + line
    }
}
