package app.ruststeps.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.ruststeps.App
import app.ruststeps.LocalApp
import app.ruststeps.core.Spent
import app.ruststeps.core.Stats
import app.ruststeps.progress
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.glass
import app.ruststeps.ui.kit.tap
import java.time.LocalDate

/** «12 мин», «1 ч 05 мин». */
fun duration(seconds: Int): String {
    val m = seconds / 60
    return if (m < 60) "$m мин" else "${m / 60} ч ${(m % 60).toString().padStart(2, '0')} мин"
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

/** Счётчик времени внизу экрана чтения и задания; нажатие ставит на паузу. */
@Composable
fun TimerPill(modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val c = Look.colors
    val today by app.today()
    val paused by app.tracker.paused.collectAsState()
    val running by app.tracker.running.collectAsState()
    Row(
        modifier.navigationBarsPadding().padding(bottom = 10.dp)
            .tap(about = if (paused) "Продолжить счёт времени" else "Поставить счёт времени на паузу") { app.tracker.togglePause() }
            .height(40.dp).glass(CircleShape).padding(start = 8.dp, end = 16.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(26.dp).background(if (paused) c.fill else c.tint, CircleShape), Alignment.Center) {
            Icon(if (paused) Icons.Play else Icons.Pause, 12.dp, if (paused) c.secondary else c.accent)
        }
        Label(clock(today.total), Look.type.subhead.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"), color = if (running) c.label else c.secondary)
        Label(if (paused) "пауза" else "сегодня", Look.type.footnote, color = c.secondary)
    }
}
