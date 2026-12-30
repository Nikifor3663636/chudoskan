package app.ruststeps.core

import kotlinx.serialization.Serializable

/** Значение и момент, когда его записали: при слиянии побеждает более позднее. */
@Serializable
data class Stamped<T>(val v: T, val at: Long)

/** Место чтения: номер блока в списке. Для перевода и оригинала блоки разные, поэтому помним язык. */
@Serializable
data class Place(val block: Int, val lang: String)

/** Секунды занятий за день: чтение, практика в приложении, работа в RustRover. */
@Serializable
data class Spent(val read: Int = 0, val practice: Int = 0, val ide: Int = 0) {
    val total get() = read + practice + ide
    operator fun plus(o: Spent) = Spent(read + o.read, practice + o.practice, ide + o.ide)

    /** То же время в целых минутах: части округлены так, что в сумме дают общее время. */
    fun minutes(): Spent {
        val parts = listOf(read, practice, ide)
        val lost = total / 60 - parts.sumOf { it / 60 }
        val up = parts.indices.sortedByDescending { parts[it] % 60 }.take(lost)
        val (r, p, i) = parts.mapIndexed { n, s -> s / 60 + if (n in up) 1 else 0 }
        return Spent(r, p, i)
    }
}

/**
 * Всё, что синхронизируется между телефоном и ПК.
 *
 * Слияние [merge] не зависит от порядка и повторов, поэтому устройства могут обмениваться состоянием
 * когда угодно, в том числе после недели порознь: ни время, ни решённые задания не теряются.
 */
@Serializable
data class Progress(
    val read: Map<String, Stamped<Boolean>> = emptyMap(),
    val marks: Map<String, Stamped<Boolean>> = emptyMap(),
    val notes: Map<String, Stamped<String>> = emptyMap(),
    val place: Map<String, Stamped<Place>> = emptyMap(),
    val last: Stamped<String>? = null,
    val quiz: Map<String, Stamped<Boolean>> = emptyMap(),
    /** Код пользователя по заданиям. */
    val code: Map<String, Stamped<String>> = emptyMap(),
    /** Задание → когда решено впервые. */
    val done: Map<String, Long> = emptyMap(),
    /** Задание → устройство → число проверок. */
    val tries: Map<String, Map<String, Int>> = emptyMap(),
    /** Устройство → день (2026-12-27) → время. Каждое устройство пишет только в свою строку. */
    val time: Map<String, Map<String, Spent>> = emptyMap(),
    /** Цель на день, минут. */
    val goal: Stamped<Int>? = null,
) {
    fun isRead(page: String) = read[page]?.v == true
    fun isMarked(page: String) = marks[page]?.v == true
    fun isDone(task: String) = task in done
    fun note(page: String) = notes[page]?.v.orEmpty()
    fun triesOf(task: String) = tries[task]?.values?.sum() ?: 0
    val goalMinutes get() = goal?.v ?: DEFAULT_GOAL

    /** Самая поздняя отметка времени — чтобы новые записи точно были новее уже известных. */
    fun latest(): Long = maxOf(
        listOf(read, marks, notes, place, quiz, code).maxOf { m -> m.values.maxOfOrNull { it.at } ?: 0 },
        last?.at ?: 0,
        goal?.at ?: 0,
    )

    companion object {
        const val DEFAULT_GOAL = 30
    }
}

private fun <T> newer(a: Stamped<T>, b: Stamped<T>): Stamped<T> = when {
    a.at != b.at -> if (a.at > b.at) a else b
    // Одинаковая отметка — случайность; важно лишь, чтобы оба устройства выбрали одно и то же.
    else -> if (a.v.toString() >= b.v.toString()) a else b
}

private fun <T : Any> newerOrOnly(a: Stamped<T>?, b: Stamped<T>?) = if (a != null && b != null) newer(a, b) else a ?: b

private fun <K, V> union(a: Map<K, V>, b: Map<K, V>, pick: (V, V) -> V): Map<K, V> {
    if (a.isEmpty() || a == b) return b
    if (b.isEmpty()) return a
    val out = LinkedHashMap(a)
    for ((k, v) in b) out[k] = out[k]?.let { pick(it, v) } ?: v
    return out
}

fun merge(a: Progress, b: Progress) = Progress(
    read = union(a.read, b.read, ::newer),
    marks = union(a.marks, b.marks, ::newer),
    notes = union(a.notes, b.notes, ::newer),
    place = union(a.place, b.place, ::newer),
    last = newerOrOnly(a.last, b.last),
    quiz = union(a.quiz, b.quiz, ::newer),
    code = union(a.code, b.code, ::newer),
    done = union(a.done, b.done, ::minOf),
    tries = union(a.tries, b.tries) { x, y -> union(x, y, ::maxOf) },
    time = union(a.time, b.time) { x, y ->
        union(x, y) { p, q -> Spent(maxOf(p.read, q.read), maxOf(p.practice, q.practice), maxOf(p.ide, q.ide)) }
    },
    goal = newerOrOnly(a.goal, b.goal),
)
