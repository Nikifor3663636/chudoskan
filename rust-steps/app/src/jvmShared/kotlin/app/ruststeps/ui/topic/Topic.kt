package app.ruststeps.ui.topic

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.ruststeps.App
import app.ruststeps.LocalApp
import app.ruststeps.core.Lang
import app.ruststeps.core.Page
import app.ruststeps.core.Stats
import app.ruststeps.core.Step
import app.ruststeps.progress
import app.ruststeps.ui.Route
import app.ruststeps.ui.Tab
import app.ruststeps.ui.TimeChip
import app.ruststeps.ui.kit.BAR
import app.ruststeps.ui.kit.Corner
import app.ruststeps.ui.kit.Gap
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.IconBtn
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Line
import app.ruststeps.ui.kit.LocalWide
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Ring
import app.ruststeps.ui.kit.Toolbar
import app.ruststeps.ui.kit.tap
import app.ruststeps.ui.plan.Section
import app.ruststeps.ui.plan.sections
import app.ruststeps.ui.route

/** «4.1. Что такое владение?» */
fun Page.name(lang: Lang) = listOfNotNull(num?.let { "$it." }, title(lang)).joinToString(" ")

private val Step.icon: ImageVector get() = when (this) {
    is Step.Theory -> Icons.Book
    is Step.Quiz -> Icons.Question
    is Step.Code -> Icons.Code
}

private val Step.kind get() = when (this) {
    is Step.Theory -> "теория"
    is Step.Quiz -> "вопрос"
    is Step.Code -> "задание"
}

/** Куда идти после шага. */
class Ahead(val text: String, val open: () -> Unit)

/** Непройденный шаг той же темы, а если их нет — следующая тема. Задание, открытое из «Практики», ведёт к следующему заданию. */
fun App.ahead(step: Step): Ahead? {
    val p = store.value
    if (step is Step.Code && nav.tab == Tab.PRACTICE) {
        val at = practice.tasks.indexOf(step.task)
        val task = (practice.tasks.drop(at + 1) + practice.tasks.take(at)).firstOrNull { !p.isDone(it.id) } ?: return null
        return Ahead("Следующее задание") { nav.replace(Route.Solve(task.id)) }
    }
    val steps = practice.steps(step.page)
    val at = steps.indexOf(step)
    (steps.drop(at + 1) + steps.take(at)).firstOrNull { !Stats.done(p, it) }?.let { return Ahead("Продолжить") { nav.replace(it.route, true) } }
    return toc.next(step.page)?.let { Ahead("Следующая тема") { nav.replace(Stats.nextStep(store.value, it, practice).route) } }
}

