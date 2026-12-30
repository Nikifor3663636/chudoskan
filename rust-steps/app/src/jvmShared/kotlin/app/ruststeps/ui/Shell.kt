package app.ruststeps.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.ruststeps.App
import app.ruststeps.LocalApp
import app.ruststeps.core.Settings
import app.ruststeps.core.TimeTracker
import app.ruststeps.progress
import app.ruststeps.ui.book.BookScreen
import app.ruststeps.ui.book.Reader
import app.ruststeps.ui.book.SavedScreen
import app.ruststeps.ui.kit.Empty
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.LocalBottomBar
import app.ruststeps.ui.kit.LocalHaze
import app.ruststeps.ui.kit.LocalOverlay
import app.ruststeps.ui.kit.LocalTopInset
import app.ruststeps.ui.kit.LocalWindowButtons
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.OverlayHost
import app.ruststeps.ui.kit.Ring
import app.ruststeps.ui.kit.glass
import app.ruststeps.ui.kit.rowTap
import app.ruststeps.ui.kit.tap
import app.ruststeps.ui.practice.PracticeScreen
import app.ruststeps.ui.practice.TaskScreen
import app.ruststeps.ui.progress.ProgressScreen
import app.ruststeps.ui.settings.AboutScreen
import app.ruststeps.ui.settings.SettingsScreen
import app.ruststeps.ui.today.TodayScreen
import dev.chrisbanes.haze.rememberHazeState

/** Что показано на экране: вкладка и верхний экран её стопки. */
private data class Shown(val tab: Tab, val entry: Nav.Entry?) {
    val key = "${tab.name}/${entry?.id ?: 0}"
}

private val iosEase = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1f)

@Composable
fun Root(app: App) {
    val settings by app.settings.state.collectAsState()
    val dark = when (settings.theme) {
        Settings.Theme.AUTO -> isSystemInDarkTheme()
        Settings.Theme.LIGHT -> false
        Settings.Theme.DARK -> true
    }
    Look(app.device.desktop, dark) {
        CompositionLocalProvider(LocalApp provides app, LocalOverlay provides app.overlay, LocalHaze provides rememberHazeState()) {
            val nav = app.nav
            val route = nav.top?.route
            LaunchedEffect(route) {
                app.tracker.kind = when (route) {
                    is Route.Read -> TimeTracker.Kind.READ
                    is Route.Solve -> TimeTracker.Kind.PRACTICE
                    else -> null
                }
                app.tracker.touch()
            }
            app.device.OnBack(app.overlay.open || nav.canBack) { if (!app.overlay.back()) nav.back() }
            BoxWithConstraints(
                Modifier.fillMaxSize().background(Look.colors.background)
                    .onPreviewKeyEvent { app.tracker.touch(); false }
                    .pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); app.tracker.touch() } } },
            ) {
                val buttons = LocalWindowButtons.current
                if (maxWidth >= 800.dp) Row(Modifier.fillMaxSize()) {
                    Sidebar(app)
                    Stage(app, true, Modifier.weight(1f))
                } else CompositionLocalProvider(LocalTopInset provides if (buttons != null) 34.dp else 0.dp) {
                    val rooted = nav.stack.isEmpty()
                    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    CompositionLocalProvider(LocalBottomBar provides if (rooted) 78.dp + inset else inset) { Stage(app, false, Modifier) }
                    TabBar(app, rooted, Modifier.align(Alignment.BottomCenter))
                }
                OverlayHost(app.overlay)
                // Поверх всего: окно можно закрыть и при открытом листе.
                if (buttons != null) Box(Modifier.padding(start = 14.dp, top = 14.dp)) { buttons() }
            }
        }
    }
}

@Composable
private fun Stage(app: App, wide: Boolean, modifier: Modifier) {
    val nav = app.nav
    val holder = rememberSaveableStateHolder()
    // На широком экране книга — это оглавление и страница рядом, а не два экрана подряд.
    val split = wide && nav.tab == Tab.BOOK && nav.top?.route !is Route.Saved
    Row(modifier.fillMaxSize()) {
        if (split) {
            Box(Modifier.width(330.dp).fillMaxHeight()) {
                holder.SaveableStateProvider("contents") {
                    BookScreen((nav.top?.route as? Route.Read)?.page, true) { r -> if (r is Route.Read) { nav.select(Tab.BOOK); nav.open(r) } else nav.open(r) }
                }
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(Look.colors.separator))
        }
        AnimatedContent(
            Shown(nav.tab, nav.top), Modifier.weight(1f), contentKey = { it.key },
            transitionSpec = { if (wide || nav.direction == 0) fade() else slide(nav.direction) },
        ) { shown ->
            holder.SaveableStateProvider(shown.key) {
                Box(Modifier.fillMaxSize().background(Look.colors.background)) { ScreenOf(app, shown, split) }
            }
        }
    }
}

private fun fade() = ContentTransform(fadeIn(tween(170)), fadeOut(tween(110)), sizeTransform = null)

