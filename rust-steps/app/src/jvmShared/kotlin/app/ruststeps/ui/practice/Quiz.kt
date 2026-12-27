package app.ruststeps.ui.practice

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.ruststeps.LocalApp
import app.ruststeps.core.Question
import app.ruststeps.progress
import app.ruststeps.ui.book.CodeBox
import app.ruststeps.ui.book.inlineCode
import app.ruststeps.ui.kit.Btn
import app.ruststeps.ui.kit.Card
import app.ruststeps.ui.kit.Fill
import app.ruststeps.ui.kit.Gap
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Tag
import app.ruststeps.ui.kit.tap

/** Вопрос с вариантами. Верный ответ запоминается навсегда, после ошибки можно попробовать ещё раз. */
@Composable
fun QuizCard(q: Question, number: Int, count: Int) {
    val app = LocalApp.current
    val c = Look.colors
    val t = Look.type
    val progress by app.progress()
    val solved = progress.quiz[q.id]?.v == true
    var picked by rememberSaveable(q.id) { mutableStateOf(emptyList<Int>()) }
    var checked by rememberSaveable(q.id) { mutableStateOf(false) }
    val many = q.right.size > 1
    val shown = checked || solved
    val right = solved || (checked && picked.toSet() == q.right.toSet())

    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("Вопрос $number из $count", t.footnote.copy(fontWeight = FontWeight.SemiBold), Modifier.weight(1f), c.secondary)
            if (right) Tag("Верно", c.green, icon = Icons.Check)
        }
        Gap(8.dp)
        Label(inlineCode(q.q), t.body.copy(fontWeight = FontWeight.Medium))
        if (many && !shown) Label("Выберите все верные варианты", t.footnote, Modifier.padding(top = 4.dp), c.secondary)
        q.code?.let {
            Gap(12.dp)
            CodeBox(it, "rust")
        }
        Gap(14.dp)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in q.shuffled) {
                val on = if (solved && !checked) i in q.right else i in picked
                val good = i in q.right
                val color = when {
                    !shown -> if (on) c.accent else c.secondary
                    // Пока не ответили верно, правильный вариант не подсказываем: дальше можно попробовать ещё.
                    right && good -> c.green
                    on && !right -> if (good) c.secondary else c.red
                    else -> c.secondary
                }
                val shape = RoundedCornerShape(14.dp)
                Row(
                    Modifier.fillMaxWidth().tap(!shown || !right, role = if (many) Role.Checkbox else Role.RadioButton) {
                        if (checked) { checked = false; picked = emptyList() }
                        picked = if (!many) listOf(i) else if (i in picked) picked - i else picked + i
                    }.clip(shape).background(if (on) color.copy(alpha = 0.12f) else c.fill)
                        .border(1.2.dp, if (on) color else Color.Transparent, shape).padding(horizontal = 14.dp, vertical = 11.dp).heightIn(min = 24.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    when {
                        shown && right && good -> Icon(Icons.CheckCircle, 20.dp, c.green)
                        shown && on && !good -> Icon(Icons.Cross, 20.dp, c.red)
                        on -> Icon(Icons.CheckCircle, 20.dp, color)
                        else -> Box(Modifier.size(20.dp).padding(1.dp).border(1.5.dp, c.tertiary, if (many) RoundedCornerShape(5.dp) else CircleShape))
                    }
                    Label(inlineCode(q.options[i]), t.callout, Modifier.weight(1f))
                }
            }
        }
        Gap(14.dp)
        when {
            right -> Label(inlineCode(q.why), t.subhead, color = c.secondary)
            checked -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val short = many && picked.all { it in q.right }
                Label(if (short) "Отмечены не все верные варианты." else "Пока неверно. Загляните в текст выше и попробуйте ещё раз.", t.subhead, Modifier.weight(1f), if (short) c.orange else c.red)
                Btn("Ещё раз", { checked = false; picked = emptyList() }, kind = Fill.TINTED, small = true)
            }
            else -> Btn("Ответить", {
                checked = true
                app.store.answer(q.id, picked.toSet() == q.right.toSet())
            }, Modifier.fillMaxWidth(), Fill.TINTED, enabled = picked.isNotEmpty())
        }
    }
}
