package app.ruststeps.ui.practice

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.ruststeps.LocalApp
import app.ruststeps.core.Progress
import app.ruststeps.core.Stats
import app.ruststeps.core.Task
import app.ruststeps.progress
import app.ruststeps.ui.Route
import app.ruststeps.ui.kit.Cell
import app.ruststeps.ui.kit.Empty
import app.ruststeps.ui.kit.Group
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Meter
import app.ruststeps.ui.kit.Ring
import app.ruststeps.ui.kit.Screen
import app.ruststeps.ui.kit.Segments

fun levelName(level: Int) = when (level) { 1 -> "Лёгкое"; 2 -> "Среднее"; else -> "Сложное" }

/** Состояние задания: решено, начато или ещё нет. */
@Composable
fun TaskMark(p: Progress, task: Task) {
    val c = Look.colors
    Box(Modifier.size(24.dp), Alignment.Center) {
        when {
            p.isDone(task.id) -> Icon(Icons.CheckCircle, 23.dp, c.green, about = "Решено")
            p.triesOf(task.id) > 0 || (p.code[task.id]?.v ?: task.start) != task.start -> Ring(0.5f, size = 20.dp, stroke = 2.5.dp, color = c.orange)
            else -> Icon(Icons.Circle, 22.dp, c.tertiary)
        }
    }
}

@Composable
fun LevelDots(level: Int) = Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
    val c = Look.colors
    repeat(3) { Box(Modifier.size(5.dp).background(if (it < level) c.secondary else c.tertiary, CircleShape)) }
}

private enum class Filter(val title: String) { ALL("Все"), OPEN("Не решены"), DONE("Решены") }

@Composable
fun PracticeScreen(open: (Route) -> Unit) {
    val app = LocalApp.current
    val c = Look.colors
    val progress by app.progress()
    val settings by app.settings.state.collectAsState()
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    val solved = Stats.solved(progress, app.practice)
    val all = app.practice.tasks.size
    Screen("Практика", plain = true, state = rememberLazyListState()) {
        item("head") {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label("Решено $solved из $all", Look.type.subhead, color = c.secondary)
                    Meter(solved.toFloat() / all, color = if (solved == all) c.green else c.accent)
                }
                Segments(Filter.entries.map { it to it.title }, filter, { filter = it })
            }
        }
        val groups = app.toc.chapters.mapNotNull { chapter ->
            val pages = listOf(chapter) + chapter.pages
            val every = pages.flatMap { app.practice.tasksOf(it.id) }
            val tasks = every.filter { filter == Filter.ALL || progress.isDone(it.id) == (filter == Filter.DONE) }
            if (tasks.isEmpty()) null else Triple(chapter, tasks, every)
        }
        if (groups.isEmpty()) item("empty") {
            if (filter == Filter.DONE) Empty(Icons.Practice, "Решённых пока нет", "Начните с любого задания: код проверится прямо здесь или в RustRover.")
            else Empty(Icons.Trophy, "Всё решено", "Все $all заданий позади. Отличная работа!")
        }
        items(groups, { it.first.id }) { (chapter, tasks, every) ->
            Group(
                "${chapter.num?.let { "$it. " }.orEmpty()}${chapter.title(settings.lang)}",
                trailing = { Label("${every.count { progress.isDone(it.id) }}/${every.size}", Look.type.subhead.copy(fontWeight = FontWeight.SemiBold), color = c.secondary) },
            ) {
                tasks.forEachIndexed { i, task ->
                    Cell(
                        task.title, leading = { TaskMark(progress, task) }, trailing = { LevelDots(task.level) }, chevron = true, line = i < tasks.lastIndex,
                        subtitle = app.toc.page(task.page)?.takeIf { it != chapter }?.let { listOfNotNull(it.num, it.title(settings.lang)).joinToString(" ") },
                    ) { open(Route.Solve(task.id)) }
                }
            }
        }
        item("own") { Label("Задания составлены для этого приложения по разделам книги. Каждое проверяется настоящими тестами.", Look.type.footnote, Modifier.fillMaxWidth().padding(horizontal = 16.dp), c.secondary) }
    }
}
