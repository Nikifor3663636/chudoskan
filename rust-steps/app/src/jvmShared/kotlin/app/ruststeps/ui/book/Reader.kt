package app.ruststeps.ui.book

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.ruststeps.App
import app.ruststeps.LocalApp
import app.ruststeps.core.Block
import app.ruststeps.core.Lang
import app.ruststeps.core.Page
import app.ruststeps.core.Place
import app.ruststeps.core.Settings
import app.ruststeps.progress
import app.ruststeps.ui.Route
import app.ruststeps.ui.TimerPill
import app.ruststeps.ui.kit.Btn
import app.ruststeps.ui.kit.Cell
import app.ruststeps.ui.kit.Field
import app.ruststeps.ui.kit.Fill
import app.ruststeps.ui.kit.Gap
import app.ruststeps.ui.kit.Group
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.LocalOverlay
import app.ruststeps.ui.kit.LocalTopInset
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.RoundBtn
import app.ruststeps.ui.kit.Screen
import app.ruststeps.ui.kit.Segments
import app.ruststeps.ui.kit.Spinner
import app.ruststeps.ui.kit.glass
import app.ruststeps.ui.kit.tap
import app.ruststeps.ui.practice.QuizCard
import app.ruststeps.ui.practice.TaskMark
import app.ruststeps.ui.practice.levelName
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Перед блоками страницы стоят заголовок и строка под ним. */
private const val HEAD = 2

/** «Глава 4 · раздел 2» и подобное. */
fun App.placeOf(page: Page): String {
    val chapter = toc.chapterOf(page.id)
    return when {
        page.num == null -> chapter?.takeIf { it != page }?.title(Lang.RU) ?: "Книга"
        page.num!!.first().isLetter() -> "Приложение ${page.num}"
        '.' in page.num!! -> "Глава ${page.num!!.substringBefore('.')} · раздел ${page.num!!.substringAfter('.')}"
        else -> "Глава ${page.num}"
    }
}

@Composable
fun Reader(route: Route.Read, onBack: (() -> Unit)?) {
    val app = LocalApp.current
    val page = app.toc.page(route.page) ?: app.toc.all.first()
    val settings by app.settings.state.collectAsState()
    val lang = Library.langOf(page, settings.lang)
    val blocks by produceState(Library.loaded(page, lang), page.id, lang) { value = Library.blocks(page, lang) }
    // Пока грузится другой язык, прежние блоки уже не годятся.
    val ready = blocks?.takeIf { it === Library.loaded(page, lang) }
    if (ready == null) {
        Box(Modifier.fillMaxSize().background(Look.colors.background), Alignment.Center) { Spinner() }
    } else {
        androidx.compose.runtime.key(page.id, lang) { Pages(app, page, lang, settings, ready, route, onBack) }
    }
}

