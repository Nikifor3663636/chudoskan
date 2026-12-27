package app.ruststeps.ui.today

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.ruststeps.App
import app.ruststeps.LocalApp
import app.ruststeps.core.Lang
import app.ruststeps.core.Stats
import app.ruststeps.progress
import app.ruststeps.ui.Route
import app.ruststeps.ui.Tab
import app.ruststeps.ui.book.Library
import app.ruststeps.ui.book.placeOf
import app.ruststeps.ui.clock
import app.ruststeps.ui.kit.Btn
import app.ruststeps.ui.kit.Fill
import app.ruststeps.ui.kit.Gap
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Meter
import app.ruststeps.ui.kit.Ring
import app.ruststeps.ui.kit.Screen
import app.ruststeps.ui.kit.cardShape
import app.ruststeps.ui.kit.tap
import app.ruststeps.ui.plural
import app.ruststeps.ui.practice.LevelDots
import app.ruststeps.ui.practice.levelName
import app.ruststeps.ui.today
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

internal val RU: Locale = Locale.forLanguageTag("ru")

@Composable
fun TodayScreen() {
    val app = LocalApp.current
    val date = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", RU)).replaceFirstChar(Char::uppercase)
    Screen("Сегодня", plain = true, state = rememberLazyListState(), eyebrow = date, width = 900.dp, gap = 14.dp) {
        item("all") {
            BoxWithConstraints {
                val gap = 14.dp
                if (maxWidth > 700.dp) Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(gap)) {
                        ContinueCard(app, Modifier.weight(1.45f).fillMaxHeight())
                        GoalCard(app, Modifier.weight(1f).fillMaxHeight())
                    }
                    Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(gap)) {
                        NextTaskCard(app, Modifier.weight(1.45f).fillMaxHeight())
                        StreakCard(app, Modifier.weight(1f).fillMaxHeight())
                    }
                    FocusCard(app)
                    app.device.ConnectionCard(app)
                } else Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    ContinueCard(app, Modifier)
                    Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(gap)) {
                        GoalCard(app, Modifier.weight(1f).fillMaxHeight())
                        StreakCard(app, Modifier.weight(1f).fillMaxHeight())
                    }
                    NextTaskCard(app, Modifier)
                    FocusCard(app)
                    app.device.ConnectionCard(app)
                }
            }
        }
    }
}

@Composable
private fun ContinueCard(app: App, modifier: Modifier) {
    val t = Look.type
    val progress by app.progress()
    val settings by app.settings.state.collectAsState()
    val page = Stats.continueReading(progress, app.toc)
    val lang = Library.langOf(page, settings.lang)
    val read = Stats.readPages(progress, app.toc)
    val started = progress.last != null
    val white = Color.White
    Column(
        modifier.fillMaxWidth().tap(about = "Читать: ${page.title(lang)}") { app.nav.open(Route.Read(page.id), Tab.BOOK) }
            .clip(cardShape()).background(Brush.linearGradient(listOf(Color(0xFFDF5F27), Color(0xFFA9330B)))).padding(20.dp),
    ) {
        Label(if (started) "ПРОДОЛЖИТЬ ЧТЕНИЕ" else "НАЧАТЬ С НАЧАЛА", t.caption.copy(fontWeight = FontWeight.Bold), color = white.copy(alpha = 0.85f))
        Gap(8.dp)
        Label(page.title(lang), t.title2, color = white, maxLines = 3)
        Label("${app.placeOf(page)} · около ${page.minutes(lang)} мин", t.subhead, Modifier.padding(top = 4.dp), white.copy(alpha = 0.88f))
        Box(Modifier.weight(1f, false).heightIn(min = 18.dp))
        Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                val all = app.toc.all.size
                Box {
                    Box(Modifier.fillMaxWidth().height(6.dp).background(white.copy(alpha = 0.28f), CircleShape))
                    if (read > 0) Box(Modifier.fillMaxWidth((read.toFloat() / all).coerceAtLeast(0.03f)).height(6.dp).background(white, CircleShape))
                }
                Label("Прочитано $read из $all страниц", t.footnote, color = white.copy(alpha = 0.88f))
            }
            Box(Modifier.size(46.dp).background(white, CircleShape), Alignment.Center) { Icon(Icons.BookFill, 21.dp, Color(0xFFC2440F)) }
        }
    }
}

@Composable
private fun Tile(title: String, modifier: Modifier, trailing: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().clip(cardShape()).background(Look.colors.card).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(title, Look.type.subhead.copy(fontWeight = FontWeight.SemiBold), Modifier.weight(1f), Look.colors.secondary, 1)
            trailing()
        }
        Gap(12.dp)
        content()
    }
}

@Composable
private fun GoalCard(app: App, modifier: Modifier) {
    val c = Look.colors
    val t = Look.type
    val progress by app.progress()
    val today by app.today()
    val paused by app.tracker.paused.collectAsState()
    val goal = progress.goalMinutes
    val minutes = today.total / 60
    val done = minutes >= goal
    Tile("Время", modifier.tap(about = "Цель на день: $goal минут. Изменить") { app.overlay.sheet("Цель на день") { GoalPicker(app) } }) {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            Ring(minutes.toFloat() / goal, size = 108.dp, stroke = 11.dp, color = if (done) c.green else c.accent) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Label("$minutes", t.title1)
                    Label("из $goal мин", t.caption, color = c.secondary)
                }
            }
            Label(if (paused) "Счёт на паузе" else if (done) "Цель выполнена" else "Осталось ${goal - minutes} мин", t.footnote, color = if (done) c.green else c.secondary, maxLines = 1)
        }
    }
}

