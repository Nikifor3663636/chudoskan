package app.ruststeps.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.ruststeps.App
import app.ruststeps.LocalApp
import app.ruststeps.core.Stats
import app.ruststeps.progress
import app.ruststeps.ui.CourseChip
import app.ruststeps.ui.Route
import app.ruststeps.ui.StreakChip
import app.ruststeps.ui.Tab
import app.ruststeps.ui.book.Library
import app.ruststeps.ui.clock
import app.ruststeps.ui.duration
import app.ruststeps.ui.kit.Btn
import app.ruststeps.ui.kit.Card
import app.ruststeps.ui.kit.Corner
import app.ruststeps.ui.kit.Fact
import app.ruststeps.ui.kit.Fill
import app.ruststeps.ui.kit.Gap
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.IconBtn
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Line
import app.ruststeps.ui.kit.LocalWide
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Meter
import app.ruststeps.ui.kit.Push
import app.ruststeps.ui.kit.Screen
import app.ruststeps.ui.kit.buttonWidth
import app.ruststeps.ui.openTopic
import app.ruststeps.ui.plural
import app.ruststeps.ui.practice.LevelBadge
import app.ruststeps.ui.today
import app.ruststeps.ui.topic.name
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

internal val RU: Locale = Locale.forLanguageTag("ru")

@Composable
fun HomeScreen() {
    val app = LocalApp.current
    val wide = LocalWide.current
    Screen(Tab.HOME.title, width = 1040.dp, gap = 12.dp, actions = {
        if (!wide) {
            CourseChip()
            Gap(4.dp)
            StreakChip()
            IconBtn(Icons.Search, "Поиск по книге", { app.nav.open(Route.Search, Tab.PLAN) })
        }
    }) {
        if (wide) item("all") {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(16.dp)) {
                    ContinueCard(app)
                    NextTaskCard(app)
                }
                Column(Modifier.width(380.dp), Arrangement.spacedBy(16.dp)) {
                    StreakCard(app)
                    TimeCard(app)
                    app.device.ConnectionCard(app)
                }
            }
        } else {
            item("continue") { ContinueCard(app) }
            item("streak") { StreakCard(app) }
            item("time") { TimeCard(app) }
            item("task") { NextTaskCard(app) }
            item("link") { app.device.ConnectionCard(app) }
        }
    }
}

/** Тема, на которой остановились. */
@Composable
private fun ContinueCard(app: App) {
    val c = Look.colors
    val t = Look.type
    val progress by app.progress()
    val settings by app.settings.state.collectAsState()
    val page = Stats.nextTopic(progress, app.toc, app.practice)
    val lang = Library.langOf(page, settings.lang)
    val chapter = app.toc.chapterOf(page.id)
    val steps = app.practice.steps(page.id)
    val done = steps.count { Stats.done(progress, it) }
    val started = progress.last != null
    Card(border = c.blue.solid) {
        Label(if (started) "Продолжить обучение" else "Начать обучение", t.small, color = c.secondary)
        Label(page.name(lang), t.section, Modifier.padding(top = 4.dp))
        if (chapter != null && chapter != page) Label("Глава ${chapter.name(lang)}".takeIf { chapter.num != null } ?: chapter.title(lang), t.small, Modifier.padding(top = 4.dp), c.secondary)
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(16.dp)) {
            Fact(Icons.Topics, if (done == 0) plural(steps.size, "шаг", "шага", "шагов") else "$done / ${steps.size}")
            Fact(Icons.Clock, duration(Stats.minutesLeft(progress, listOf(page), app.practice, lang) * 60))
        }
        if (done > 0) Meter(done.toFloat() / steps.size, Modifier.padding(top = 12.dp), tone = c.green)
        Btn(if (started) "Продолжить" else "Начать", { app.openTopic(page) }, Modifier.padding(top = 16.dp).buttonWidth(LocalWide.current))
    }
}

/** Серия: шесть прошедших дней и сегодня. */
@Composable
private fun StreakCard(app: App) {
    val c = Look.colors
    val t = Look.type
    val progress by app.progress()
    val now = LocalDate.now()
    val streak = Stats.streak(progress, now)
    Card {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(Icons.Flame, 32.dp, if (streak > 0) c.orange.solid else c.faint)
            Label("$streak", t.title)
            Label(plural(streak, "день", "дня", "дней").substringAfter(' ') + " подряд", t.text, Modifier.weight(1f))
            Label("от ${Stats.STREAK_SECONDS / 60} минут в день", t.caption, color = c.secondary)
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.SpaceBetween) {
            Stats.days(progress, now, 7).forEach { (day, spent) ->
                val on = spent.total >= Stats.STREAK_SECONDS
                val today = day == now
                Column(Modifier.semantics { contentDescription = "${day.dayOfWeek.getDisplayName(TextStyle.FULL, RU)}: ${duration(spent.total)}" }, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(36.dp).background(if (on) c.orange.tint else c.card, Corner).border(if (today) 2.dp else 1.dp, if (today) c.blue.solid else if (on) c.orange.tint else c.border, Corner),
                        Alignment.Center,
                    ) { if (on) Icon(Icons.Flame, 18.dp, c.orange.solid) }
                    Label(day.dayOfWeek.getDisplayName(TextStyle.SHORT, RU), t.caption, color = if (today) c.label else c.secondary)
                }
            }
        }
    }
}

