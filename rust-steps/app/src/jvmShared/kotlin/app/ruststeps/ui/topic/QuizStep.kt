package app.ruststeps.ui.topic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.ruststeps.LocalApp
import app.ruststeps.core.Step
import app.ruststeps.progress
import app.ruststeps.ui.Route
import app.ruststeps.ui.book.CodeBox
import app.ruststeps.ui.book.inlineCode
import app.ruststeps.ui.kit.BottomBar
import app.ruststeps.ui.kit.Btn
import app.ruststeps.ui.kit.Fill
import app.ruststeps.ui.kit.IconBtn
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.LocalWide
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Mark
import app.ruststeps.ui.kit.Notice
import app.ruststeps.ui.kit.tap

/** Вопрос с вариантами. Верный ответ запоминается, после ошибки можно попробовать ещё раз. */
@Composable
fun QuizStep(id: String, onBack: () -> Unit) {
    val app = LocalApp.current
    val q = app.practice.question(id) ?: return
    val c = Look.colors
    val t = Look.type
    val wide = LocalWide.current
    val step = remember(q) { Step.Quiz(q) }
    val progress by app.progress()
    val solved = progress.quiz[q.id]?.v == true
    val many = q.right.size > 1
    var picked by rememberSaveable { mutableStateOf(emptyList<Int>()) }
    var checked by rememberSaveable { mutableStateOf(false) }
    // Ответ уже верный — показываем его и объяснение сразу.
    val right = solved || checked && picked.toSet() == q.right.toSet()
    val wrong = checked && !right
    val scroll = rememberScrollState()
    LaunchedEffect(right, wrong) { if (checked) scroll.animateScrollTo(scroll.maxValue) }

    val buttons: @Composable (Modifier) -> Unit = { width ->
        when {
            right -> app.ahead(step)?.let { Btn(it.text, it.open, width, tone = c.green) }
            wrong -> Btn("Попробовать ещё раз", { checked = false; picked = emptyList() }, width)
            else -> Btn("Ответить", { checked = true; app.store.answer(q.id, picked.toSet() == q.right.toSet()) }, width, enabled = picked.isNotEmpty())
        }
    }
    TopicFrame(step, onBack, actions = { if (!wide) TheoryBtn(q.page) }) {
        Column(if (wide) Modifier.fillMaxSize().navigationBarsPadding() else Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 720.dp + 48.dp).fillMaxWidth().padding(horizontal = Look.size.margin, vertical = if (wide) 32.dp else 20.dp)) {
                    Label(inlineCode(q.q), t.section, Modifier.semantics { heading() })
                    q.code?.let { CodeBox(it, "rust", modifier = Modifier.padding(top = 16.dp)) }
                    Label(if (many) "Выберите все верные варианты" else "Выберите один вариант", t.small, Modifier.padding(top = 24.dp, bottom = 4.dp), c.secondary)
                    for (i in q.shuffled) {
                        val on = if (solved && !checked) i in q.right else i in picked
                        Row(
                            Modifier.tap(!right && !wrong, role = if (many) Role.Checkbox else Role.RadioButton) { picked = if (!many) listOf(i) else if (i in picked) picked - i else picked + i }
                                .semantics { selected = on }.fillMaxWidth().heightIn(min = if (wide) 40.dp else 48.dp).padding(vertical = 8.dp),
                            Arrangement.spacedBy(12.dp),
                        ) {
                            Box(Modifier.heightIn(min = 22.dp), Alignment.Center) { Mark(on, many, if (right) c.green else if (wrong) c.orange else c.blue) }
                            Label(inlineCode(q.options[i]), t.text, Modifier.weight(1f))
                        }
                    }
                    if (right) Notice(c.green, Icons.Check, "Верно", Modifier.padding(top = 16.dp)) { Label(inlineCode(q.why, false)) }
                    // Правильный вариант не подсказываем: можно попробовать ещё.
                    if (wrong) Notice(c.orange, Icons.Info, "Неверно", Modifier.padding(top = 16.dp)) {
                        Label(if (many && picked.all { it in q.right }) "Отмечены не все верные варианты." else "Ответ есть в теории к этой теме.")
                    }
                    if (wide) Row(Modifier.padding(top = 24.dp), Arrangement.spacedBy(8.dp)) {
                        buttons(Modifier.widthIn(min = 160.dp))
                        if (wrong) Btn("К теории", { app.nav.replace(Route.Read(q.page), true) }, kind = Fill.GHOST)
                    }
                }
            }
            if (!wide) BottomBar { buttons(Modifier.weight(1f)) }
        }
    }
}

/** Возврат к теории с любого шага. */
@Composable
fun TheoryBtn(page: String) {
    val app = LocalApp.current
    IconBtn(Icons.Book, "Теория", { app.nav.replace(Route.Read(page), true) }, size = 40.dp)
}