/** Новый экран выезжает справа поверх прежнего, прежний немного отъезжает — как в iOS. */
private fun slide(direction: Int): ContentTransform {
    val spec = tween<IntOffset>(380, easing = iosEase)
    return if (direction > 0) ContentTransform(slideInHorizontally(spec) { it }, slideOutHorizontally(spec) { -it / 4 }, 1f, null)
    else ContentTransform(slideInHorizontally(spec) { -it / 4 }, slideOutHorizontally(spec) { it }, -1f, null)
}

@Composable
private fun ScreenOf(app: App, shown: Shown, split: Boolean) {
    val nav = app.nav
    val back: () -> Unit = { nav.back() }
    when (val r = shown.entry?.route) {
        is Route.Read -> Reader(r, if (split && nav.stack.size <= 1) null else back)
        is Route.Solve -> TaskScreen(r.task, back)
        Route.Saved -> SavedScreen(back) { nav.open(it) }
        Route.About -> AboutScreen(back)
        null -> when (shown.tab) {
            Tab.TODAY -> TodayScreen()
            Tab.BOOK -> if (split) {
                // Справа сразу открываем место, где остановились.
                val page = remember { app.toc.page(app.store.value.last?.v ?: "") ?: app.toc.all.first() }
                LaunchedEffect(Unit) { nav.open(Route.Read(page.id)) }
                Empty(Icons.Book, "Выберите раздел", "Оглавление — слева.")
            } else BookScreen(null, false) { nav.open(it) }
            Tab.PRACTICE -> PracticeScreen { nav.open(it) }
            Tab.PROGRESS -> ProgressScreen()
            Tab.SETTINGS -> SettingsScreen()
        }
    }
}

/** Плавающая «стеклянная» панель вкладок; на вложенных экранах прячется. */
@Composable
private fun TabBar(app: App, visible: Boolean, modifier: Modifier) {
    val c = Look.colors
    val nav = app.nav
    AnimatedVisibility(visible, modifier, enter = slideInVertically(tween(300, easing = iosEase)) { it } + fadeIn(), exit = slideOutVertically(tween(220)) { it } + fadeOut()) {
        Box(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(0f to c.background.copy(alpha = 0f), 1f to c.background.copy(alpha = 0.92f)))
                .padding(WindowInsets.navigationBars.asPaddingValues()).padding(top = 18.dp, bottom = 10.dp),
            Alignment.Center,
        ) {
            Row(Modifier.padding(horizontal = 14.dp).widthIn(max = 460.dp).height(62.dp).glass(CircleShape).padding(4.dp)) {
                for (tab in Tab.entries) {
                    val on = nav.tab == tab
                    Column(
                        Modifier.weight(1f).fillMaxHeight().tap(about = tab.title, role = Role.Tab) { nav.select(tab) }
                            .background(if (on) c.fill else Color.Transparent, CircleShape),
                        Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                    ) {
                        Icon(tab.icon(on), 23.dp, if (on) c.accent else c.label)
                        Label(tab.title, Look.type.tab, color = if (on) c.accent else c.label, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Боковая панель ПК: разделы сверху, время за сегодня и связь снизу. */
@Composable
private fun Sidebar(app: App) {
    val c = Look.colors
    val t = Look.type
    val nav = app.nav
    val today by app.today()
    val progress by app.progress()
    val paused by app.tracker.paused.collectAsState()
    val running by app.tracker.running.collectAsState()
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.width(224.dp).fillMaxHeight().padding(10.dp).background(c.sidebar, shape).border(0.8.dp, c.separator, shape)
            .padding(start = 10.dp, end = 10.dp, bottom = 10.dp, top = if (LocalWindowButtons.current != null) 42.dp else 14.dp),
        Arrangement.spacedBy(2.dp),
    ) {
        Label("Rust по шагам", t.headline.copy(fontWeight = FontWeight.Bold), Modifier.padding(start = 10.dp, bottom = 12.dp, top = 4.dp))
        for (tab in Tab.entries) {
            val on = nav.tab == tab
            Row(
                Modifier.fillMaxWidth().rowTap(on, RoundedCornerShape(10.dp)) { nav.select(tab) }.padding(horizontal = 10.dp, vertical = 8.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
            ) {
                Icon(tab.icon(on), 19.dp, if (on) c.accent else c.secondary)
                Label(tab.title, t.body.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal), Modifier.weight(1f))
            }
        }
        Box(Modifier.weight(1f))
        Row(
            Modifier.fillMaxWidth().rowTap(shape = RoundedCornerShape(14.dp)) { app.tracker.togglePause() }.background(c.fill).padding(10.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            Ring(today.total / 60f / progress.goalMinutes, size = 34.dp, stroke = 4.dp, color = if (today.total / 60 >= progress.goalMinutes) c.green else c.accent) {
                Icon(if (paused) Icons.Play else Icons.Pause, 11.dp, c.secondary, about = if (paused) "Продолжить счёт" else "Пауза")
            }
            Column {
                Label(clock(today.total), t.headline.copy(fontFeatureSettings = "tnum"), color = if (running) c.label else c.secondary)
                Label(if (paused) "на паузе" else if (running) "время идёт" else "сегодня", t.caption, color = c.secondary)
            }
        }
    }
}