@Composable
fun GoalPicker(app: App) {
    val c = Look.colors
    val progress by app.progress()
    val goal = progress.goalMinutes
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) {
        Label("Сколько минут в день заниматься. Цель общая для телефона и ПК.", Look.type.subhead, color = c.secondary)
        Row(horizontalArrangement = Arrangement.spacedBy(26.dp), verticalAlignment = Alignment.CenterVertically) {
            @Composable
            fun step(sign: String, by: Int, about: String) = Box(
                Modifier.tap(goal + by in 5..240, about) { app.store.setGoal(goal + by) }.size(54.dp).background(c.fill, CircleShape), Alignment.Center,
            ) { Label(sign, Look.type.title1) }
            step("−", -5, "Меньше")
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Label("$goal", Look.type.large.copy(fontSize = Look.type.large.fontSize * 1.5f, lineHeight = Look.type.large.lineHeight * 1.4f))
                Label("минут в день", Look.type.footnote, color = c.secondary)
            }
            step("+", 5, "Больше")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (m in listOf(15, 30, 45, 60)) Btn("$m", { app.store.setGoal(m) }, kind = if (m == goal) Fill.TINTED else Fill.GRAY, small = true)
        }
    }
}

@Composable
private fun StreakCard(app: App, modifier: Modifier) {
    val c = Look.colors
    val t = Look.type
    val progress by app.progress()
    val now = LocalDate.now()
    val streak = Stats.streak(progress, now)
    Tile("Серия", modifier) {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Flame, 40.dp, if (streak > 0) c.orange.let { if (c.dark) it else Color(0xFFFF8A00) } else c.tertiary)
                Column {
                    Label("$streak", t.title1)
                    Label(plural(streak, "день", "дня", "дней").substringAfter(' ') + " подряд", t.caption, color = c.secondary)
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Stats.days(progress, now, 7).forEach { (day, spent) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val on = spent.total >= Stats.STREAK_SECONDS
                        Box(Modifier.size(15.dp).background(if (on) Color(0xFFFF8A00) else c.fill, CircleShape), Alignment.Center) { if (on) Icon(Icons.Check, 8.dp, Color.White) }
                        Label(day.dayOfWeek.getDisplayName(TextStyle.SHORT, RU).take(2), t.tab.copy(fontWeight = if (day == now) FontWeight.Bold else FontWeight.Normal), color = c.secondary)
                    }
                }
            }
            Label("Засчитывается день от 5 минут", t.caption, color = c.secondary)
        }
    }
}

@Composable
private fun NextTaskCard(app: App, modifier: Modifier) {
    val c = Look.colors
    val t = Look.type
    val progress by app.progress()
    val task = Stats.nextTask(progress, app.practice)
    Tile("Следующее задание", modifier, { if (task != null) LevelDots(task.level) }) {
        if (task == null) {
            Label("Все задания решены", t.title3)
            Label("Можно вернуться к любимым и решить их иначе.", t.subhead, color = c.secondary)
            return@Tile
        }
        Label(task.title, t.title3, maxLines = 2)
        Label("${app.toc.page(task.page)?.title(Lang.RU).orEmpty()} · ${levelName(task.level).lowercase()}", t.subhead, Modifier.padding(top = 3.dp), c.secondary, 2)
        Gap(16.dp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Btn("Решать", { app.nav.open(Route.Solve(task.id), Tab.PRACTICE) }, kind = Fill.TINTED, small = true, icon = Icons.CodeFill, color = c.practice)
            val solved = Stats.solved(progress, app.practice)
            Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
                Label("Решено $solved из ${app.practice.tasks.size}", t.footnote, color = c.secondary, maxLines = 1)
                Meter(solved.toFloat() / app.practice.tasks.size, height = 5.dp, color = c.practice)
            }
        }
    }
}

@Composable
private fun FocusCard(app: App) {
    val c = Look.colors
    val t = Look.type
    val state by app.focus.state.collectAsState()
    Row(Modifier.fillMaxWidth().clip(cardShape()).background(c.card).padding(18.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        val s = state
        if (s == null) {
            Column(Modifier.weight(1f)) {
                Label("Фокус", t.headline)
                Label("Занимайтесь, пока идёт таймер", t.footnote, color = c.secondary, maxLines = 2)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in listOf(15, 25, 45)) Box(Modifier.tap(about = "Фокус на $m минут") { app.focus.start(m) }.size(46.dp).background(c.tint, CircleShape), Alignment.Center) {
                    Label("$m", t.subhead.copy(fontWeight = FontWeight.Bold), color = c.accent)
                }
            }
        } else {
            Ring(s.passed, size = 52.dp, stroke = 5.dp) { Icon(Icons.Timer, 20.dp, c.accent) }
            Column(Modifier.weight(1f)) {
                Label(clock((s.leftMs / 1000).toInt()), t.title2.copy(fontFeatureSettings = "tnum"))
                Label(if (s.paused) "На паузе" else "Фокус на ${s.minutes} мин", t.footnote, color = c.secondary)
            }
            for ((icon, about, run) in listOf(
                Triple(if (s.paused) Icons.Play else Icons.Pause, if (s.paused) "Продолжить" else "Пауза", app.focus::togglePause),
                Triple(Icons.Close, "Остановить", app.focus::stop),
            )) Box(Modifier.tap(about = about) { run() }.size(44.dp).background(c.fill, CircleShape), Alignment.Center) { Icon(icon, 16.dp) }
        }
    }
}
