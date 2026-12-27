package app.ruststeps.ui.practice

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.ruststeps.App
import app.ruststeps.LocalApp
import app.ruststeps.core.RunResult
import app.ruststeps.core.Task
import app.ruststeps.core.TaskFile
import app.ruststeps.progress
import app.ruststeps.ui.Route
import app.ruststeps.ui.TimerPill
import app.ruststeps.ui.book.CodeBox
import app.ruststeps.ui.book.console
import app.ruststeps.ui.book.inlineCode
import app.ruststeps.ui.book.placeOf
import app.ruststeps.ui.kit.Btn
import app.ruststeps.ui.kit.Card
import app.ruststeps.ui.kit.Cell
import app.ruststeps.ui.kit.Fill
import app.ruststeps.ui.kit.Gap
import app.ruststeps.ui.kit.Group
import app.ruststeps.ui.kit.Hairline
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Overlay
import app.ruststeps.ui.kit.LocalTopInset
import app.ruststeps.ui.kit.Screen
import app.ruststeps.ui.kit.Tag
import app.ruststeps.ui.kit.cardShape
import app.ruststeps.ui.kit.tap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Состояние одного открытого задания. */
@Stable
class Solving(val app: App, val task: Task, private val scope: CoroutineScope) {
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

    fun changed(text: String) {
        app.tracker.touch()
        app.store.setCode(task.id, text)
    }

    fun check() {
        if (busy) return
        busy = true
        scope.launch {
            val r = app.run(TaskFile.program(app.practice.mark, task, editor.text), true)
            if (r.kind != RunResult.Kind.UNAVAILABLE) app.store.checked(task.id, r.ok)
            if (r.ok) app.device.signal()
            result = r
            busy = false
        }
    }

    fun reset(overlay: Overlay) = overlay.ask("Начать заново?", "Ваш код заменится начальным. Отметка о решении останется.", "Сбросить", true) {
        editor.replace(task.start)
        changed(task.start)
        result = null
    }

    fun rustRover() = scope.launch {
        val error = app.device.openInRustRover(task)
        app.overlay.toast(error ?: "Открываю «${task.title}» в RustRover", if (error == null) Icons.Desktop else Icons.Warning, if (error == null) null else Color(0xFFFF9F0A))
    }

    /** Следующее нерешённое задание по порядку книги. */
    fun next(): Task? {
        val all = app.practice.tasks
        val at = all.indexOf(task)
        return (all.drop(at + 1) + all.take(at)).firstOrNull { !app.store.value.isDone(it.id) }
    }
}

@Composable
fun TaskScreen(id: String, onBack: () -> Unit) {
    val app = LocalApp.current
    val task = app.practice.task(id) ?: return
    val scope = rememberCoroutineScope()
    val s = remember(id) { Solving(app, task, scope) }
    // Код мог измениться в RustRover или на другом устройстве.
    LaunchedEffect(s) {
        app.store.state.map { it.code[id]?.v }.distinctUntilChanged().collect { s.editor.replace(app.store.value.code[id]?.v ?: task.start) }
    }
    val file = app.device.fileResult(task)
    LaunchedEffect(file) { if (file != null) s.result = file }
    BoxWithConstraints(Modifier.fillMaxSize().background(Look.colors.background)) {
        if (maxWidth > 860.dp) Wide(s, onBack) else Narrow(s, onBack)
    }
}

@Composable
private fun Narrow(s: Solving, onBack: () -> Unit) {
    val app = s.app
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val keyboard = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 0.dp
    val list = rememberLazyListState()
    LaunchedEffect(s.result) { if (s.result != null) list.animateScrollToItem(3) }
    Box(Modifier.fillMaxSize().imePadding()) {
        Screen(
            s.task.title, state = list, eyebrow = about(app, s.task), onBack = onBack, gap = 18.dp, bottomHeight = 76.dp,
            bottom = {
                if (focused && keyboard) SymbolBar(s.editor, s::changed, { focus.clearFocus() }, { focus.clearFocus(); s.check() })
                else Row(Modifier.navigationBarsPadding(), Arrangement.spacedBy(10.dp)) {
                    Btn(if (s.busy) "Проверяю…" else "Проверить", s::check, Modifier.weight(1f), icon = Icons.Play, busy = s.busy)
                }
            },
            actions = { TimerPill(Modifier.padding(top = 10.dp)) },
        ) {
            item("text") { Condition(s.task) }
            item("code") { EditorCard(s, Modifier.fillMaxWidth()) { focused = it } }
            item("result") { s.result?.let { ResultCard(s, it) } }
            item("help") { Help(s) }
        }
    }
}

