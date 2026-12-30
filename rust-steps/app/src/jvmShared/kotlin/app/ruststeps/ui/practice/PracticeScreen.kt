package app.ruststeps.ui.practice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.ruststeps.App
import app.ruststeps.LocalApp
import app.ruststeps.core.Progress
import app.ruststeps.core.Stats
import app.ruststeps.core.Task
import app.ruststeps.progress
import app.ruststeps.ui.Route
import app.ruststeps.ui.Tab
import app.ruststeps.ui.kit.Badge
import app.ruststeps.ui.kit.Choice
import app.ruststeps.ui.kit.Empty
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.LocalWide
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Screen
import app.ruststeps.ui.kit.TopicCard
import app.ruststeps.ui.progress.Share
import app.ruststeps.ui.topic.name

fun levelName(level: Int) = when (level) { 1 -> "Лёгкое"; 2 -> "Среднее"; else -> "Сложное" }

@Composable
fun LevelBadge(level: Int) = Badge(levelName(level), when (level) { 1 -> Look.colors.green; 2 -> Look.colors.orange; else -> Look.colors.violet })

private enum class Filter(val title: String) { ALL("Все"), OPEN("Не решены"), DONE("Решены") }

@Composable
fun PracticeScreen() {
    val app = LocalApp.current
    val progress by app.progress()
    val settings by app.settings.state.collectAsState()
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    val wide = LocalWide.current
    val tasks = app.practice.tasks
    val groups = app.toc.chapters.mapNotNull { chapter ->
        val pages = (listOf(chapter) + chapter.pages).map { it.id }.toSet()
        val every = tasks.filter { it.page in pages }
        val shown = every.filter { filter == Filter.ALL || progress.isDone(it.id) == (filter == Filter.DONE) }
        if (shown.isEmpty()) null else Triple(chapter, shown, every)
    }
    Screen(Tab.PRACTICE.title, width = 1040.dp) {
        item("head") {
            Column(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(16.dp)) {
                Share(Stats.solved(progress, app.practice), tasks.size, "Решённые задания")
                Choice(Filter.entries.map { it to it.title }, filter, { filter = it })
            }
        }
        if (groups.isEmpty()) item("empty") {
            if (filter == Filter.DONE) Empty("Решённых заданий нет", "Код можно проверить здесь или в RustRover.") else Empty("Нерешённых заданий нет", "Решены все ${tasks.size}.")
        }
        for ((chapter, shown, every) in groups) {
            item(chapter.id) {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp), Arrangement.spacedBy(12.dp), Alignment.Bottom) {
                    Label(chapter.name(settings.lang), Look.type.section, Modifier.weight(1f).semantics { heading() })
                    Label("${every.count { progress.isDone(it.id) }} / ${every.size}", Look.type.small, color = Look.colors.secondary)
                }
            }
            items(shown.chunked(if (wide) 2 else 1), { it.first().id }) { row ->
                Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
                    row.forEach { TaskCard(app, it, progress, Modifier.weight(1f).fillMaxHeight()) }
                    if (wide && row.size == 1) Label("", modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TaskCard(app: App, task: Task, progress: Progress, modifier: Modifier) {
    val settings by app.settings.state.collectAsState()
    val done = progress.isDone(task.id)
    val started = !done && (progress.triesOf(task.id) > 0 || (progress.code[task.id]?.v ?: task.start) != task.start)
    TopicCard(task.title, if (done) 1f else 0f, modifier, badges = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            LevelBadge(task.level)
            if (started) Badge("Начато", Look.colors.blue)
            app.toc.page(task.page)?.let { Label(it.name(settings.lang), Look.type.caption, Modifier.weight(1f, false), Look.colors.tertiary, 1) }
        }
    }) { app.nav.open(Route.Solve(task.id)) }
}
