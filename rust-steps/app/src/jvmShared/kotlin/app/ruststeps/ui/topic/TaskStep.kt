package app.ruststeps.ui.topic

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.ruststeps.App
import app.ruststeps.LocalApp
import app.ruststeps.core.RunResult
import app.ruststeps.core.Step
import app.ruststeps.core.Task
import app.ruststeps.core.TaskFile
import app.ruststeps.progress
import app.ruststeps.ui.book.CodeBox
import app.ruststeps.ui.book.console
import app.ruststeps.ui.book.inlineCode
import app.ruststeps.ui.kit.BottomBar
import app.ruststeps.ui.kit.Btn
import app.ruststeps.ui.kit.Corner
import app.ruststeps.ui.kit.Fill
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.IconBtn
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Line
import app.ruststeps.ui.kit.LocalScrollbar
import app.ruststeps.ui.kit.LocalWide
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Notice
import app.ruststeps.ui.kit.Overlay
import app.ruststeps.ui.kit.Push
import app.ruststeps.ui.kit.SmallCorner
import app.ruststeps.ui.practice.LevelBadge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Состояние одного открытого задания. */
@Stable
class Solving(val app: App, val task: Task, private val scope: CoroutineScope) {
    val step = Step.Code(task)
    val editor = EditorState(app.store.value.code[task.id]?.v ?: task.start)
    var result by mutableStateOf<RunResult?>(null)
    var busy by mutableStateOf(false)
        private set

    /** Строки кода, на которые указал компилятор. */
    val errors: Set<Int> get() {
        val r = result?.takeIf { it.kind == RunResult.Kind.COMPILE } ?: return emptySet()
        val count = editor.text.count { it == '\n' } + 1
        return Regex("""--> [^\s:]+(?::\\[^:]*)?:(\d+):\d+""").findAll(r.output).map { it.groupValues[1].toInt() }.filter { it <= count }.toSet()
    }

    /** Код, который уже лежит в прогрессе: по нему отличаем свои правки от чужих. */
    private var saved = editor.text

    /** Записывает набранное в прогресс. */
    fun save() {
        val text = editor.text
        if (text == saved) return
        saved = text
        app.tracker.touch()
        app.store.setCode(task.id, text)
    }

    /** Берёт из прогресса код, который изменили в RustRover или на другом устройстве. */
    fun load() {
        save()
        val text = app.store.value.code[task.id]?.v ?: task.start
        if (text == saved) return
        saved = text
        editor.replace(text)
    }

    fun check() {
        if (busy) return
        busy = true
        save()
        scope.launch {
            val r = app.run(TaskFile.program(app.practice.mark, task, editor.text), true)
            if (r.kind != RunResult.Kind.UNAVAILABLE) app.store.checked(task.id, r.ok)
            if (r.ok) app.device.signal()
            result = r
            busy = false
        }
    }

    fun reset(overlay: Overlay) = overlay.ask("Начать заново?", "Код заменится начальным. Если задание уже решено, оно останется решённым.", "Начать заново", true) {
        editor.replace(task.start)
        result = null
    }

    fun rustRover() = scope.launch { app.overlay.toast(app.device.openInRustRover(task) ?: "Открываю ${task.fileName}.rs в RustRover") }
}

/** Задание с кодом: на телефоне одной лентой, в широком окне условие слева, код справа. */
@Composable
fun TaskStep(id: String, onBack: () -> Unit) {
    val app = LocalApp.current
    val task = app.practice.task(id) ?: return
    val scope = rememberCoroutineScope()
    val s = remember(id) { Solving(app, task, scope) }
    LaunchedEffect(s) { snapshotFlow { s.editor.text }.collect { s.save() } }
    LaunchedEffect(s) { app.store.state.map { it.code[id]?.v }.distinctUntilChanged().collect { s.load() } }
    DisposableEffect(s) { onDispose(s::save) }
    val file = app.device.fileResult(task)
    LaunchedEffect(file) { if (file != null) s.result = file }
    val wide = LocalWide.current
    TopicFrame(s.step, onBack, actions = { if (!wide) TheoryBtn(task.page) }) { if (wide) Wide(s) else Narrow(s) }
}