/** На широком экране условие слева, код и результат — справа. */
@Composable
private fun Wide(s: Solving, onBack: () -> Unit) {
    val c = Look.colors
    Row(Modifier.fillMaxSize()) {
        Screen(s.task.title, Modifier.weight(0.42f), eyebrow = about(s.app, s.task), onBack = onBack, width = 640.dp, gap = 18.dp) {
            item("text") { Condition(s.task) }
            item("help") { Help(s) }
        }
        Column(Modifier.weight(0.58f).fillMaxHeight().padding(top = 12.dp + LocalTopInset.current, end = 14.dp, bottom = 14.dp), Arrangement.spacedBy(12.dp)) {
            EditorCard(s, Modifier.weight(1f), fill = true) {}
            s.result?.let { r ->
                Box(Modifier.heightIn(max = 330.dp).clip(cardShape()).verticalScroll(rememberScrollState())) { ResultCard(s, r) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn(if (s.busy) "Проверяю…" else "Проверить", s::check, icon = Icons.Play, busy = s.busy)
                if (s.app.device.rustRoverReady()) Btn("Открыть в RustRover", { s.rustRover() }, kind = Fill.TINTED, icon = Icons.Desktop, color = c.ide)
                Label("Ctrl + Enter", Look.type.footnote, color = c.secondary)
            }
        }
    }
}

private fun about(app: App, task: Task) = listOfNotNull(app.toc.page(task.page)?.let(app::placeOf), levelName(task.level).lowercase()).joinToString(" · ")

@Composable
private fun Condition(task: Task) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    task.text.split("\n").filter { it.isNotBlank() }.forEach { SelectionContainer { Label(inlineCode(it), Look.type.body.copy(lineHeight = Look.type.body.fontSize * 1.5f)) } }
}

@Composable
private fun EditorCard(s: Solving, modifier: Modifier, fill: Boolean = false, onFocus: (Boolean) -> Unit) {
    val c = Look.colors
    val overlay = s.app.overlay
    Column(modifier.fillMaxWidth().clip(cardShape()).background(if (c.dark) c.code else Color.White).border(0.8.dp, c.separator, cardShape())) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Label("${s.task.fileName}.rs", Look.type.caption.copy(fontWeight = FontWeight.Medium), Modifier.weight(1f), c.secondary, 1)
            Box(Modifier.tap(s.editor.canUndo, "Отменить") { s.editor.undo(); s.changed(s.editor.text) }.size(36.dp), Alignment.Center) { Icon(Icons.Undo, 17.dp, c.secondary) }
            Box(Modifier.tap(s.editor.canRedo, "Вернуть") { s.editor.redo(); s.changed(s.editor.text) }.size(36.dp), Alignment.Center) { Icon(Icons.Redo, 17.dp, c.secondary) }
            Box(Modifier.tap(s.editor.text != s.task.start, "Начать заново") { s.reset(overlay) }.size(36.dp), Alignment.Center) { Icon(Icons.Reset, 17.dp, c.secondary) }
        }
        val scroll = rememberScrollState()
        Editor(
            s.editor, s::changed, (if (fill) Modifier.weight(1f).verticalScroll(scroll) else Modifier).padding(top = 4.dp, bottom = 16.dp),
            s.errors, s::check, onFocus,
        )
    }
}

