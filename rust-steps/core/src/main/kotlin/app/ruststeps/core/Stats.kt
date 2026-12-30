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

    fun solved(p: Progress, practice: Practice) = practice.tasks.count { p.isDone(it.id) }

    fun done(p: Progress, step: Step) = when (step) {
        is Step.Theory -> p.isRead(step.page)
        is Step.Quiz -> p.quiz[step.question.id]?.v == true
        is Step.Code -> p.isDone(step.task.id)
    }

    fun isComplete(p: Progress, page: Page, practice: Practice) = practice.steps(page.id).all { done(p, it) }

    /** Доля пройденных шагов в темах [pages]. */
    fun share(p: Progress, pages: List<Page>, practice: Practice): Float {
        val steps = pages.flatMap { practice.steps(it.id) }
        return if (steps.isEmpty()) 0f else steps.count { done(p, it) }.toFloat() / steps.size
    }

    /** Сколько минут займут непройденные шаги: чтение — по числу слов, вопрос — минута, задание — по сложности. */
    fun minutesLeft(p: Progress, pages: List<Page>, practice: Practice, lang: Lang): Int = pages.sumOf { page ->
        practice.steps(page.id).filterNot { done(p, it) }.sumOf { minutes(it, page, lang) }
    }

    fun minutes(step: Step, page: Page, lang: Lang): Int = when (step) {
        is Step.Theory -> page.minutes(lang)
        is Step.Quiz -> 1
        is Step.Code -> step.task.level * 5
    }

    /** С какого шага продолжить тему. Пройденная открывается с теории. */
    fun nextStep(p: Progress, page: Page, practice: Practice): Step = practice.steps(page.id).let { all -> all.firstOrNull { !done(p, it) } ?: all.first() }

    /** Тема, на которой остановились, а если она пройдена — ближайшая непройденная дальше по книге. */
    fun nextTopic(p: Progress, toc: Toc, practice: Practice): Page {
        val from = p.last?.v?.let(toc::page)?.let(toc.all::indexOf) ?: 0
        return (toc.all.drop(from) + toc.all.take(from)).firstOrNull { !isComplete(p, it, practice) } ?: toc.all.first()
    }

    /** Нерешённое задание, ближайшее к месту чтения: сначала начатые, потом из прочитанных разделов, потом любые. */
    fun nextTask(p: Progress, practice: Practice): Task? {
        val open = practice.tasks.filter { !p.isDone(it.id) }
        return open.filter { p.triesOf(it.id) > 0 }.maxByOrNull { p.code[it.id]?.at ?: 0 }
            ?: open.firstOrNull { p.isRead(it.page) }
            ?: open.firstOrNull()
    }
}