/** Время за сегодня, цель и таймер занятия. */
@Composable
private fun TimeCard(app: App) {
    val c = Look.colors
    val t = Look.type
    val progress by app.progress()
    val today by app.today()
    val focus by app.focus.state.collectAsState()
    val goal = progress.goalMinutes
    val done = today.total >= goal * 60
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("Время за сегодня", t.section, Modifier.weight(1f))
            Btn("Цель", { app.overlay.sheet("Цель на день") { GoalPicker(app) } }, Modifier.offset(x = 12.dp), Fill.GHOST, small = true)
        }
        Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
            Label(duration(today.total), t.title, Modifier.alignByBaseline())
            Label("из $goal мин", t.text, Modifier.alignByBaseline(), c.secondary)
            if (done) Icon(Icons.Check, 18.dp, c.green.solid, Modifier.align(Alignment.CenterVertically), "Цель достигнута")
        }
        Meter(today.total / (goal * 60f), Modifier.padding(top = 12.dp), tone = if (done) c.green else c.blue)
        Line(Modifier.padding(vertical = 16.dp))
        val s = focus
        if (s == null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Label("Таймер занятия", t.text, Modifier.weight(1f))
            for (m in listOf(15, 25, 45)) Btn("$m", { app.focus.start(m) }, Modifier.semantics { contentDescription = "Таймер на $m минут" }, Fill.OUTLINE, small = true)
            Label("мин", t.small, color = c.secondary)
        } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label(clock((s.leftMs / 1000).toInt()), t.heading.copy(fontFeatureSettings = "tnum"))
                Label(if (s.paused) "На паузе" else "Осталось из ${s.minutes} минут", t.small, color = c.secondary)
            }
            IconBtn(if (s.paused) Icons.Play else Icons.Pause, if (s.paused) "Продолжить таймер" else "Поставить таймер на паузу", app.focus::togglePause, glyph = 20.dp)
            IconBtn(Icons.Close, "Остановить таймер", app.focus::stop, glyph = 18.dp)
        }
    }
}

@Composable
fun GoalPicker(app: App) {
    val c = Look.colors
    val t = Look.type
    val progress by app.progress()
    val goal = progress.goalMinutes
    Label("Сколько минут в день заниматься. Цель общая для телефона и ПК.", t.small, color = c.secondary)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        @Composable
        fun step(sign: String, by: Int, about: String) =
            Btn(sign, { app.store.setGoal(goal + by) }, Modifier.semantics { contentDescription = about }, Fill.OUTLINE, enabled = goal + by in 5..240)
        step("−", -5, "Меньше")
        Label("$goal мин", t.title, Modifier.width(120.dp), align = TextAlign.Center)
        step("+", 5, "Больше")
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        for (m in listOf(15, 30, 45, 60)) Btn("$m", { app.store.setGoal(m) }, Modifier.weight(1f), if (m == goal) Fill.SOLID else Fill.OUTLINE, small = true)
    }
}

@Composable
private fun NextTaskCard(app: App) {
    val c = Look.colors
    val t = Look.type
    val progress by app.progress()
    val settings by app.settings.state.collectAsState()
    val task = Stats.nextTask(progress, app.practice) ?: return
    val topic = app.toc.page(task.page)
    Card {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(Icons.Code, 24.dp, c.violet.solid)
            Label("Следующее задание", t.section, Modifier.weight(1f), maxLines = 1)
            LevelBadge(task.level)
        }
        Label(task.title, t.text, Modifier.padding(top = 12.dp))
        if (topic != null) Label("Тема ${topic.name(settings.lang)}", t.small, Modifier.padding(top = 4.dp), c.secondary)
        Line(Modifier.padding(top = 16.dp, bottom = 12.dp))
        Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
            Fact(Icons.Practice, "Решено ${Stats.solved(progress, app.practice)} из ${app.practice.tasks.size}")
            Push()
            Btn("Решать", { app.nav.open(Route.Solve(task.id), Tab.PRACTICE) }, kind = Fill.OUTLINE, small = true)
        }
    }
}
