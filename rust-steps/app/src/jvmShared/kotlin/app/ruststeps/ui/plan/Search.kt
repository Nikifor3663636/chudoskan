package app.ruststeps.ui.plan

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.ruststeps.LocalApp
import app.ruststeps.core.Lang
import app.ruststeps.progress
import app.ruststeps.ui.Route
import app.ruststeps.ui.book.Library
import app.ruststeps.ui.kit.Card
import app.ruststeps.ui.kit.Empty
import app.ruststeps.ui.kit.Field
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Screen
import app.ruststeps.ui.kit.Spinner
import app.ruststeps.ui.plural
import app.ruststeps.ui.topic.name
import kotlinx.coroutines.delay

@Composable
fun SearchScreen(onBack: () -> Unit) {
    val app = LocalApp.current
    val settings by app.settings.state.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf(Library.found(query, settings.lang)) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    LaunchedEffect(query, settings.lang) {
        if (query.trim().length < 2) { found = null; return@LaunchedEffect }
        found = Library.found(query, settings.lang) ?: run {
            delay(220)
            Library.search(app.toc, query, settings.lang)
        }
    }
    Screen("Поиск по книге", onBack = onBack) {
        item("field") { Field(query, { query = it }, "Слово или фраза", Modifier.fillMaxWidth().padding(bottom = 8.dp).focusRequester(focus), Icons.Search) }
        val list = found
        if (query.trim().length < 2) return@Screen
        when {
            list == null -> item { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { Spinner() } }
            list.isEmpty() -> item { Empty("Ничего не найдено", "Поиск идёт по языку книги, выбранному в настройках: сейчас ${if (settings.lang == Lang.RU) "русский" else "английский"}.") }
            else -> {
                item("count") { Label(if (list.size >= 80) "Показаны первые совпадения" else plural(list.size, "совпадение", "совпадения", "совпадений"), Look.type.small, color = Look.colors.secondary) }
                items(list) { f -> FoundCard(f, settings.lang) { app.nav.open(Route.Read(f.page.id, block = f.block)) } }
            }
        }
    }
}

@Composable
private fun FoundCard(f: Library.Found, lang: Lang, onClick: () -> Unit) {
    val c = Look.colors
    val t = Look.type
    Card(padding = 16.dp, onClick = onClick) {
        Label(f.page.name(lang), if (f.block == null) t.text else t.small, color = if (f.block == null) c.label else c.secondary, maxLines = 2)
        if (f.block != null) Label(
            buildAnnotatedString {
                val from = f.at.first.coerceIn(0, f.text.length)
                val to = (f.at.last + 1).coerceIn(from, f.text.length)
                append(f.text.substring(0, from))
                withStyle(SpanStyle(color = c.blue.ink, fontWeight = FontWeight.Medium)) { append(f.text.substring(from, to)) }
                append(f.text.substring(to))
            }, t.text, Modifier.padding(top = 4.dp), maxLines = 3,
        )
    }
}

/** Все закладки и заметки. */
@Composable
fun SavedScreen(onBack: () -> Unit) {
    val app = LocalApp.current
    val c = Look.colors
    val t = Look.type
    val progress by app.progress()
    val settings by app.settings.state.collectAsState()
    val marks = app.toc.all.filter { progress.isMarked(it.id) }
    val notes = app.toc.all.filter { progress.note(it.id).isNotBlank() }
    Screen("Закладки и заметки", onBack = onBack) {
        if (marks.isEmpty() && notes.isEmpty()) item { Empty("Закладок и заметок нет", "Закладка ставится под заголовком темы, заметка пишется в её конце.") }
        if (marks.isNotEmpty()) item("marks") { Label("Закладки", t.section, Modifier.padding(bottom = 4.dp)) }
        items(marks, { "mark/${it.id}" }) { p ->
            Card(padding = 16.dp, onClick = { app.nav.open(Route.Read(p.id)) }) { Label(p.name(settings.lang)) }
        }
        if (notes.isNotEmpty()) item("notes") { Label("Заметки", t.section, Modifier.padding(top = if (marks.isEmpty()) 0.dp else 24.dp, bottom = 4.dp)) }
        items(notes, { "note/${it.id}" }) { p ->
            Card(padding = 16.dp, onClick = { app.nav.open(Route.Read(p.id)) }) {
                Label(p.name(settings.lang), t.small, color = c.secondary)
                Label(progress.note(p.id), modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}
