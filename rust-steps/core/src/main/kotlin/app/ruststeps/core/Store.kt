package app.ruststeps.core

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer

/**
 * Состояние в памяти, которое само сохраняется в JSON-файл.
 *
 * Запись атомарная, предыдущая версия остаётся в `.bak`: внезапное отключение не сотрёт прогресс.
 */
open class JsonFile<T : Any>(private val file: File, private val serializer: KSerializer<T>, default: () -> T) {
    private val flow: MutableStateFlow<T>
    private val lock = Any()
    private var written: T?

    init {
        val loaded = read(file) ?: read(backup())
        flow = MutableStateFlow(loaded ?: default())
        written = loaded
    }

    val state: StateFlow<T> get() = flow.asStateFlow()
    val value: T get() = flow.value

    fun update(change: (T) -> T): T = synchronized(lock) {
        val next = change(flow.value)
        flow.value = next
        next
    }

    /**
     * Сохраняет изменения с небольшой задержкой, чтобы не писать на диск при каждой букве.
     * Файл может на миг занять антивирус, поэтому пробует снова; если не выходит и так, один раз зовёт [onFail].
     */
    fun autosave(scope: CoroutineScope, onFail: (String) -> Unit = {}) = scope.launch(Dispatchers.IO) {
        var failed = 0
        flow.drop(if (written == null) 0 else 1).collectLatest {
            delay(600)
            while (true) {
                val error = save() ?: break
                if (++failed == 3) onFail(error)
                delay(1_500)
            }
            failed = 0
        }
    }

    /** @return текст ошибки или `null` */
    fun save(): String? = synchronized(this) {
        val value = flow.value
        if (value == written) return null
        try {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeText(AppJson.encodeToString(serializer, value))
            if (file.exists()) Files.copy(file.toPath(), backup().toPath(), REPLACE_EXISTING)
            try {
                Files.move(tmp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), file.toPath(), REPLACE_EXISTING)
            }
            written = value
            null
        } catch (e: IOException) {
            e.message ?: e.toString()
        }
    }

    private fun backup() = File(file.path + ".bak")

    private fun read(f: File): T? = runCatching {
        if (f.exists()) AppJson.decodeFromString(serializer, f.readText()) else null
    }.getOrNull()
}

/** Прогресс и все действия, которые его меняют. */
class Store(file: File, val device: String, private val clock: () -> Long = System::currentTimeMillis) :
    JsonFile<Progress>(file, Progress.serializer(), { Progress() }) {

    /** Отметка новее всех известных, даже если часы устройства отстают. */
    private fun edit(change: (Progress, Long) -> Progress) = update { p -> change(p, maxOf(clock(), p.latest() + 1)) }

    fun merge(other: Progress) = update { merge(it, other) }

    fun setRead(page: String, value: Boolean) = edit { p, at -> p.copy(read = p.read + (page to Stamped(value, at))) }
    fun setMark(page: String, value: Boolean) = edit { p, at -> p.copy(marks = p.marks + (page to Stamped(value, at))) }
    fun setNote(page: String, text: String) = edit { p, at ->
        if (p.note(page) == text) p else p.copy(notes = p.notes + (page to Stamped(text, at)))
    }

    fun setPlace(page: String, place: Place) = edit { p, at ->
        if (p.place[page]?.v == place) p else p.copy(place = p.place + (page to Stamped(place, at)))
    }

    fun open(page: String) = edit { p, at -> if (p.last?.v == page) p else p.copy(last = Stamped(page, at)) }

    /** Верный ответ остаётся верным: повторная ошибка его не отменяет. */
    fun answer(question: String, right: Boolean) = edit { p, at ->
        if (p.quiz[question]?.v == true) p else p.copy(quiz = p.quiz + (question to Stamped(right, at)))
    }

    fun setCode(task: String, code: String) = edit { p, at ->
        if (p.code[task]?.v == code) p else p.copy(code = p.code + (task to Stamped(code, at)))
    }

    fun checked(task: String, passed: Boolean) = edit { p, at ->
        val mine = p.tries[task].orEmpty()
        p.copy(
            tries = p.tries + (task to mine + (device to (mine[device] ?: 0) + 1)),
            done = if (passed && task !in p.done) p.done + (task to at) else p.done,
        )
    }

    fun setGoal(minutes: Int) = edit { p, at -> p.copy(goal = Stamped(minutes, at)) }

    fun addTime(day: String, spent: Spent) = update { p ->
        val mine = p.time[device].orEmpty()
        p.copy(time = p.time + (device to mine + (day to (mine[day] ?: Spent()) + spent)))
    }
}

/** Настройки этого устройства: на другие не передаются. */
@kotlinx.serialization.Serializable
data class Settings(
    val device: String = "",
    val name: String = "",
    val theme: Theme = Theme.AUTO,
    /** Размер текста книги, 1.0 — обычный. */
    val textScale: Float = 1f,
    val lang: Lang = Lang.RU,
    /** Код связи: на ПК — свой, на телефоне — код привязанного ПК. */
    val code: String? = null,
    val hosts: List<String> = emptyList(),
    val port: Int = 0,
    val desktopName: String? = null,
    // Только ПК
    val workspace: String? = null,
    val rustRover: String? = null,
    val remoteRun: Boolean = true,
    val background: Boolean = true,
) {
    enum class Theme { AUTO, LIGHT, DARK }
}
