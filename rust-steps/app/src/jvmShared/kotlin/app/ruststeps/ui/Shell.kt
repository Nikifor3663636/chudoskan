package app.ruststeps.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.ruststeps.App
import app.ruststeps.LocalApp
import app.ruststeps.core.Settings
import app.ruststeps.core.TimeTracker
import app.ruststeps.res.Res
import app.ruststeps.res.icon
import app.ruststeps.ui.home.HomeScreen
import app.ruststeps.ui.kit.BAR
import app.ruststeps.ui.kit.Gap
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.IconBtn
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Line
import app.ruststeps.ui.kit.LocalButtonsInset
import app.ruststeps.ui.kit.LocalKeyboard
import app.ruststeps.ui.kit.LocalOverlay
import app.ruststeps.ui.kit.LocalWide
import app.ruststeps.ui.kit.LocalWindowButtons
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.OverlayHost
import app.ruststeps.ui.kit.Push
import app.ruststeps.ui.kit.TopBar
import app.ruststeps.ui.kit.tap
import app.ruststeps.ui.plan.PlanScreen
import app.ruststeps.ui.plan.SavedScreen
import app.ruststeps.ui.plan.SearchScreen
import app.ruststeps.ui.practice.PracticeScreen
import app.ruststeps.ui.progress.ProgressScreen
import app.ruststeps.ui.settings.AboutScreen
import app.ruststeps.ui.settings.SettingsScreen
import app.ruststeps.ui.topic.QuizStep
import app.ruststeps.ui.topic.TaskStep
import app.ruststeps.ui.topic.TheoryStep
import org.jetbrains.compose.resources.painterResource

/** Что показано на экране: раздел и верхний экран его стопки. */
private data class Shown(val tab: Tab, val entry: Nav.Entry?) {
    val key = "${tab.name}/${entry?.id ?: 0}"
}

@Composable
fun Root(app: App) {
    val settings by app.settings.state.collectAsState()
    val dark = when (settings.theme) {
        Settings.Theme.AUTO -> isSystemInDarkTheme()
        Settings.Theme.LIGHT -> false
        Settings.Theme.DARK -> true
    }
    Look(app.device.desktop, dark) {
        CompositionLocalProvider(LocalApp provides app, LocalOverlay provides app.overlay) {
            val nav = app.nav
            val route = nav.top?.route
            LaunchedEffect(route) {
                app.tracker.kind = when (route) {
                    is Route.Read -> TimeTracker.Kind.READ
                    is Route.Ask, is Route.Solve -> TimeTracker.Kind.PRACTICE
                    else -> null
                }
                app.tracker.touch()
            }
            app.device.OnBack(app.overlay.open || nav.canBack) { if (!app.overlay.back()) nav.back() }
            val keyboard = remember { mutableStateOf(false) }
            BoxWithConstraints(
                Modifier.fillMaxSize().background(Look.colors.background)
                    .onPreviewKeyEvent { app.tracker.touch(); if (it.key == Key.Tab) keyboard.value = true; false }
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) keyboard.value = false
                                app.tracker.touch()
                            }
                        }
                    },
            ) {
                // Телефон, повёрнутый набок, тоже широкий, но шапке и панели шагов там не хватит высоты.
                val wide = maxWidth >= 840.dp && maxHeight >= 480.dp
                val buttons = LocalWindowButtons.current
                val inset = if (buttons != null) 80.dp else 0.dp
                CompositionLocalProvider(LocalKeyboard provides keyboard, LocalWide provides wide, LocalButtonsInset provides if (wide) 0.dp else inset) {
                    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                        if (wide) Header(app, Modifier.padding(start = inset))
                        Stage(app, Modifier.weight(1f))
                    }
                    OverlayHost(app.overlay)
                }
                // Поверх всего: окно можно закрыть и при открытом листе.
                if (buttons != null) Box(Modifier.padding(start = 14.dp).height(BAR), Alignment.Center) { buttons() }
            }
        }
    }
}

