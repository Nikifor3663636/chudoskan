package app.ruststeps.ui.plan

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.ruststeps.App
import app.ruststeps.LocalApp
import app.ruststeps.core.Lang
import app.ruststeps.core.Page
import app.ruststeps.core.Progress
import app.ruststeps.core.Stats
import app.ruststeps.core.Step
import app.ruststeps.progress
import app.ruststeps.ui.Route
import app.ruststeps.ui.Tab
import app.ruststeps.ui.duration
import app.ruststeps.ui.kit.Badge
import app.ruststeps.ui.kit.Btn
import app.ruststeps.ui.kit.Card
import app.ruststeps.ui.kit.Cell
import app.ruststeps.ui.kit.Fact
import app.ruststeps.ui.kit.Fill
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.IconBtn
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Meter
import app.ruststeps.ui.kit.Push
import app.ruststeps.ui.kit.Screen
import app.ruststeps.ui.kit.TopicCard
import app.ruststeps.ui.kit.card
import app.ruststeps.ui.openTopic
import app.ruststeps.ui.percent
import app.ruststeps.ui.topic.name

/** Раздел плана: глава со своими темами. */
class Section(val id: String, private val chapter: Page?, val pages: List<Page>) {
    fun title(lang: Lang) = chapter?.name(lang) ?: "Вступление"

    /** Сама страница главы — короткое вступление, поэтому её название раздел не повторяет. */
    fun title(page: Page, lang: Lang) = if (page == chapter && pages.size > 1) "Вступление к главе" else page.name(lang)
}

/** Титульный лист, предисловие и введение — без номеров, поэтому собраны в один раздел. */
val App.sections: List<Section> get() {
    val (front, chapters) = toc.chapters.partition { it.num == null && it.pages.isEmpty() }
    return listOf(Section("front", null, front)) + chapters.map { Section(it.id, it, listOf(it) + it.pages) }
}

@Composable
fun PlanScreen() {
    val app = LocalApp.current
    val progress by app.progress()
    val settings by app.settings.state.collectAsState()
    val all = remember(app) { app.sections }
    val current = Stats.nextTopic(progress, app.toc, app.practice)
    val home = all.indexOfFirst { current in it.pages }
    var opened by rememberSaveable { mutableStateOf(all.getOrNull(home)?.id) }
    // Разделы до текущего свёрнуты в одну строку, чтобы он был сразу на виду.
    var earlier by rememberSaveable { mutableStateOf(home <= 1) }
    Screen(
        Tab.PLAN.title, about = "по книге: The Rust Programming Language", width = 760.dp, aside = { Aside(app) },
        actions = {
            IconBtn(Icons.Search, "Поиск по книге", { app.nav.open(Route.Search) })
            IconBtn(Icons.Bookmark, "Закладки и заметки", { app.nav.open(Route.Saved) })
        },
    ) {
        if (!earlier) item("earlier") {
            Btn("Показать предыдущие разделы: $home", { earlier = true }, Modifier.fillMaxWidth().padding(bottom = 4.dp), Fill.OUTLINE, small = true)
        }
        for (s in if (earlier) all else all.drop(home)) {
            val open = opened == s.id
            item(s.id) { SectionCard(app, s, progress, settings.lang, open, current in s.pages) { opened = if (open) null else s.id } }
            if (open) items(s.pages, { "${s.id}/${it.id}" }) { page -> Topic(app, page, progress, settings.lang, page == current, s.title(page, settings.lang)) }
        }
        item("source") {
            Label(
                "Официальный текст от ${app.toc.en.substringAfter(' ')}, перевод сообщества rust-lang-ru от ${app.toc.ru.substringAfter(' ')}.",
                Look.type.caption, Modifier.padding(top = 12.dp), Look.colors.secondary,
            )
        }
    }
}

@Composable
private fun SectionCard(app: App, s: Section, progress: Progress, lang: Lang, open: Boolean, current: Boolean, onClick: () -> Unit) {
    val c = Look.colors
    val done = s.pages.count { Stats.isComplete(progress, it, app.practice) }
    val left = Stats.minutesLeft(progress, s.pages, app.practice, lang)
    val turn by animateFloatAsState(if (open) 180f else 0f)
    Card(onClick = onClick) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Label(s.title(lang), Look.type.section, Modifier.weight(1f).semantics { heading() })
            Icon(Icons.Down, 16.dp, c.secondary, Modifier.rotate(turn), if (open) "Свернуть" else "Развернуть")
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Fact(Icons.Topics, "$done / ${s.pages.size}")
            if (left > 0) Fact(Icons.Clock, duration(left * 60)) else Fact(Icons.Check, "Пройдено", color = c.green.ink)
            Push()
            if (current) Badge("сейчас", c.blue)
        }
    }
}

@Composable
private fun Topic(app: App, page: Page, progress: Progress, lang: Lang, current: Boolean, title: String) {
    val c = Look.colors
    val share = Stats.share(progress, listOf(page), app.practice)
    val steps = app.practice.steps(page.id)
    TopicCard(title, share, current = current, badges = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (share > 0f && share < 1f) Badge("${percent(share)}%", c.green)
            if (steps.any { it is Step.Code }) Badge("IDE", c.violet)
            Label(duration(steps.sumOf { Stats.minutes(it, page, lang) } * 60), Look.type.caption, color = c.tertiary)
            if (progress.isMarked(page.id)) Icon(Icons.BookmarkFill, 14.dp, c.blue.solid, about = "Есть закладка")
            if (progress.note(page.id).isNotBlank()) Icon(Icons.Note, 14.dp, c.secondary, about = "Есть заметка")
        }
    }) { app.openTopic(page) }
}

/** Справа от плана в широком окне: сколько пройдено и быстрые переходы. */
@Composable
private fun Aside(app: App) {
    val t = Look.type
    val c = Look.colors
    val progress by app.progress()
    val settings by app.settings.state.collectAsState()
    val pages = app.toc.all
    val share = Stats.share(progress, pages, app.practice)
    val saved = progress.marks.values.count { it.v } + progress.notes.values.count { it.v.isNotBlank() }
    Card {
        Label("Пройдено ${percent(share)}%", t.section)
        Meter(share, Modifier.padding(top = 12.dp, bottom = 16.dp), tone = if (share >= 1f) c.green else c.blue)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Fact(Icons.Topics, "${pages.count { Stats.isComplete(progress, it, app.practice) }} из ${pages.size} тем")
            Fact(Icons.Code, "${Stats.solved(progress, app.practice)} из ${app.practice.tasks.size} заданий")
            Fact(Icons.Clock, "Осталось ${duration(Stats.minutesLeft(progress, pages, app.practice, settings.lang) * 60)}")
        }
    }
    Column(Modifier.card()) {
        Cell("Поиск по книге", icon = Icons.Search) { app.nav.open(Route.Search) }
        Cell("Закладки и заметки", icon = Icons.Bookmark, value = if (saved > 0) "$saved" else null, line = false) { app.nav.open(Route.Saved) }
    }
}