@Composable
private fun ResultCard(s: Solving, r: RunResult) {
    val c = Look.colors
    val t = Look.type
    val passed = r.tests.count { it.ok }
    val (icon, color, title) = when (r.kind) {
        RunResult.Kind.OK -> Triple(Icons.CheckCircle, c.green, "Всё верно!")
        RunResult.Kind.FAILED -> Triple(Icons.Cross, c.orange, if (r.tests.isEmpty()) "Программа упала" else "Пройдено тестов: $passed из ${r.tests.size}")
        RunResult.Kind.COMPILE -> Triple(Icons.Warning, c.red, "Не компилируется")
        RunResult.Kind.TIMEOUT -> Triple(Icons.Timer, c.orange, "Слишком долго")
        RunResult.Kind.UNAVAILABLE -> Triple(Icons.Info, c.secondary, "Проверить не удалось")
    }
    Card(padding = 16.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, 24.dp, color)
            Label(title, t.headline, Modifier.weight(1f))
            if (r.where.isNotEmpty()) Label(r.where, t.footnote, color = c.secondary, maxLines = 1)
        }
        if (r.tests.isNotEmpty()) Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
            r.tests.forEach { test ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(if (test.ok) Icons.Check else Icons.Close, 13.dp, if (test.ok) c.green else c.red, Modifier.padding(top = 4.dp), if (test.ok) "Прошёл" else "Не прошёл")
                    Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                        Label(test.name.replaceFirstChar(Char::uppercase), t.subhead)
                        if (test.message.isNotBlank()) Mono(test.message)
                    }
                }
            }
        }
        if (r.output.isNotBlank()) {
            Gap(12.dp)
            if (r.kind == RunResult.Kind.UNAVAILABLE) Label(r.output, t.subhead, color = c.secondary) else Mono(r.output)
        }
        if (r.codes.isNotEmpty()) Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            r.codes.take(4).forEach { code -> Btn("Что такое $code", { s.app.device.openUrl("https://doc.rust-lang.org/error_codes/$code.html") }, kind = Fill.TINTED, small = true, icon = Icons.Question, color = c.blue) }
        }
        if (r.ok) s.next()?.let { next ->
            Gap(14.dp)
            Btn("Дальше: ${next.title}", { s.app.nav.replace(Route.Solve(next.id)) }, Modifier.fillMaxWidth(), Fill.TINTED, color = c.green)
        }
    }
}

@Composable
private fun Mono(text: String) {
    val c = Look.colors
    SelectionContainer {
        Label(remember(text, c) { console(text, c) }, Look.type.code.copy(fontSize = Look.type.code.fontSize * 0.88f, lineHeight = Look.type.code.lineHeight * 0.88f),
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.fill).horizontalScroll(rememberScrollState()).padding(12.dp))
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
    val settings by app.settings.state.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Group {
            app.toc.page(task.page)?.let { page ->
                Cell("Раздел в книге", subtitle = page.title(settings.lang), icon = Icons.BookFill, iconColor = c.read, chevron = true) { app.nav.open(Route.Read(page.id)) }
            }
            if (app.device.rustRoverReady()) Cell("Открыть в RustRover", subtitle = "Файл ${task.fileName}.rs", icon = Icons.Desktop, iconColor = c.ide, chevron = true) { s.rustRover() }
            if (hints < task.hints.size) Cell(if (hints == 0) "Подсказка" else "Ещё подсказка", value = "${hints + 1} из ${task.hints.size}", icon = Icons.Bulb, iconColor = c.yellow) { hints++ }
            Cell(if (solution) "Скрыть решение" else "Показать решение", icon = Icons.Eye, iconColor = Color(0xFF8E8E93), line = false) {
                if (solution || progress.isDone(task.id)) solution = !solution
                else app.overlay.ask("Показать решение?", "Полезнее сначала попробовать самому: хотя бы запустите проверку и прочитайте ошибку.", "Показать") { solution = true }
            }
        }
        if (hints > 0) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            task.hints.take(hints).forEachIndexed { i, h ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.yellow.copy(alpha = 0.13f)).padding(14.dp), Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Bulb, 18.dp, c.orange)
                    Label(inlineCode(h), Look.type.callout, Modifier.weight(1f))
                }
            }
        }
        if (solution) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Label("Одно из решений", Look.type.headline)
                Tag("не единственное")
            }
            CodeBox(task.solution, "rust")
        }
    }
}