/** Шапка широкого окна: разделы слева, счётчики и настройки справа. */
@Composable
private fun Header(app: App, modifier: Modifier) {
    val c = Look.colors
    val t = Look.type
    val nav = app.nav
    TopBar(c.card) {
        Column(Modifier.statusBarsPadding()) {
            Row(modifier.fillMaxWidth().height(BAR - 1.dp).padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(Res.drawable.icon), null, Modifier.size(28.dp))
                Label("Rust по шагам", t.strong, Modifier.padding(start = 10.dp, end = 20.dp), maxLines = 1)
                for (tab in Tab.entries - Tab.SETTINGS) {
                    val on = nav.tab == tab
                    Box(
                        Modifier.tap(role = Role.Tab, shape = RectangleShape) { nav.select(tab) }.semantics { selected = on }.fillMaxHeight()
                            .drawBehind { if (on) drawRect(c.blue.solid, Offset(0f, size.height - 2.dp.toPx()), Size(size.width, 2.dp.toPx())) }.padding(horizontal = 12.dp),
                        Alignment.Center,
                    ) { Label(tab.title, t.text, color = if (on) c.blue.ink else c.secondary, maxLines = 1) }
                }
                Push()
                TimeChip()
                Gap(8.dp)
                StreakChip()
                Gap(8.dp)
                val on = nav.tab == Tab.SETTINGS
                IconBtn(Tab.SETTINGS.icon, Tab.SETTINGS.title, { nav.select(Tab.SETTINGS) }, color = if (on) c.blue.ink else c.secondary)
            }
            Line()
        }
    }
}

@Composable
private fun Stage(app: App, modifier: Modifier) {
    val nav = app.nav
    val wide = LocalWide.current
    val holder = rememberSaveableStateHolder()
    AnimatedContent(
        Shown(nav.tab, nav.top), modifier.fillMaxSize(), contentKey = { it.key },
        transitionSpec = {
            when (nav.move) {
                Nav.Move.NONE -> ContentTransform(fadeIn(tween(0)), fadeOut(tween(0)), sizeTransform = null)
                Nav.Move.STEP -> fade()
                Nav.Move.FORWARD -> if (wide) fade() else slide(true)
                Nav.Move.BACK -> if (wide) fade() else slide(false)
            }
        },
    ) { shown ->
        holder.SaveableStateProvider(shown.key) {
            Column(Modifier.fillMaxSize().background(Look.colors.background)) {
                Box(Modifier.weight(1f)) { ScreenOf(app, shown) }
                if (!wide && shown.entry == null) TabBar(app)
            }
        }
    }
}

private fun fade() = ContentTransform(fadeIn(tween(140)), fadeOut(tween(90)), sizeTransform = null)

private fun slide(forward: Boolean): ContentTransform {
    val spec = tween<IntOffset>(260, easing = FastOutSlowInEasing)
    return if (forward) ContentTransform(slideInHorizontally(spec) { it }, slideOutHorizontally(spec) { -it / 4 }, 1f, null)
    else ContentTransform(slideInHorizontally(spec) { -it / 4 }, slideOutHorizontally(spec) { it }, -1f, null)
}

@Composable
private fun ScreenOf(app: App, shown: Shown) {
    val back: () -> Unit = { app.nav.back() }
    when (val r = shown.entry?.route) {
        is Route.Read -> TheoryStep(r, back)
        is Route.Ask -> QuizStep(r.question, back)
        is Route.Solve -> TaskStep(r.task, back)
        Route.Search -> SearchScreen(back)
        Route.Saved -> SavedScreen(back)
        Route.About -> AboutScreen(back)
        null -> when (shown.tab) {
            Tab.HOME -> HomeScreen()
            Tab.PLAN -> PlanScreen()
            Tab.PRACTICE -> PracticeScreen()
            Tab.PROGRESS -> ProgressScreen()
            Tab.SETTINGS -> SettingsScreen()
        }
    }
}

/** Разделы внизу узкого экрана. */
@Composable
private fun TabBar(app: App) {
    val c = Look.colors
    val nav = app.nav
    Column(Modifier.fillMaxWidth().background(c.card).navigationBarsPadding()) {
        Line()
        Row(Modifier.fillMaxWidth().height(56.dp)) {
            for (tab in Tab.entries) {
                val on = nav.tab == tab
                val ink = if (on) c.blue.ink else c.secondary
                Column(
                    Modifier.weight(1f).tap(role = Role.Tab, shape = RectangleShape) { nav.select(tab) }.semantics { selected = on }.fillMaxHeight(),
                    Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                ) {
                    Icon(tab.icon, 24.dp, ink)
                    Label(tab.short, Look.type.caption, color = ink, maxLines = 1)
                }
            }
        }
    }
}