@Composable
private fun Narrow(s: Solving) {
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val keyboard = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 0.dp
    val list = rememberLazyListState()
    LaunchedEffect(s.result) { if (s.result != null) list.animateScrollToItem(2) }
    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(Modifier.weight(1f), list, PaddingValues(vertical = 20.dp)) {
            item("text") {
                Column(Modifier.padding(horizontal = Look.size.margin)) {
                    Condition(s.task)
                    Help(s)
                }
            }
            item("code") { Code(s, Modifier.padding(top = 20.dp)) { focused = it } }
            item("result") { s.result?.let { Box(Modifier.padding(start = Look.size.margin, end = Look.size.margin, top = 16.dp)) { Result(s, it) } } }
        }
        if (focused && keyboard) SymbolBar(s.editor, { focus.clearFocus() }, { focus.clearFocus(); s.check() })
        else BottomBar { Buttons(s, Modifier.weight(1f)) }
    }
}

@Composable
private fun Wide(s: Solving) {
    val c = Look.colors
    Row(Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
        val list = rememberLazyListState()
        Box(Modifier.weight(0.42f)) {
            LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(24.dp)) {
                item("text") { Condition(s.task) }
                item("help") { Help(s) }
            }
            LocalScrollbar.current(this, list)
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(c.border))
        Column(Modifier.weight(0.58f).fillMaxHeight()) {
            Code(s, Modifier.weight(1f), fill = true) {}
            s.result?.let { r ->
                Line()
                Box(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()).padding(16.dp)) { Result(s, r) }
            }
            Line()
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Buttons(s, Modifier)
                if (s.app.device.rustRoverReady()) Btn("Открыть в RustRover", { s.rustRover() }, kind = Fill.OUTLINE, icon = Icons.Desktop)
                Push()
                if (s.app.device.desktop) Label("Ctrl + Enter — проверить", Look.type.caption, color = c.tertiary, maxLines = 1)
            }
        }
    }
}

/** После верного решения главная кнопка ведёт дальше, но проверить изменённый код по-прежнему можно. */
@Composable
private fun Buttons(s: Solving, width: Modifier) {
    val ahead = if (s.result?.ok == true) s.app.ahead(s.step) else null
    if (ahead != null) {
        IconBtn(Icons.Retry, "Проверить ещё раз", s::check, Modifier.border(1.dp, Look.colors.outline, Corner), size = Look.size.button, glyph = 20.dp)
        Btn(ahead.text, ahead.open, width, tone = Look.colors.green)
    } else Btn(if (s.busy) "Проверяется…" else "Проверить", s::check, width, busy = s.busy)
}

@Composable
private fun Condition(task: Task) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Label(task.title, Look.type.heading, Modifier.semantics { heading() })
    Row { LevelBadge(task.level) }
    task.text.split("\n").filter { it.isNotBlank() }.forEach { SelectionContainer { Label(inlineCode(it), Look.type.body) } }
}

