package app.ruststeps.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import app.ruststeps.ui.kit.Icons

enum class Tab(val title: String) {
    TODAY("Сегодня"), BOOK("Книга"), PRACTICE("Практика"), PROGRESS("Прогресс"), SETTINGS("Настройки");

    fun icon(on: Boolean): ImageVector = when (this) {
        TODAY -> if (on) Icons.TodayFill else Icons.Today
        BOOK -> if (on) Icons.BookFill else Icons.Book
        PRACTICE -> if (on) Icons.CodeFill else Icons.Code
        PROGRESS -> if (on) Icons.ChartFill else Icons.Chart
        SETTINGS -> if (on) Icons.GearFill else Icons.Gear
    }
}

sealed interface Route {
    /** Страница книги; [anchor] или [block] — место на ней. */
    data class Read(val page: String, val anchor: String? = null, val block: Int? = null) : Route
    data class Solve(val task: String) : Route
    data object Saved : Route
    data object About : Route
}

/** У каждой вкладки своя стопка экранов, как в iOS. */
class Nav {
    class Entry(val route: Route, val id: Int)

    var tab by mutableStateOf(Tab.TODAY)
        private set

    /** Куда едет анимация: вперёд, назад или без неё (смена вкладки). */
    var direction by mutableStateOf(0)
        private set
    private val stacks = Tab.entries.associateWith { mutableStateListOf<Entry>() }
    private var count = 0

    val stack: List<Entry> get() = stacks.getValue(tab)
    val top: Entry? get() = stack.lastOrNull()
    val canBack get() = stack.isNotEmpty() || tab != Tab.TODAY

    fun select(to: Tab) {
        direction = 0
        // Повторное нажатие на вкладку возвращает к её началу.
        if (to == tab) stacks.getValue(to).clear()
        tab = to
    }

    fun open(route: Route, on: Tab = tab) {
        direction = if (on == tab) 1 else 0
        if (on != tab) stacks.getValue(on).clear()
        tab = on
        stacks.getValue(on) += Entry(route, ++count)
    }

    /** Заменяет верхний экран: «Дальше» в книге не должно копить стопку страниц. */
    fun replace(route: Route) {
        direction = 1
        val s = stacks.getValue(tab)
        if (s.isNotEmpty()) s.removeAt(s.lastIndex)
        s += Entry(route, ++count)
    }

    fun back(): Boolean {
        val s = stacks.getValue(tab)
        if (s.isNotEmpty()) {
            direction = -1
            s.removeAt(s.lastIndex)
            return true
        }
        if (tab == Tab.TODAY) return false
        direction = 0
        tab = Tab.TODAY
        return true
    }
}