/** Общая рамка шагов темы: название, полоса шагов, счётчик времени; в широком окне слева — темы главы. */
@Composable
fun TopicFrame(step: Step, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}, content: @Composable BoxScope.() -> Unit) {
    val app = LocalApp.current
    val c = Look.colors
    val t = Look.type
    val settings by app.settings.state.collectAsState()
    val page = app.toc.page(step.page) ?: return
    val steps = app.practice.steps(page.id)
    val at = steps.indexOf(step)
    // Задание, открытое из «Практики», место в книге не сдвигает.
    LaunchedEffect(page.id) { if (app.nav.tab == Tab.PLAN) app.store.open(page.id) }

    if (!LocalWide.current) Column(Modifier.fillMaxSize().background(c.card)) {
        Toolbar(back = c.card) {
            IconBtn(Icons.Back, "Назад", onBack, Modifier.padding(start = 6.dp, end = 2.dp))
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Label(page.name(settings.lang), t.strong, maxLines = 1)
                Label("Шаг ${at + 1} из ${steps.size}", t.caption, color = c.secondary)
            }
            TimeChip()
            actions()
            Gap(8.dp)
        }
        Segments(app, steps, at)
        Line()
        Box(Modifier.weight(1f), content = content)
    } else Column(Modifier.fillMaxSize().background(c.card)) {
        val chapter = app.toc.chapterOf(page.id)
        val section = remember(page.id) { app.sections.first { page in it.pages } }
        Row(Modifier.fillMaxWidth().height(BAR - 1.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            IconBtn(Icons.Back, "Назад", onBack)
            Row(Modifier.weight(1f).padding(end = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                if (chapter != null && chapter != page) {
                    Label(chapter.num?.toIntOrNull()?.let { "Глава $it" } ?: chapter.title(settings.lang), t.small, color = c.secondary, maxLines = 1)
                    Icon(Icons.Next, 10.dp, c.tertiary)
                }
                Label(page.name(settings.lang), t.strong, Modifier.weight(1f), maxLines = 1)
            }
            Pills(app, steps, at)
            Gap(12.dp)
            actions()
        }
        Line()
        BoxWithConstraints(Modifier.weight(1f)) {
            val outline = maxWidth >= 1120.dp && step !is Step.Code && section.pages.size > 1
            Row(Modifier.fillMaxSize()) {
                if (outline) {
                    Outline(app, section, page, settings.lang)
                    Box(Modifier.width(1.dp).fillMaxHeight().background(c.border))
                }
                Box(Modifier.weight(1f).fillMaxHeight(), content = content)
            }
        }
    }
}

@Composable
private fun App.tellStep(steps: List<Step>, i: Int): Pair<Boolean, String> {
    val p by progress()
    val done = Stats.done(p, steps[i])
    return done to "Шаг ${i + 1}: ${steps[i].kind}${if (done) ", пройден" else ""}"
}

/** Полоса шагов на телефоне: зелёные пройдены, синий — текущий. */
@Composable
private fun Segments(app: App, steps: List<Step>, at: Int) {
    val c = Look.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = Look.size.margin), Arrangement.spacedBy(4.dp)) {
        steps.forEachIndexed { i, step ->
            val (done, about) = app.tellStep(steps, i)
            Box(Modifier.weight(1f).tap(about = about) { if (i != at) app.nav.replace(step.route, true) }.height(16.dp), Alignment.TopCenter) {
                Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(4.dp).background(if (i == at) c.blue.solid else if (done) c.green.solid else c.border, CircleShape))
            }
        }
    }
}

/** Шаги темы кнопками — для широкого окна. */
@Composable
private fun Pills(app: App, steps: List<Step>, at: Int) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    val c = Look.colors
    steps.forEachIndexed { i, step ->
        val (done, about) = app.tellStep(steps, i)
        val on = i == at
        Box(
            Modifier.tap(about = about) { if (!on) app.nav.replace(step.route, true) }.size(32.dp).background(if (on) c.blue.button else if (done) c.green.tint else c.card, Corner)
                .then(if (on || done) Modifier else Modifier.border(1.dp, c.outline, Corner)),
            Alignment.Center,
        ) { Icon(step.icon, 16.dp, if (on) Color.White else if (done) c.green.ink else c.tertiary) }
    }
}

/** Темы текущей главы. */
@Composable
private fun Outline(app: App, section: Section, current: Page, lang: Lang) {
    val c = Look.colors
    val t = Look.type
    val progress by app.progress()
    Box(Modifier.width(280.dp).fillMaxHeight().background(c.background)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp, 20.dp)) {
            item {
                Label(section.title(lang), t.strong, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp).semantics { heading() })
            }
            items(section.pages, { it.id }) { page ->
                val on = page == current
                Row(
                    Modifier.tap { if (!on) app.nav.replace(Stats.nextStep(app.store.value, page, app.practice).route) }.fillMaxWidth().background(if (on) c.blue.tint else Color.Transparent, Corner)
                        .heightIn(min = 40.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
                ) {
                    TopicMark(Stats.share(progress, listOf(page), app.practice))
                    Label(section.title(page, lang), t.small, Modifier.weight(1f), if (on) c.blue.ink else c.secondary)
                }
            }
        }
    }
}

/** Пройдена тема, начата или ещё нет. */
@Composable
fun TopicMark(share: Float) = Box(Modifier.size(16.dp), Alignment.Center) {
    if (share >= 1f) Icon(Icons.Check, 16.dp, Look.colors.green.solid, about = "Пройдено") else Ring(share, 14.dp, 2.dp, Look.colors.green)
}