@Composable
private fun Code(s: Solving, modifier: Modifier, fill: Boolean = false, onFocus: (Boolean) -> Unit) {
    val c = Look.colors
    Column(modifier.fillMaxWidth()) {
        if (!fill) Line()
        Row(Modifier.fillMaxWidth().padding(start = if (fill) 16.dp else Look.size.margin, end = 8.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            Label("${s.task.fileName}.rs", Look.type.small, Modifier.weight(1f), c.secondary, 1)
            IconBtn(Icons.Undo, "Отменить", s.editor::undo, enabled = s.editor.canUndo, size = 40.dp, glyph = 18.dp)
            IconBtn(Icons.Redo, "Вернуть", s.editor::redo, enabled = s.editor.canRedo, size = 40.dp, glyph = 18.dp)
            IconBtn(Icons.Retry, "Начать заново", { s.reset(s.app.overlay) }, enabled = s.editor.text != s.task.start, size = 40.dp, glyph = 18.dp)
        }
        Line()
        s.app.device.CodeInput { Editor(s.editor, if (fill) Modifier.weight(1f) else Modifier, s.errors, fill, s::check, onFocus) }
        if (!fill) Line()
    }
}

@Composable
private fun Result(s: Solving, r: RunResult) {
    val c = Look.colors
    val t = Look.type
    val passed = r.tests.count { it.ok }
    val (tone, icon, title) = when (r.kind) {
        RunResult.Kind.OK -> Triple(c.green, Icons.Check, "Верно")
        RunResult.Kind.FAILED -> Triple(c.orange, Icons.Info, if (r.tests.isEmpty()) "Программа завершилась с ошибкой" else "Пройдено тестов: $passed из ${r.tests.size}")
        RunResult.Kind.COMPILE -> Triple(c.orange, Icons.Info, "Не компилируется")
        RunResult.Kind.TIMEOUT -> Triple(c.orange, Icons.Clock, "Программа работала слишком долго")
        RunResult.Kind.UNAVAILABLE -> Triple(c.gray, Icons.Info, "Проверить не удалось")
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Notice(tone, icon, title) {
            r.tests.forEach { test ->
                Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
                    Icon(if (test.ok) Icons.Check else Icons.Close, 14.dp, if (test.ok) c.green.ink else c.orange.ink, Modifier.padding(top = 3.dp), if (test.ok) "Прошёл" else "Не прошёл")
                    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                        Label(test.name.replaceFirstChar(Char::uppercase), t.small)
                        if (test.message.isNotBlank()) Label(test.message, t.small.copy(fontFamily = t.mono), color = c.secondary)
                    }
                }
            }
            if (r.kind == RunResult.Kind.UNAVAILABLE) Label(r.output, t.small)
            else if (r.where.isNotEmpty()) Label("Проверено: ${r.where}", t.caption, Modifier.padding(top = 4.dp), c.secondary)
        }
        if (r.kind != RunResult.Kind.UNAVAILABLE && r.output.isNotBlank()) SelectionContainer {
            Label(remember(r, c) { console(r.output, c) }, t.code.copy(fontSize = t.code.fontSize * 0.9f, lineHeight = t.code.lineHeight * 0.9f),
                Modifier.fillMaxWidth().clip(SmallCorner).background(c.code).border(1.dp, c.border, SmallCorner).horizontalScroll(rememberScrollState()).padding(12.dp))
        }
        if (r.codes.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            r.codes.take(4).forEach { code -> Btn("Что значит $code", { s.app.device.openUrl("https://doc.rust-lang.org/error_codes/$code.html") }, kind = Fill.OUTLINE, small = true) }
        }
    }
}

/** Подсказки открываются по одной, решение — после вопроса. */
@Composable
private fun Help(s: Solving) {
    val app = s.app
    val c = Look.colors
    val task = s.task
    var hints by rememberSaveable(task.id) { mutableIntStateOf(0) }
    var solution by rememberSaveable(task.id) { mutableStateOf(false) }
    val progress by app.progress()
    Column(Modifier.padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
        task.hints.take(hints).forEachIndexed { i, h -> Notice(c.gray, Icons.Bulb, "Подсказка ${i + 1}") { Label(inlineCode(h, false)) } }
        if (solution) {
            CodeBox(task.solution, "rust", title = "Одно из решений")
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hints < task.hints.size) Btn("Подсказка ${hints + 1} из ${task.hints.size}", { hints++ }, kind = Fill.OUTLINE, small = true, icon = Icons.Bulb)
            Btn(if (solution) "Скрыть решение" else "Показать решение", {
                if (solution || progress.isDone(task.id)) solution = !solution
                else app.overlay.ask("Показать решение?", "Задание ещё не решено.", "Показать") { solution = true }
            }, kind = if (hints < task.hints.size) Fill.GHOST else Fill.OUTLINE, small = true)
        }
    }
}
