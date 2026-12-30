package app.ruststeps.ui.topic

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import app.ruststeps.App
import app.ruststeps.LocalApp
import app.ruststeps.core.Block
import app.ruststeps.core.Lang
import app.ruststeps.core.Page
import app.ruststeps.core.Place
import app.ruststeps.core.Settings
import app.ruststeps.core.Stats
import app.ruststeps.core.Step
import app.ruststeps.progress
import app.ruststeps.ui.Route
import app.ruststeps.ui.book.BlockView
import app.ruststeps.ui.book.Library
import app.ruststeps.ui.book.Reading
import app.ruststeps.ui.kit.Btn
import app.ruststeps.ui.kit.Cell
import app.ruststeps.ui.kit.Choice
import app.ruststeps.ui.kit.Corner
import app.ruststeps.ui.kit.Fact
import app.ruststeps.ui.kit.Field
import app.ruststeps.ui.kit.Fill
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.IconBtn
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.LocalScrollbar
import app.ruststeps.ui.kit.LocalWide
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Notice
import app.ruststeps.ui.kit.Push
import app.ruststeps.ui.kit.Spinner
import app.ruststeps.ui.kit.buttonWidth
import app.ruststeps.ui.kit.card
import app.ruststeps.ui.kit.tap
import app.ruststeps.ui.plural
import app.ruststeps.ui.practice.levelName
import app.ruststeps.ui.route
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Перед блоками страницы стоят заголовок и замечание о переводе. */
private const val HEAD = 2

/** Первый шаг темы — страница книги. */
@Composable
fun TheoryStep(route: Route.Read, onBack: () -> Unit) {
    val app = LocalApp.current
    val page = app.toc.page(route.page) ?: app.toc.all.first()
    val settings by app.settings.state.collectAsState()
    val lang = Library.langOf(page, settings.lang)
    val blocks by produceState(Library.loaded(page, lang), page.id, lang) { value = Library.blocks(page, lang) }
    // Пока грузится другой язык, прежние блоки уже не годятся.
    val ready = blocks?.takeIf { it === Library.loaded(page, lang) }
    TopicFrame(remember(page) { Step.Theory(page.id) }, onBack, actions = {
        if (page.has(Lang.RU) && page.has(Lang.EN)) LangBtn(app, lang)
        if (LocalWide.current) {
            MarkBtn(app, page)
            IconBtn(Icons.TextSize, "Вид страницы", { app.overlay.sheet("Вид страницы") { PageOptions(app, page) } })
        } else IconBtn(Icons.More, "Вид страницы", { app.overlay.sheet("Страница") { PageOptions(app, page) } }, size = 36.dp)
    }) {
        if (ready == null) Box(Modifier.fillMaxSize(), Alignment.Center) { Spinner() }
        else key(page.id, lang) { Text(app, page, lang, settings, ready, route) }
    }
}

@Composable
private fun LangBtn(app: App, lang: Lang) = Box(
    Modifier.padding(horizontal = 4.dp).tap(about = "Язык: ${if (lang == Lang.RU) "русский" else "английский"}") { app.settings.update { it.copy(lang = if (lang == Lang.RU) Lang.EN else Lang.RU) } }
        .height(28.dp).border(1.dp, Look.colors.outline, Corner).padding(horizontal = 8.dp),
    Alignment.Center,
) { Label(if (lang == Lang.RU) "RU" else "EN", Look.type.captionStrong, color = Look.colors.secondary) }

@Composable
private fun MarkBtn(app: App, page: Page) {
    val progress by app.progress()
    val marked = progress.isMarked(page.id)
    IconBtn(if (marked) Icons.BookmarkFill else Icons.Bookmark, if (marked) "Убрать закладку" else "Поставить закладку", { app.store.setMark(page.id, !marked) }, color = if (marked) Look.colors.blue.solid else Look.colors.secondary)
}

