package app.ruststeps.core

import java.time.LocalDate

/** Подсчёты для экрана «Прогресс». */
object Stats {
    /** День засчитывается в серию, если занимались хотя бы столько секунд. */
    const val STREAK_SECONDS = 5 * 60

    fun day(p: Progress, date: LocalDate): Spent {
        val key = date.toString()
        return p.time.values.fold(Spent()) { sum, days -> days[key]?.let { sum + it } ?: sum }
    }

    fun total(p: Progress): Spent = p.time.values.flatMap { it.values }.fold(Spent(), Spent::plus)

    /** Последние [count] дней, сегодняшний — последним. */
    fun days(p: Progress, today: LocalDate, count: Int): List<Pair<LocalDate, Spent>> =
        (count - 1 downTo 0).map { back -> today.minusDays(back.toLong()).let { it to day(p, it) } }

    /** Дней подряд. Сегодняшний день ещё не закончен, поэтому пропуск сегодня серию не обрывает. */
    fun streak(p: Progress, today: LocalDate): Int {
        var date = if (day(p, today).total >= STREAK_SECONDS) today else today.minusDays(1)
        var n = 0
        while (day(p, date).total >= STREAK_SECONDS) {
            n++
            date = date.minusDays(1)
        }
        return n
    }

    fun readPages(p: Progress, toc: Toc) = toc.all.count { p.isRead(it.id) }
    fun solved(p: Progress, practice: Practice) = practice.tasks.count { p.isDone(it.id) }

    /** Доля пройденного в главе: прочитанные страницы и решённые задания вместе. */
    fun chapter(p: Progress, chapter: Page, practice: Practice): Float {
        val pages = listOf(chapter) + chapter.pages
        val tasks = pages.flatMap { practice.tasksOf(it.id) }
        val done = pages.count { p.isRead(it.id) } + tasks.count { p.isDone(it.id) }
        return done.toFloat() / (pages.size + tasks.size)
    }

    /** Первая непрочитанная страница после последней открытой — или сама открытая, если её не дочитали. */
    fun continueReading(p: Progress, toc: Toc): Page {
        val last = p.last?.v?.let(toc::page)
        if (last != null && !p.isRead(last.id)) return last
        val from = last?.let { toc.all.indexOf(it) } ?: 0
        return (toc.all.drop(from) + toc.all.take(from)).firstOrNull { !p.isRead(it.id) } ?: toc.all.first()
    }

    /** Нерешённое задание, ближайшее к месту чтения: сначала начатые, потом из прочитанных разделов, потом любые. */
    fun nextTask(p: Progress, practice: Practice): Task? {
        val open = practice.tasks.filter { !p.isDone(it.id) }
        return open.filter { p.triesOf(it.id) > 0 }.maxByOrNull { p.code[it.id]?.at ?: 0 }
            ?: open.firstOrNull { p.isRead(it.page) }
            ?: open.firstOrNull()
    }
}
