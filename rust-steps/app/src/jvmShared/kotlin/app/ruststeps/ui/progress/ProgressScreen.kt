package app.ruststeps.ui.progress

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.ruststeps.App
import app.ruststeps.LocalApp
import app.ruststeps.core.Stats
import app.ruststeps.progress
import app.ruststeps.ui.Tab
import app.ruststeps.ui.duration
import app.ruststeps.ui.kit.Card
import app.ruststeps.ui.kit.Choice
import app.ruststeps.ui.kit.Gap
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.IconBtn
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Line
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Meter
import app.ruststeps.ui.kit.Screen
import app.ruststeps.ui.kit.card
import app.ruststeps.ui.kit.tap
import app.ruststeps.ui.openTopic
import app.ruststeps.ui.percent
import app.ruststeps.ui.plan.sections
import app.ruststeps.ui.plural
import app.ruststeps.ui.today
import java.time.LocalDate

@Composable
fun ProgressScreen() {
    val app = LocalApp.current
    Screen(Tab.PROGRESS.title, width = 860.dp, gap = 40.dp) {
        item("course") { Course(app) }
        item("time") { Time(app) }
        item("chapters") { Chapters(app) }
    }
}

/** Часть экрана: значок в кружке, название и карточки под ним. */
@Composable
private fun Block(icon: ImageVector, title: String, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).border(1.dp, Look.colors.outline, CircleShape), Alignment.Center) { Icon(icon, 18.dp) }
        Label(title, Look.type.section, Modifier.weight(1f).semantics { heading() })
    }
    content()
}

/** «12 / 92 • 13%», полоса и что именно посчитано. */
@Composable
fun Share(done: Int, all: Int, about: String, modifier: Modifier = Modifier) {
    val c = Look.colors
    val t = Look.type
    val share = done.toFloat() / all
    Card(modifier) {
        Label(buildAnnotatedString {
            append("$done / $all")
            withStyle(SpanStyle(color = c.tertiary)) { append(" • ${percent(share)}%") }
        }, t.section)
        Meter(share, Modifier.padding(vertical = 12.dp), tone = if (done == all) c.green else c.blue)
        Label(about, t.small, color = c.secondary)
    }
}

@Composable
private fun Figure(value: String, about: String, modifier: Modifier) = Card(modifier) {
    Label(value, Look.type.section)
    Label(about, Look.type.small, Modifier.padding(top = 4.dp), Look.colors.secondary)
}

@Composable
private fun Pair(content: @Composable (Modifier) -> Unit) = Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) { content(Modifier.weight(1f).fillMaxHeight()) }

@Composable
private fun Course(app: App) = Block(Icons.Topics, "Курс") {
    val progress by app.progress()
    val settings by app.settings.state.collectAsState()
    val pages = app.toc.all
    Share(pages.count { Stats.isComplete(progress, it, app.practice) }, pages.size, "Пройденные темы")
    Pair { m ->
        Share(Stats.solved(progress, app.practice), app.practice.tasks.size, "Решённые задания", m)
        Share(app.practice.quiz.count { progress.quiz[it.id]?.v == true }, app.practice.quiz.size, "Верные ответы", m)
    }
    Figure("≈ " + duration(Stats.minutesLeft(progress, pages, app.practice, settings.lang) * 60), "Осталось до конца курса", Modifier)
}

@Composable
private fun Time(app: App) = Block(Icons.Clock, "Время") {
    val progress by app.progress()
    val today by app.today()
    val pending by app.tracker.pending.collectAsState()
    var span by rememberSaveable { mutableIntStateOf(7) }
    var table by rememberSaveable { mutableStateOf(false) }
    val now = LocalDate.now()
    val days = Stats.days(progress, now, span).let { it.dropLast(1) + (it.last().first to today) }
    val total = days.sumOf { it.second.total }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label(duration(total), Look.type.title)
                Label("В среднем ${duration(total / span)} в день", Look.type.small, color = Look.colors.secondary)
            }
            IconBtn(if (table) Icons.Chart else Icons.List, if (table) "Показать диаграммой" else "Показать таблицей", { table = !table })
        }
        Gap(16.dp)
        Choice(listOf(7 to "Неделя", 30 to "Месяц"), span, { span = it })
        Gap(20.dp)
        if (table) TimeTable(days) else TimeChart(days, progress.goalMinutes)
    }
    Pair { m ->
        Figure(duration(Stats.total(progress).total + pending.total), "За всё время", m)
        Figure(plural(Stats.streak(progress, now), "день", "дня", "дней"), "Подряд без пропусков", m)
    }
}

@Composable
private fun Chapters(app: App) = Block(Icons.Plan, "Главы") {
    val c = Look.colors
    val progress by app.progress()
    val settings by app.settings.state.collectAsState()
    val sections = remember(app) { app.sections }
    Column(Modifier.card()) {
        sections.forEachIndexed { i, section ->
            val value = Stats.share(progress, section.pages, app.practice)
            val next = section.pages.firstOrNull { !Stats.isComplete(progress, it, app.practice) } ?: section.pages.first()
            Column(Modifier.tap(shape = RectangleShape) { app.openTopic(next) }.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Label(section.title(settings.lang), modifier = Modifier.weight(1f))
                    Label("${percent(value)}%", Look.type.small.copy(fontFeatureSettings = "tnum"), color = if (value >= 1f) c.green.ink else c.secondary)
                }
                Meter(value, tone = if (value >= 1f) c.green else c.blue)
            }
            if (i < sections.lastIndex) Line()
        }
    }
}