@OptIn(FlowPreview::class)
@Composable
private fun Pages(app: App, page: Page, lang: Lang, settings: Settings, blocks: List<Block>, route: Route.Read, onBack: (() -> Unit)?) {
    val c = Look.colors
    val t = Look.type
    val overlay = LocalOverlay.current
    val scope = rememberCoroutineScope()
    val progress by app.progress()
    val list = rememberSaveable(saver = LazyListState.Saver) { LazyListState(startAt(app, page, lang, blocks, route)) }
    val tasks = remember(page) { app.practice.tasksOf(page.id) }
    val quiz = remember(page) { app.practice.quizOf(page.id) }
    val next = app.toc.next(page.id)
    val read = progress.isRead(page.id)

    LaunchedEffect(page.id) { app.store.open(page.id) }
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
    val done by remember(list, blocks) {
        derivedStateOf {
            val info = list.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            ((last - HEAD + 1f) / blocks.size).coerceIn(0f, 1f)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Screen(
            page.title(lang), state = list, eyebrow = app.placeOf(page), onBack = onBack, width = 700.dp, gap = 0.dp,
            actions = {
                if (page.has(Lang.RU) && page.has(Lang.EN)) Box(
                    Modifier.tap(about = "Язык: ${if (lang == Lang.RU) "русский" else "английский"}") {
                        app.settings.update { it.copy(lang = if (lang == Lang.RU) Lang.EN else Lang.RU) }
                    }.height(Look.size.round).glass(CircleShape).padding(horizontal = 14.dp),
                    Alignment.Center,
                ) { Label(if (lang == Lang.RU) "RU" else "EN", t.subhead.copy(fontWeight = FontWeight.SemiBold)) }
                val marked = progress.isMarked(page.id)
                RoundBtn(if (marked) Icons.BookmarkFill else Icons.Bookmark, if (marked) "Убрать закладку" else "Поставить закладку", {
                    app.store.setMark(page.id, !marked)
                    overlay.toast(if (marked) "Закладка убрана" else "Закладка поставлена", Icons.BookmarkFill)
                }, color = if (marked) c.accent else c.label)
                RoundBtn(Icons.TextSize, "Вид страницы", { overlay.sheet("Вид страницы") { ReadingOptions(app, page) } })
            },
            bottomHeight = 56.dp,
        ) {
            item("intro") { Intro(page, lang, settings.lang) }
            itemsIndexed(blocks, contentType = { _, b -> b.t }) { i, b -> BlockView(b, reading, first = i == 0 && b.t != "p") }
            if (quiz.isNotEmpty()) {
                item("quiz") {
                    Column(Modifier.padding(top = 48.dp)) {
                        Label("Проверьте себя", t.title2)
                        Label("Вопросы составлены для этого приложения — в самой книге их нет.", t.footnote, Modifier.padding(top = 4.dp, bottom = 4.dp), c.secondary)
                    }
                }
                itemsIndexed(quiz, { _, q -> q.id }) { i, q -> Box(Modifier.padding(top = 12.dp)) { QuizCard(q, i + 1, quiz.size) } }
            }
            if (tasks.isNotEmpty()) item("tasks") {
                Column(Modifier.padding(top = 48.dp)) {
                    Label("Практика", t.title2, Modifier.padding(bottom = 12.dp))
                    Group {
                        tasks.forEachIndexed { i, task ->
                            Cell(task.title, subtitle = levelName(task.level), leading = { TaskMark(progress, task) }, chevron = true, line = i < tasks.lastIndex) { app.nav.open(Route.Solve(task.id)) }
                        }
                    }
                }
            }
            item("note") {
                Column(Modifier.padding(top = 48.dp)) {
                    Label("Моя заметка", t.title2, Modifier.padding(bottom = 12.dp))
                    NoteField(app, page)
                }
            }
            item("next") {
                Column(Modifier.fillMaxWidth().padding(top = 36.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                    if (next != null) {
                        Label("Дальше: ${listOfNotNull(next.num, next.title(settings.lang)).joinToString(" ")}", t.subhead, color = c.secondary, align = androidx.compose.ui.text.style.TextAlign.Center)
                        Btn(if (read) "Следующий раздел" else "Прочитано, дальше", {
                            app.store.setRead(page.id, true)
                            app.nav.replace(Route.Read(next.id))
                        }, Modifier.fillMaxWidth())
                    }
                    Btn(if (read) "Снять отметку «прочитано»" else "Отметить прочитанным", { app.store.setRead(page.id, !read) }, kind = Fill.PLAIN, icon = if (read) null else Icons.Check, small = true)
                }
            }
        }
        // Полоса прочитанного под шапкой.
        Box(Modifier.align(Alignment.TopStart).padding(top = LocalTopInset.current).fillMaxWidth(done).height(2.dp).background(c.accent))
        if (!app.device.desktop) TimerPill(Modifier.align(Alignment.BottomCenter))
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

/** Строка под заголовком: время чтения и честные оговорки о переводе. */
@Composable
private fun Intro(page: Page, lang: Lang, wanted: Lang) {
    val c = Look.colors
    val t = Look.type
    Column(Modifier.padding(top = 6.dp, bottom = 20.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Timer, 14.dp, c.secondary)
            Label("Около ${page.minutes(lang)} мин", t.footnote, color = c.secondary)
        }
        val chapter = page.num?.substringBefore('.')?.toIntOrNull()
        val text = when {
            lang == Lang.EN && wanted == Lang.RU && chapter == 17 ->
                "Глава об async/await появилась в книге недавно, и перевода на русский пока нет. Здесь — официальный английский текст, а вопросы и задания к нему — на русском."
            lang == Lang.EN && wanted == Lang.RU -> "Эта страница ещё не переведена, поэтому показан официальный английский текст."
            lang == Lang.RU && chapter in 18..21 ->
                "Перевод сделан с прошлой редакции: в ней не было главы 17 об async, поэтому в тексте номера глав и листингов на единицу меньше. Самая свежая версия — на английском."
            else -> null
        }
        if (text != null) Row(Modifier.padding(top = 14.dp).clip(RoundedCornerShape(16.dp)).background(c.fill).padding(14.dp), Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Globe, 18.dp, c.secondary, Modifier.padding(top = 1.dp))
            Label(text, t.footnote, Modifier.weight(1f), c.secondary)
        }
    }
}

@Composable
private fun NoteField(app: App, page: Page) {
    var text by remember(page.id) { mutableStateOf(app.store.value.note(page.id)) }
    val saved by app.progress()
    // Заметку могли поправить на другом устройстве.
    LaunchedEffect(saved.notes[page.id]) { app.store.value.note(page.id).let { if (it != text) text = it } }
    Field(
        text, { text = it; app.store.setNote(page.id, it) }, "Что важно запомнить из этого раздела", Modifier.fillMaxWidth(), single = false,
        shape = RoundedCornerShape(18.dp), back = Look.colors.card, minHeight = 92.dp, style = Look.type.callout,
    )
}

@Composable
private fun ReadingOptions(app: App, page: Page) {
    val settings by app.settings.state.collectAsState()
    TextSizeRow(settings.textScale) { k -> app.settings.update { it.copy(textScale = k) } }
    Group("Язык книги") {
        Box(Modifier.padding(12.dp)) {
            Segments(listOf(Lang.RU to "Русский", Lang.EN to "English"), settings.lang, { v -> app.settings.update { it.copy(lang = v) } })
        }
    }
    Group("Оформление") {
        Box(Modifier.padding(12.dp)) {
            Segments(listOf(Settings.Theme.AUTO to "Как в системе", Settings.Theme.LIGHT to "Светлое", Settings.Theme.DARK to "Тёмное"), settings.theme, { v -> app.settings.update { it.copy(theme = v) } })
        }
    }
    Group { Cell("Открыть на doc.rust-lang.org", icon = Icons.Globe, iconColor = Look.colors.blue, line = false) { app.device.openUrl(app.toc.url(page.id)) } }
}

@Composable
fun TextSizeRow(scale: Float, onChange: (Float) -> Unit) {
    val steps = listOf(0.85f, 0.92f, 1f, 1.1f, 1.2f, 1.35f, 1.5f)
    val at = steps.indices.minBy { kotlin.math.abs(steps[it] - scale) }
    val c = Look.colors
    Group("Размер текста") {
        Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.weight(1f).tap(at > 0, "Мельче") { onChange(steps[at - 1]) }.height(42.dp).background(c.fill, CircleShape), Alignment.Center) { Label("А", Look.type.subhead.copy(fontWeight = FontWeight.SemiBold)) }
            Label("${(steps[at] * 100).toInt()} %", Look.type.subhead, color = c.secondary)
            Box(Modifier.weight(1f).tap(at < steps.lastIndex, "Крупнее") { onChange(steps[at + 1]) }.height(42.dp).background(c.fill, CircleShape), Alignment.Center) { Label("А", Look.type.title2) }
        }
    }
    Gap(0.dp)
}
