package app.ruststeps.ui.book

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.ruststeps.LocalApp
import app.ruststeps.core.Lang
import app.ruststeps.core.Page
import app.ruststeps.core.Progress
import app.ruststeps.core.Stats
import app.ruststeps.progress
import app.ruststeps.ui.Route
import app.ruststeps.ui.kit.Cell
import app.ruststeps.ui.kit.Empty
import app.ruststeps.ui.kit.Field
import app.ruststeps.ui.kit.Group
import app.ruststeps.ui.kit.Hairline
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Ring
import app.ruststeps.ui.kit.Screen
import app.ruststeps.ui.kit.Spinner
import app.ruststeps.ui.kit.rowTap
import app.ruststeps.ui.plural
import kotlinx.coroutines.delay

/** Оглавление с поиском. На широком экране стоит рядом со страницей ([beside]), [selected] — открытая страница. */
@Composable
fun BookScreen(selected: String?, beside: Boolean, open: (Route) -> Unit) {
    val app = LocalApp.current
    val progress by app.progress()
    val settings by app.settings.state.collectAsState()
    val current = selected ?: progress.last?.v
    var opened by rememberSaveable { mutableStateOf(app.toc.chapterOf(current ?: "")?.id ?: app.toc.chapters.first { it.pages.isNotEmpty() }.id) }
    LaunchedEffect(selected) { selected?.let { app.toc.chapterOf(it) }?.let { opened = it.id } }
    var query by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Library.Found>?>(null) }
    LaunchedEffect(query, settings.lang) {
        if (query.trim().length < 2) { found = null; return@LaunchedEffect }
        delay(220)
        found = Library.search(app.toc, query, settings.lang)
    }
    val numbered = app.toc.chapters.filter { it.pages.isNotEmpty() || it.num != null }
    val saved = progress.marks.values.count { it.v } + progress.notes.values.count { it.v.isNotBlank() }
    // Рядом со страницей оглавление открывается на текущей главе: перед ней заголовок, поиск, закладки и вступление.
    val at = remember { if (!beside) 0 else numbered.indexOfFirst { it.id == opened }.let { if (it < 2) 0 else it - 1 + 3 + (if (saved > 0) 1 else 0) } }
    Screen("Книга", plain = true, state = rememberLazyListState(at), gap = 14.dp) {
        item("search") { Field(query, { query = it }, "Поиск по книге", Modifier.fillMaxWidth(), Icons.Search) }
        if (query.trim().length >= 2) {
            val list = found
            when {
                list == null -> item { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { Spinner() } }
                list.isEmpty() -> item { Empty(Icons.Search, "Ничего не нашлось", "Попробуйте другое слово или переключите язык книги: поиск идёт по выбранному языку.") }
                else -> item {
                    Group("Найдено: ${if (list.size >= 80) "больше 80 мест" else plural(list.size, "место", "места", "мест")}") {
                        list.forEachIndexed { i, f -> FoundRow(f, settings.lang, i < list.lastIndex) { open(Route.Read(f.page.id, block = f.block)) } }
                    }
                }
            }
            return@Screen
        }
        if (saved > 0) item("saved") {
            Group { Cell("Закладки и заметки", value = "$saved", icon = Icons.BookmarkFill, chevron = true, line = false) { open(Route.Saved) } }
        }
        items(app.toc.chapters.filter { it.pages.isEmpty() && it.num == null }.chunked(3), { "head" }) { pages ->
            Group { pages.forEachIndexed { i, p -> PageRow(p, settings.lang, progress, p.id == current, i < pages.lastIndex) { open(Route.Read(p.id)) } } }
        }
        items(numbered, { it.id }) { chapter ->
            Group {
                ChapterRow(chapter, settings.lang, Stats.chapter(progress, chapter, app.practice), opened == chapter.id) {
                    if (chapter.pages.isEmpty()) open(Route.Read(chapter.id)) else opened = if (opened == chapter.id) "" else chapter.id
                }
                AnimatedVisibility(opened == chapter.id && chapter.pages.isNotEmpty()) {
                    Column {
                        Hairline(inset = 16.dp)
                        PageRow(chapter, settings.lang, progress, chapter.id == current, true, "Вступление") { open(Route.Read(chapter.id)) }
                        chapter.pages.forEachIndexed { i, p -> PageRow(p, settings.lang, progress, p.id == current, i < chapter.pages.lastIndex) { open(Route.Read(p.id)) } }
                    }
                }
            }
        }
        item("source") {
            Label(
                "The Rust Programming Language — официальная книга о Rust. Английский текст от ${app.toc.en.substringAfter(' ')}, перевод сообщества rust-lang-ru от ${app.toc.ru.substringAfter(' ')}.",
                Look.type.footnote, Modifier.padding(horizontal = 16.dp), Look.colors.secondary,
            )
        }
    }
}

