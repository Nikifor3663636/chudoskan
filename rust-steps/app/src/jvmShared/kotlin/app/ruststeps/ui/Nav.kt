package app.ruststeps.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import app.ruststeps.App
import app.ruststeps.core.Page
import app.ruststeps.core.Stats
import app.ruststeps.core.Step
import app.ruststeps.ui.kit.Icons

/** Раздел. [short] — подпись на телефоне: там пять разделов в ряд. */
enum class Tab(val title: String, val short: String = title) {
    HOME("Главная"), PLAN("Учебный план", "План"), PRACTICE("Практика"), PROGRESS("Прогресс"), SETTINGS("Настройки");

    val icon: ImageVector get() = when (this) {
        HOME -> Icons.Home
        PLAN -> Icons.Plan
        PRACTICE -> Icons.Practice
        PROGRESS -> Icons.Chart
        SETTINGS -> Icons.Gear
    }
}

sealed interface Route {
    /** Теория темы — страница книги; [anchor] или [block] — место на ней. */
    data class Read(val page: String, val anchor: String? = null, val block: Int? = null) : Route
    data class Ask(val question: String) : Route
    data class Solve(val task: String) : Route
    data object Search : Route
    data object Saved : Route
    data object About : Route
}

val Step.route: Route get() = when (this) {
    is Step.Theory -> Route.Read(page)
    is Step.Quiz -> Route.Ask(question.id)
    is Step.Code -> Route.Solve(task.id)
}

/** У каждого раздела своя стопка экранов. */
class Nav {
    class Entry(val route: Route, val id: Int)

    /** Как сменился экран: от этого зависит анимация. */
    enum class Move { NONE, FORWARD, BACK, STEP }

    var tab by mutableStateOf(Tab.HOME)
        private set
    var move by mutableStateOf(Move.NONE)
        private set
    private val stacks = Tab.entries.associateWith { mutableStateListOf<Entry>() }
    private var count = 0

    val stack: List<Entry> get() = stacks.getValue(tab)
    val top: Entry? get() = stack.lastOrNull()
    val canBack get() = stack.isNotEmpty() || tab != Tab.HOME

    fun select(to: Tab) {
        move = Move.NONE
        // Повторное нажатие на раздел возвращает к его началу.
        if (to == tab) stacks.getValue(to).clear()
        tab = to
    }

    fun open(route: Route, on: Tab = tab) {
        move = Move.FORWARD
        if (on != tab) stacks.getValue(on).clear()
        tab = on
        stacks.getValue(on) += Entry(route, ++count)
    }

    /** Заменяет верхний экран: шаги темы не копят стопку, «Назад» сразу ведёт к плану. */
    fun replace(route: Route, step: Boolean = false) {
        move = if (step) Move.STEP else Move.FORWARD
        val s = stacks.getValue(tab)
        if (s.isNotEmpty()) s.removeAt(s.lastIndex)
        s += Entry(route, ++count)
    }

    fun back(): Boolean {
        val s = stacks.getValue(tab)
        if (s.isNotEmpty()) {
            move = Move.BACK
            s.removeAt(s.lastIndex)
            return true
        }
        if (tab == Tab.HOME) return false
        move = Move.NONE
        tab = Tab.HOME
        return true
    }
}

/** Открывает тему там, где остановились: на первом непройденном шаге. */
fun App.openTopic(page: Page) = nav.open(Stats.nextStep(store.value, page, practice).route, Tab.PLAN)
