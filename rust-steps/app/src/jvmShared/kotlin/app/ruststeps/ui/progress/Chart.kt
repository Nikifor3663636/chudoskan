package app.ruststeps.ui.progress

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.ruststeps.core.Spent
import app.ruststeps.ui.duration
import app.ruststeps.ui.kit.Hairline
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.today.RU
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

private class Series(val name: String, val color: Color, val of: (Spent) -> Int)

@Composable
private fun series() = Look.colors.let { c ->
    remember(c) { listOf(Series("Книга", c.read, Spent::read), Series("Практика", c.practice, Spent::practice), Series("RustRover", c.ide, Spent::ide)) }
}

/** Деления оси: круглые минуты, не больше пяти. */
internal fun axisStep(maxMinutes: Int): Int = listOf(5, 10, 15, 30, 60, 120, 180, 240, 360).first { it * 4 >= maxMinutes || it == 360 }

/** Время по дням: столбцы из трёх частей, пунктиром — цель. Нажмите или наведите, чтобы увидеть цифры дня. */
@Composable
fun TimeChart(days: List<Pair<LocalDate, Spent>>, goal: Int, modifier: Modifier = Modifier) {
    val c = Look.colors
    val t = Look.type
    val parts = series()
    val text = rememberTextMeasurer()
    var picked by remember(days.size) { mutableIntStateOf(-1) }
    val most = maxOf(days.maxOf { it.second.total } / 60, goal)
    val step = axisStep(most)
    val top = ((most + step - 1) / step * step).coerceAtLeast(step)
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(210.dp).semantics {
                contentDescription = "Время занятий по дням. " + days.takeLast(7).joinToString { (d, s) -> "${d.format(DateTimeFormatter.ofPattern("d MMMM", RU))}: ${duration(s.total)}" }
            },
        ) {
            val axis = 34.dp
            val foot = 22.dp
            val slot = (maxWidth - axis) / days.size
            Canvas(
                Modifier.fillMaxSize().pointerInput(days.size) {
                    fun at(x: Float) = (x / ((size.width - axis.toPx()) / days.size)).toInt().takeIf { it in days.indices } ?: -1
                    awaitEachGesture {
                        while (true) {
                            val e = awaitPointerEvent()
                            val x = e.changes.first().position.x
                            when (e.type) {
                                PointerEventType.Exit -> picked = -1
                                PointerEventType.Press, PointerEventType.Move, PointerEventType.Enter -> picked = at(x)
                                else -> {}
                            }
                        }
                    }
                },
            ) {
                val w = size.width - axis.toPx()
                val h = size.height - foot.toPx()
                val hair = 1f
                fun y(minutes: Float) = h - minutes / top * (h - 8.dp.toPx())
                val small = t.caption.copy(color = c.secondary)
                for (m in 0..top step step) {
                    drawLine(c.separator, Offset(0f, y(m.toFloat())), Offset(w, y(m.toFloat())), hair)
                    val label = text.measure("$m", small)
                    drawText(label, topLeft = Offset(w + 8.dp.toPx(), y(m.toFloat()) - label.size.height / 2f))
                }
                val each = w / days.size
                val bar = minOf(each * 0.62f, 24.dp.toPx())
                val gap = 2.dp.toPx()
                days.forEachIndexed { i, (date, spent) ->
                    val x = each * i + (each - bar) / 2
                    if (i == picked) drawRoundRect(c.fill, Offset(each * i, 0f), Size(each, h), CornerRadius(6.dp.toPx()))
                    var base = h
                    val shown = parts.filter { it.of(spent) > 0 }
                    shown.forEachIndexed { n, part ->
                        val full = part.of(spent) / 60f / top * (h - 8.dp.toPx())
                        val height = (full - if (n < shown.lastIndex) gap else 0f).coerceAtLeast(1.5f)
                        val rect = Rect(x, base - full.coerceAtLeast(1.5f) + if (n < shown.lastIndex) gap else 0f, x + bar, base)
                        // Скругляем только верх всего столбца: основание стоит на оси.
                        if (n == shown.lastIndex) {
                            val r = CornerRadius(minOf(4.dp.toPx(), height, bar / 2))
                            drawPath(Path().apply { addRoundRect(RoundRect(rect, topLeft = r, topRight = r)) }, part.color)
                        } else drawRect(part.color, rect.topLeft, rect.size)
                        base -= full
                    }
                    val name = when {
                        days.size <= 7 -> date.dayOfWeek.getDisplayName(TextStyle.SHORT, RU)
                        (days.lastIndex - i) % 7 == 0 -> "${date.dayOfMonth}"
                        else -> null
                    }
                    if (name != null) {
                        val label = text.measure(name, small.copy(color = if (i == days.lastIndex) c.label else c.secondary, fontWeight = if (i == days.lastIndex) FontWeight.SemiBold else FontWeight.Normal))
                        drawText(label, topLeft = Offset((each * (i + 0.5f) - label.size.width / 2f).coerceIn(0f, w - label.size.width), h + 6.dp.toPx()))
                    }
                }
                drawLine(c.secondary, Offset(0f, y(goal.toFloat())), Offset(w, y(goal.toFloat())), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
                // Подпись цели — на подложке карточки, чтобы её не перечёркивали столбцы.
                val label = text.measure("Цель $goal мин", small.copy(fontWeight = FontWeight.Medium))
                val ly = y(goal.toFloat()) - label.size.height - 3.dp.toPx()
                drawRoundRect(c.card.copy(alpha = 0.86f), Offset(0f, ly), Size(label.size.width + 8.dp.toPx(), label.size.height.toFloat()), CornerRadius(4.dp.toPx()))
                drawText(label, topLeft = Offset(4.dp.toPx(), ly))
            }
            if (picked in days.indices) {
                val (date, spent) = days[picked]
                val width = 176.dp
                val x = (slot * picked + slot / 2 - width / 2).coerceIn(0.dp, (maxWidth - width).coerceAtLeast(0.dp))
                val shape = RoundedCornerShape(14.dp)
                Column(
                    Modifier.offset(x = x, y = 0.dp).width(width).shadow(12.dp, shape).background(if (c.dark) Color(0xFF2C2C2E) else Color.White, shape).border(0.8.dp, c.separator, shape).padding(12.dp),
                    Arrangement.spacedBy(5.dp),
                ) {
                    Label(date.format(DateTimeFormatter.ofPattern("EE, d MMMM", RU)), t.caption, color = c.secondary)
                    Label(duration(spent.total), t.headline)
                    parts.filter { it.of(spent) > 0 }.forEach { p ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(9.dp).background(p.color, RoundedCornerShape(3.dp)))
                            Label(p.name, t.caption, Modifier.weight(1f), c.secondary, 1)
                            Label(duration(p.of(spent)), t.caption.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            parts.forEach { p ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(p.color, RoundedCornerShape(3.dp)))
                    Label(p.name, t.footnote, color = c.secondary)
                }
            }
        }
    }
}

/** Те же данные цифрами. */
@Composable
fun TimeTable(days: List<Pair<LocalDate, Spent>>) {
    val c = Look.colors
    val t = Look.type
    val parts = series()
    Column {
        @Composable
        fun line(cells: List<String>, bold: Boolean) = Row(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
            cells.forEachIndexed { i, s ->
                Label(s, t.footnote.copy(fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, fontFeatureSettings = "tnum"), Modifier.weight(if (i == 0) 1.3f else 1f), if (bold || i == 0) c.secondary else c.label, 1,
                    if (i == 0) TextAlign.Start else TextAlign.End)
            }
        }
        line(listOf("Минуты") + parts.map { it.name } + "Всего", true)
        days.reversed().forEach { (date, s) ->
            Hairline()
            line(listOf(date.format(DateTimeFormatter.ofPattern("d MMM", RU))) + parts.map { (it.of(s) / 60).toString() } + (s.total / 60).toString(), false)
        }
    }
}
