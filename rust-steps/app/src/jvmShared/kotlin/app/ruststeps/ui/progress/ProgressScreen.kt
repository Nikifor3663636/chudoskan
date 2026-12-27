package app.ruststeps.ui.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.ruststeps.LocalApp
import app.ruststeps.core.Stats
import app.ruststeps.progress
import app.ruststeps.ui.Route
import app.ruststeps.ui.Tab
import app.ruststeps.ui.duration
import app.ruststeps.ui.kit.Btn
import app.ruststeps.ui.kit.Card
import app.ruststeps.ui.kit.Fill
import app.ruststeps.ui.kit.Gap
import app.ruststeps.ui.kit.Group
import app.ruststeps.ui.kit.Hairline
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Meter
import app.ruststeps.ui.kit.Screen
import app.ruststeps.ui.kit.Segments
import app.ruststeps.ui.kit.cardShape
import app.ruststeps.ui.kit.rowTap
import app.ruststeps.ui.today
import java.time.LocalDate

@Composable
fun ProgressScreen() {
    val app = LocalApp.current
    val c = Look.colors
    val t = Look.type
    val progress by app.progress()
    val settings by app.settings.state.collectAsState()
    val today by app.today()
    var span by rememberSaveable { mutableIntStateOf(7) }
    var table by rememberSaveable { mutableStateOf(false) }
    Screen("Прогресс", plain = true, state = rememberLazyListState(), width = 820.dp, gap = 16.dp) {
        item("chart") {
            val days = Stats.days(progress, LocalDate.now(), span).let { it.dropLast(1) + (it.last().first to today) }
            val total = days.sumOf { it.second.total }
            Card {
                Segments(listOf(7 to "Неделя", 30 to "Месяц"), span, { span = it })
                Gap(16.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Label(duration(total), t.title1)
                        Label("В среднем ${duration(total / span)} в день", t.footnote, color = c.secondary)
                    }
                    Btn(if (table) "Диаграмма" else "Таблица", { table = !table }, kind = Fill.GRAY, small = true, icon = if (table) Icons.Chart else Icons.List)
                }
                Gap(18.dp)
                if (table) TimeTable(days) else TimeChart(days, progress.goalMinutes)
            }
        }
        item("tiles") {
            val right = progress.quiz.values.count { it.v }
            val all = Stats.total(progress).total + app.tracker.pending.collectAsState().value.total
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Stat(Icons.Timer, c.accent, duration(all), "за всё время", Modifier.weight(1f))
                    Stat(Icons.Flame, Color(0xFFFF8A00), "${Stats.streak(progress, LocalDate.now())}", "дней подряд", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Stat(Icons.CodeFill, c.practice, "${Stats.solved(progress, app.practice)}", "из ${app.practice.tasks.size} заданий", Modifier.weight(1f))
                    Stat(Icons.Question, c.ide, "$right", "из ${app.practice.quiz.size} вопросов", Modifier.weight(1f))
                }
            }
        }
        item("chapters") {
            val chapters = app.toc.chapters
            Group("Главы", footer = "Считаются прочитанные разделы и решённые задания.") {
                chapters.forEachIndexed { i, chapter ->
                    val value = Stats.chapter(progress, chapter, app.practice)
                    Box(Modifier.rowTap { app.nav.open(Route.Read(chapter.id), Tab.BOOK) }) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp), Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Label(listOfNotNull(chapter.num?.let { "$it." }, chapter.title(settings.lang)).joinToString(" "), t.subhead, Modifier.weight(1f))
                                Label("${(value * 100).toInt()} %", t.subhead.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"), color = if (value >= 1f) c.green else c.secondary)
                            }
                            Meter(value, height = 5.dp, color = if (value >= 1f) c.green else c.accent)
                        }
                        if (i < chapters.lastIndex) Hairline(Modifier.align(Alignment.BottomCenter), 16.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(icon: ImageVector, color: Color, value: String, about: String, modifier: Modifier) = Row(
    modifier.clip(cardShape()).background(Look.colors.card).padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Icon(icon, 26.dp, color)
    Column(Modifier.weight(1f)) {
        Label(value, Look.type.title3, maxLines = 1)
        Label(about, Look.type.caption, color = Look.colors.secondary, maxLines = 1)
    }
}