@OptIn(FlowPreview::class)
@Composable
private fun Text(app: App, page: Page, lang: Lang, settings: Settings, blocks: List<Block>, route: Route.Read) {
    val c = Look.colors
    val t = Look.type
    val wide = LocalWide.current
    val scope = rememberCoroutineScope()
    val progress by app.progress()
    val list = rememberSaveable(saver = LazyListState.Saver) { LazyListState(startAt(app, page, lang, blocks, route)) }
    val steps = app.practice.steps(page.id)
    val read = progress.isRead(page.id)

    LaunchedEffect(list) {
        snapshotFlow { (list.firstVisibleItemIndex - HEAD).coerceIn(0, blocks.lastIndex) }.drop(1).debounce(700)
            .collect { app.store.setPlace(page.id, Place(it, lang.code)) }
    }

    fun follow(href: String) {
        if (href.startsWith("http")) return app.device.openUrl(href)
        val anchor = href.substringAfter('#', "").ifEmpty { null }
        val target = href.substringBefore('#').removePrefix("book:")
        if (target.isEmpty() || target == page.id) {
            val at = blocks.indexOfFirst { it.id == anchor }
            if (at >= 0) scope.launch { list.animateScrollToItem(at + HEAD) }
        } else if (app.toc.page(target) != null) app.nav.open(Route.Read(target, anchor))
    }
    val reading = remember(settings.textScale) { Reading(settings.textScale, ::follow) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = ((maxWidth - 720.dp) / 2).coerceAtLeast(Look.size.margin)
        LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(), list, PaddingValues(side, if (wide) 32.dp else 20.dp, side, if (wide) 56.dp else 24.dp)) {
            item("title") {
                Column(Modifier.padding(bottom = 20.dp), Arrangement.spacedBy(8.dp)) {
                    Label(page.name(lang), t.title, Modifier.semantics { heading() })
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Fact(Icons.Clock, plural(page.minutes(lang), "минута", "минуты", "минут") + " чтения")
                        Push()
                        if (!wide) MarkBtn(app, page)
                    }
                }
            }
            item("translation") { translationNote(page, lang, settings.lang)?.let { Notice(c.gray, Icons.Globe, null, Modifier.padding(bottom = 20.dp)) { Label(it, t.small, color = c.secondary) } } }
            itemsIndexed(blocks, contentType = { _, b -> b.t }) { i, b -> BlockView(b, reading, first = i == 0) }
            item("next") {
                val rest = steps.drop(1).filterNot { Stats.done(progress, it) }
                FlowRow(Modifier.padding(top = 32.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                    if (rest.isNotEmpty() || app.toc.next(page.id) != null) Btn(
                        if (rest.isEmpty()) "Следующая тема" else if (rest.size == steps.size - 1) "Начать практику" else "Продолжить практику",
                        {
                            app.store.setRead(page.id, true)
                            // Дочитанная страница в следующий раз откроется с начала.
                            app.store.setPlace(page.id, Place(0, lang.code))
                            app.ahead(steps.first())?.open?.invoke()
                        }, Modifier.buttonWidth(wide),
                    )
                    Btn(if (read) "Снять отметку «Прочитано»" else "Отметить прочитанной", { app.store.setRead(page.id, !read) }, if (wide) Modifier else Modifier.fillMaxWidth(), Fill.GHOST)
                }
            }
            if (steps.size > 1) item("steps") {
                Section("Практика по теме")
                Column(Modifier.card()) {
                    steps.drop(1).forEachIndexed { i, step -> StepRow(app, step, i + 1, i < steps.size - 2) }
                }
            }
            item("note") {
                Section("Моя заметка")
                NoteField(app, page)
            }
        }
        LocalScrollbar.current(this, list)
    }
}

@Composable
private fun Section(text: String) = Label(text, Look.type.section, Modifier.padding(top = 32.dp, bottom = 12.dp).semantics { heading() })

@Composable
private fun StepRow(app: App, step: Step, n: Int, line: Boolean) {
    val c = Look.colors
    val progress by app.progress()
    val done = Stats.done(progress, step)
    val open = { app.nav.replace(step.route, true) }
    val mark: @Composable () -> Unit = { if (done) Icon(Icons.Check, 18.dp, c.green.solid, about = "Пройдено") }
    when (step) {
        is Step.Code -> Cell(step.task.title, icon = Icons.Code, value = levelName(step.task.level), line = line, trailing = mark, onClick = open)
        else -> Cell("Вопрос $n", icon = Icons.Question, line = line, trailing = mark, onClick = open)
    }
}