@Composable
private fun ChapterRow(chapter: Page, lang: Lang, value: Float, open: Boolean, onClick: () -> Unit) {
    val c = Look.colors
    val t = Look.type
    Row(Modifier.fillMaxWidth().rowTap(onClick = onClick).padding(14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Ring(value, size = 40.dp, stroke = 3.5.dp, color = if (value >= 1f) c.green else c.accent) {
            if (value >= 1f) Icon(Icons.Check, 18.dp, c.green) else Label(chapter.num ?: "Aa", t.subhead.copy(fontWeight = FontWeight.Bold))
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Label(chapter.title(lang), t.headline)
            val count = chapter.pages.size + 1
            Label("${plural(count, "раздел", "раздела", "разделов")} · ${(listOf(chapter) + chapter.pages).sumOf { it.minutes(Library.langOf(it, lang)) }} мин", t.footnote, color = c.secondary)
        }
        if (chapter.pages.isNotEmpty()) {
            val turn by animateFloatAsState(if (open) 0f else -90f)
            Icon(Icons.Down, 14.dp, c.tertiary, Modifier.rotate(turn))
        } else Icon(Icons.Forward, 14.dp, c.tertiary)
    }
}

@Composable
private fun PageRow(page: Page, lang: Lang, progress: Progress, current: Boolean, line: Boolean, title: String? = null, onClick: () -> Unit) {
    val c = Look.colors
    val read = progress.isRead(page.id)
    Cell(
        title ?: page.title(lang), selected = current, line = line, onClick = onClick,
        leading = {
            Box(Modifier.width(30.dp), Alignment.Center) {
                when {
                    read -> Icon(Icons.CheckCircle, 20.dp, c.green)
                    current -> Box(Modifier.size(9.dp).background(c.accent, CircleShape))
                    title == null && page.num != null -> Label(page.num!!, Look.type.footnote.copy(fontWeight = FontWeight.Medium), color = c.secondary, maxLines = 1)
                    else -> Box(Modifier.size(5.dp).background(c.tertiary, CircleShape))
                }
            }
        },
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (progress.note(page.id).isNotBlank()) Icon(Icons.Note, 14.dp, c.secondary, about = "Есть заметка")
                if (progress.isMarked(page.id)) Icon(Icons.BookmarkFill, 14.dp, c.accent, about = "Есть закладка")
                Label("${page.minutes(Library.langOf(page, lang))} мин", Look.type.footnote, color = c.secondary)
            }
        },
    )
}

@Composable
private fun FoundRow(f: Library.Found, lang: Lang, line: Boolean, onClick: () -> Unit) {
    val c = Look.colors
    Box(Modifier.rowTap(onClick = onClick)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp).heightIn(min = 24.dp), Arrangement.spacedBy(3.dp)) {
            Label(listOfNotNull(f.page.num, f.page.title(lang)).joinToString(" "), Look.type.subhead.copy(fontWeight = FontWeight.SemiBold), color = if (f.block == null) c.label else c.secondary, maxLines = 1)
            if (f.block != null) Label(buildAnnotatedString {
                append(f.text.substring(0, f.at.first.coerceIn(0, f.text.length)))
                withStyle(SpanStyle(color = c.accent, fontWeight = FontWeight.SemiBold)) { append(f.text.substring(f.at.first, (f.at.last + 1).coerceAtMost(f.text.length))) }
                append(f.text.substring((f.at.last + 1).coerceAtMost(f.text.length)))
            }, Look.type.subhead, maxLines = 3)
        }
        if (line) Hairline(Modifier.align(Alignment.BottomCenter), 16.dp)
    }
}

/** Все закладки и заметки. */
@Composable
fun SavedScreen(onBack: () -> Unit, open: (Route) -> Unit) {
    val app = LocalApp.current
    val progress by app.progress()
    val settings by app.settings.state.collectAsState()
    val marks = app.toc.all.filter { progress.isMarked(it.id) }
    val notes = app.toc.all.filter { progress.note(it.id).isNotBlank() }
    Screen("Закладки и заметки", onBack = onBack) {
        if (marks.isEmpty() && notes.isEmpty()) item { Empty(Icons.Bookmark, "Пока пусто", "Ставьте закладки и пишите заметки прямо на страницах книги.") }
        if (marks.isNotEmpty()) item {
            Group("Закладки") {
                marks.forEachIndexed { i, p ->
                    Cell(p.title(settings.lang), subtitle = app.placeOf(p), icon = Icons.BookmarkFill, chevron = true, line = i < marks.lastIndex) { open(Route.Read(p.id)) }
                }
            }
        }
        if (notes.isNotEmpty()) item { Label("Заметки", Look.type.subhead.copy(fontWeight = FontWeight.SemiBold), Modifier.padding(start = 16.dp), Look.colors.secondary) }
        items(notes) { p ->
            Column(Modifier.fillMaxWidth().rowTap(shape = RoundedCornerShape(Look.size.corner)) { open(Route.Read(p.id)) }.background(Look.colors.card).padding(16.dp), Arrangement.spacedBy(6.dp)) {
                Label(progress.note(p.id), Look.type.callout)
                Label(listOfNotNull(p.num, p.title(settings.lang)).joinToString(" "), Look.type.footnote, color = Look.colors.secondary, maxLines = 1)
            }
        }
    }
}
