package app.ruststeps.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.ruststeps.App
import app.ruststeps.LocalApp
import app.ruststeps.core.Spent
import app.ruststeps.core.Stats
import app.ruststeps.progress
import app.ruststeps.ui.kit.Chip
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Ring
import java.time.LocalDate
import kotlin.math.roundToInt

/** «12 мин», «1 ч 05 мин», «2 ч». */
fun duration(seconds: Int): String {
    val m = seconds / 60
    return when {
        m < 60 -> "$m мин"
        m % 60 == 0 -> "${m / 60} ч"
        else -> "${m / 60} ч ${(m % 60).toString().padStart(2, '0')} мин"
    }
}

/** «12:05», «1:02:05». */
fun clock(seconds: Int): String {
    val s = (seconds % 60).toString().padStart(2, '0')
    val m = seconds / 60
    return if (m < 60) "$m:$s" else "${m / 60}:${(m % 60).toString().padStart(2, '0')}:$s"
}

/** 1 день, 2 дня, 5 дней. */
fun plural(n: Int, one: String, few: String, many: String): String {
    val word = when {
        n % 100 in 11..14 -> many
        n % 10 == 1 -> one
        n % 10 in 2..4 -> few
        else -> many
    }
    return "$n $word"
}

/** Время за сегодня вместе с ещё не записанными секундами. */
@Composable
fun App.today(): State<Spent> {
    val progress = progress()
    val pending = tracker.pending.collectAsState()
    return remember { derivedStateOf { Stats.day(progress.value, LocalDate.now()) + pending.value } }
}

/** Счётчик времени за сегодня. На учебном экране нажатие ставит его на паузу, на остальных открывает «Прогресс». */
@Composable
fun TimeChip(modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val c = Look.colors
    val today by app.today()
    val paused by app.tracker.paused.collectAsState()
    val running by app.tracker.running.collectAsState()
    val study = app.nav.top?.route.let { it is Route.Read || it is Route.Ask || it is Route.Solve }
    val about = if (!study) "Время за сегодня" else if (paused) "Продолжить счёт времени" else "Поставить счёт времени на паузу"
    val tone = if (study && running) c.blue else c.gray
    Chip(clock(today.total), tone, about, { if (study) app.tracker.togglePause() else app.nav.select(Tab.PROGRESS) }, modifier) {
        Icon(if (!study) Icons.Clock else if (paused) Icons.Play else Icons.Pause, if (study) 13.dp else 17.dp, tone.solid)
    }
}

/** Дни подряд: огонёк горит, когда сегодняшний день уже засчитан. */
@Composable
fun StreakChip(modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val c = Look.colors
    val progress by app.progress()
    val now = LocalDate.now()
    val streak = Stats.streak(progress, now)
    val tone = if (Stats.day(progress, now).total >= Stats.STREAK_SECONDS) c.orange else c.gray
    Chip("$streak", tone, "Дней подряд: $streak", { app.nav.select(Tab.PROGRESS) }, modifier) { Icon(Icons.Flame, 17.dp, tone.solid) }
}

/** Сколько пройдено от всей книги. */
@Composable
fun CourseChip(modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val progress by app.progress()
    val share = Stats.share(progress, app.toc.all, app.practice)
    Chip("${percent(share)}%", Look.colors.blue, "Пройдено ${percent(share)}% курса", { app.nav.select(Tab.PROGRESS) }, modifier) { Ring(share) }
}

/** Проценты без обмана: 100 — только когда пройдено всё, 0 — только когда ничего. */
fun percent(share: Float) = when {
    share <= 0f -> 0
    share >= 1f -> 100
    else -> (share * 100).roundToInt().coerceIn(1, 99)
}