/** Откуда читать: ссылка, место из поиска или сохранённое место — в том числе с другого языка. */
private fun startAt(app: App, page: Page, lang: Lang, blocks: List<Block>, route: Route.Read): Int {
    route.anchor?.let { a -> blocks.indexOfFirst { it.id == a }.takeIf { it >= 0 }?.let { return it + HEAD } }
    route.block?.let { return it.coerceIn(0, blocks.lastIndex) + HEAD }
    val saved = app.store.value.place[page.id]?.v ?: return 0
    if (saved.block == 0) return 0
    if (saved.lang == lang.code) return saved.block.coerceIn(0, blocks.lastIndex) + HEAD
    // Переводы разбиты на блоки по-разному: считаем от ближайшего заголовка выше.
    val other = Library.loaded(page, if (lang == Lang.RU) Lang.EN else Lang.RU) ?: return (saved.block).coerceIn(0, blocks.lastIndex) + HEAD
    val here = blocks.indices.filter { blocks[it].t == "h" }
    val there = other.indices.filter { other[it].t == "h" }
    if (here.size != there.size) return (saved.block * blocks.size / other.size).coerceIn(0, blocks.lastIndex) + HEAD
    val n = there.indexOfLast { it <= saved.block }
    val from = if (n < 0) 0 else here[n]
    val to = here.getOrNull(n + 1) ?: blocks.size
    return (from + saved.block - if (n < 0) 0 else there[n]).coerceIn(from, to - 1) + HEAD
}

/** Честные оговорки о переводе. */
private fun translationNote(page: Page, lang: Lang, wanted: Lang): String? {
    val chapter = page.num?.substringBefore('.')?.toIntOrNull()
    return when {
        lang == Lang.EN && wanted == Lang.RU && chapter == 17 -> "Главу 17 об async и await на русский пока не перевели. Это официальный английский текст, вопросы и задания к нему — на русском."
        lang == Lang.EN && wanted == Lang.RU -> "Эту страницу пока не перевели. Это официальный английский текст."
        lang == Lang.RU && chapter in 18..21 -> "Перевод сделан с прошлой редакции книги, без главы 17, поэтому номера глав и листингов в тексте на единицу меньше. Свежая редакция — на английском."
        else -> null
    }
}

@Composable
private fun NoteField(app: App, page: Page) {
    var text by remember(page.id) { mutableStateOf(app.store.value.note(page.id)) }
    val saved by app.progress()
    // Заметку могли поправить на другом устройстве.
    LaunchedEffect(saved.notes[page.id]) { app.store.value.note(page.id).let { if (it != text) text = it } }
    Field(text, { text = it; app.store.setNote(page.id, it) }, "Что важно запомнить из этой темы", Modifier.fillMaxWidth(), single = false, minHeight = 88.dp)
}

@Composable
private fun PageOptions(app: App, page: Page) {
    val settings by app.settings.state.collectAsState()
    TextSizeRow(settings.textScale) { k -> app.settings.update { it.copy(textScale = k) } }
    Option("Язык книги") { Choice(listOf(Lang.RU to "Русский", Lang.EN to "English"), settings.lang, { v -> app.settings.update { it.copy(lang = v) } }) }
    Option("Тема") { ThemeChoice(app) }
    Btn("Открыть на doc.rust-lang.org", { app.device.openUrl(app.toc.url(page.id)) }, Modifier.fillMaxWidth(), Fill.OUTLINE, Icons.Globe)
}

@Composable
private fun Option(title: String, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Label(title, Look.type.small, color = Look.colors.secondary)
    content()
}

@Composable
fun ThemeChoice(app: App) {
    val settings by app.settings.state.collectAsState()
    Choice(listOf(Settings.Theme.AUTO to "Как в системе", Settings.Theme.LIGHT to "Светлая", Settings.Theme.DARK to "Тёмная"), settings.theme, { v -> app.settings.update { it.copy(theme = v) } })
}

@Composable
fun TextSizeRow(scale: Float, onChange: (Float) -> Unit) {
    val steps = listOf(0.85f, 0.92f, 1f, 1.1f, 1.2f, 1.35f, 1.5f)
    val at = steps.indices.minBy { kotlin.math.abs(steps[it] - scale) }
    val c = Look.colors
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Label("Размер текста", modifier = Modifier.weight(1f))
        @Composable
        fun step(sign: String, about: String, to: Int) = Box(
            Modifier.tap(to in steps.indices, about) { onChange(steps[to]) }.height(Look.size.small).background(c.card, Corner).border(1.dp, c.outline, Corner).padding(horizontal = 14.dp), Alignment.Center,
        ) { Label(sign, Look.type.strong, color = if (to in steps.indices) c.label else c.faint) }
        step("−", "Мельче", at - 1)
        Label("${(steps[at] * 100).toInt()}%", Look.type.small, color = c.secondary)
        step("+", "Крупнее", at + 1)
    }
}
