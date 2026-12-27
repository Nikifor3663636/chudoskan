package app.ruststeps.desktop

import app.ruststeps.core.CodeRunner
import app.ruststeps.core.Practice
import app.ruststeps.core.RunResult
import app.ruststeps.core.Store
import app.ruststeps.core.Task
import app.ruststeps.core.TaskFile
import app.ruststeps.core.TimeTracker
import app.ruststeps.core.Toc
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Проект Cargo с заданиями — его открывают в RustRover.
 *
 * Раз в секунду сверяем файлы с прогрессом в обе стороны:
 * - файл сохранили в RustRover → код попадает в прогресс (и на телефон), решение проверяется;
 * - код изменился на телефоне → файл обновляется, а RustRover сам перечитывает его.
 * Прежняя версия перед перезаписью уходит в `.history`, поэтому потерять код нельзя.
 */
class Workspace(
    val dir: File,
    private val toc: Toc,
    private val practice: Practice,
    private val store: Store,
    private val runner: () -> CodeRunner,
    private val tracker: TimeTracker,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private class Seen(val modified: Long, val size: Long, val code: String?)

    private val seen = ConcurrentHashMap<String, Seen>()
    private val checks = ConcurrentHashMap<String, Job>()
    private val resultsFlow = MutableStateFlow<Map<String, RunResult>>(emptyMap())
    private val busyFlow = MutableStateFlow<Set<String>>(emptySet())
    private val brokenFlow = MutableStateFlow<Set<String>>(emptySet())
    private val solvedFlow = MutableSharedFlow<Task>(extraBufferCapacity = 8)
    private var lastSave = 0L
    private var countedAtSave = 0L

    /** Последние результаты проверки файлов. */
    val results: StateFlow<Map<String, RunResult>> = resultsFlow.asStateFlow()
    val busy: StateFlow<Set<String>> = busyFlow.asStateFlow()

    /** Задания, в файлах которых пропали метки: их можно восстановить через [restore]. */
    val broken: StateFlow<Set<String>> = brokenFlow.asStateFlow()

    /** Задание решено прямо в RustRover. */
    val solved: SharedFlow<Task> = solvedFlow.asSharedFlow()

    fun file(task: Task) = File(dir, "src/${task.page.substringBefore('-')}/${task.fileName}.rs")
    fun codeOf(task: Task) = store.value.code[task.id]?.v ?: task.start

    fun start(): Job = scope.launch(Dispatchers.IO) {
        while (isActive) {
            try {
                if (!File(dir, "Cargo.toml").exists()) createProject()
                poll()
            } catch (_: IOException) {
                // диск занят или папку удалили — попробуем через секунду
            }
            delay(1_000)
        }
    }

    /** Одна сверка всех файлов. */
    fun poll() {
        val broken = mutableSetOf<String>()
        for (task in practice.tasks) if (!sync(task)) broken += task.id
        brokenFlow.value = broken
    }

    private fun sync(task: Task): Boolean {
        val file = file(task)
        val before = seen[task.id]
        val wanted = codeOf(task)
        if (!file.exists()) {
            write(task, wanted)
            return true
        }
        val changed = before == null || before.modified != file.lastModified() || before.size != file.length()
        if (!changed) {
            // Файл тот же; если на другом устройстве появился новый код — записываем.
            if (before.code != null && before.code != wanted) write(task, wanted, keep = true)
            return before.code != null
        }
        val modified = file.lastModified()
        val size = file.length()
        val code = TaskFile.extract(practice.mark, file.readText())
        seen[task.id] = Seen(modified, size, code)
        if (code == null) return false
        if (code == wanted.trimEnd()) return true
        val known = store.value.code[task.id]
        if (before == null && known != null && known.at >= modified) {
            // Приложение было закрыто, а на телефоне код новее, чем в файле.
            write(task, wanted, keep = true)
            return true
        }
        store.setCode(task.id, code)
        countIdeTime()
        check(task)
        return true
    }

    /** Время в RustRover: промежутки между сохранениями, если они короче пяти минут. */
    private fun countIdeTime() {
        val now = clock()
        val gap = (now - lastSave) / 1000
        // Если в это время открыто и само приложение, оно уже посчитало эти секунды.
        val already = tracker.counted - countedAtSave
        tracker.addIde(if (gap in 0..IDE_GAP_SECONDS) (gap - already).coerceAtLeast(0).toInt() else IDE_FIRST_SECONDS)
        lastSave = now
        countedAtSave = tracker.counted
    }

    /** Проверяет текущий код. Новая проверка того же задания отменяет предыдущую. */
    fun check(task: Task): Job {
        checks.remove(task.id)?.cancel()
        val job = scope.launch(Dispatchers.IO) {
            busyFlow.update { it + task.id }
            try {
                val result = runner().run(TaskFile.program(practice.mark, task, codeOf(task)), test = true)
                resultsFlow.update { it + (task.id to result) }
                if (result.kind != RunResult.Kind.UNAVAILABLE) {
                    val first = !store.value.isDone(task.id)
                    store.checked(task.id, result.ok)
                    if (first && result.ok) solvedFlow.tryEmit(task)
                }
            } finally {
                if (checks[task.id] == kotlinx.coroutines.currentCoroutineContext()[Job]) checks.remove(task.id)
                if (!checks.containsKey(task.id)) busyFlow.update { it - task.id }
            }
        }
        checks[task.id] = job
        return job
    }

    fun clearResult(task: String) = resultsFlow.update { it - task }

    /** Пересоздаёт файл с метками, сохранив прежний в истории. */
    fun restore(task: Task) = write(task, codeOf(task), keep = true)

    fun openIn(ide: RustRover, task: Task): String? {
        if (!File(dir, "Cargo.toml").exists()) createProject()
        sync(task)
        val f = file(task)
        return ide.open(dir, f, TaskFile.codeLine(f.readText()))
    }

    private fun write(task: Task, code: String, keep: Boolean = false) {
        val file = file(task)
        if (keep && file.exists()) {
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"))
            val copy = File(dir, ".history/${task.fileName}_$stamp.rs")
            copy.parentFile.mkdirs()
            file.copyTo(copy, overwrite = true)
        }
        file.parentFile.mkdirs()
        file.writeText(TaskFile.render(practice.mark, task, toc.page(task.page), code))
        seen[task.id] = Seen(file.lastModified(), file.length(), code.trimEnd())
    }

    private fun createProject() {
        dir.mkdirs()
        val bins = practice.tasks.joinToString("\n") {
            "[[bin]]\nname = \"${it.fileName}\"\npath = \"src/${it.page.substringBefore('-')}/${it.fileName}.rs\"\n"
        }
        File(dir, "Cargo.toml").writeText(
            """
            |# Создано приложением «Rust по шагам». Решайте задания в папке src: приложение следит за файлами.
            |[package]
            |name = "rust-steps"
            |version = "0.1.0"
            |edition = "2024"
            |publish = false
            |
            |# В заготовках много ещё не используемого кода — предупреждения о нём только мешали бы.
            |[lints.rust]
            |unused = "allow"
            |dead_code = "allow"
            |mixed_script_confusables = "allow"
            |
            |
            """.trimMargin() + bins,
        )
        File(dir, ".gitignore").writeText("/target\n/.history\n")
        File(dir, "README.md").writeText(
            """
            |# Rust по шагам
            |
            |Каждый файл в `src/chNN` — одно задание к главе книги.
            |
            |1. Пишите решение под строкой «Ваш код» и сохраняйте файл.
            |2. Приложение само проверит его и отметит на телефоне.
            |3. Проверить прямо в RustRover: зелёный треугольник рядом с `mod tests`.
            |
            |Прежние версии файлов лежат в папке `.history`.
            |
            """.trimMargin(),
        )
    }

    companion object {
        private const val IDE_GAP_SECONDS = 5 * 60
        private const val IDE_FIRST_SECONDS = 30

        /** Папка пустая, новая или уже наша — туда можно писать задания. */
        fun fits(dir: File): Boolean =
            dir.list().isNullOrEmpty() && !dir.isFile || File(dir, "Cargo.toml").let { it.isFile && "Rust по шагам" in it.readText() }
    }
}
