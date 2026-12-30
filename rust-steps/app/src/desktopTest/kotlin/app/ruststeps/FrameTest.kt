package app.ruststeps

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import app.ruststeps.Stand.Companion.save
import app.ruststeps.core.Settings
import app.ruststeps.ui.Root
import app.ruststeps.ui.Route
import app.ruststeps.ui.Tab
import app.ruststeps.ui.kit.LocalScrollbar
import app.ruststeps.ui.kit.LocalWindowButtons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Круглые кнопки окна: место на экранах и то, что они делают. */
@OptIn(ExperimentalTestApi::class)
class FrameTest {
    private fun frame(name: String, w: Int, theme: Settings.Theme) {
        val s = Stand(true, sample(Stand.toc, Stand.practice), theme = theme)
        val state = WindowState()
        var closed = false
        s.use {
            runDesktopComposeUiTest(w * 2, 1400) {
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(2f), LocalWindowButtons provides { WindowButtons(state) { closed = true } }, LocalScrollbar provides { MacScrollbar(it) }) { Root(s.app) }
                }
                s.app.nav.open(Route.Read("ch04-01-what-is-ownership"), Tab.BOOK)
                waitForIdle()
                Thread.sleep(300)
                onNodeWithContentDescription("Развернуть").performMouseInput { moveTo(center) }
                save("frame-$name")
                onNodeWithContentDescription("Развернуть").performClick()
                assertEquals(WindowPlacement.Maximized, state.placement)
                waitForIdle()
                onNodeWithContentDescription("Вернуть размер").performClick()
                assertEquals(WindowPlacement.Floating, state.placement)
                onNodeWithContentDescription("Свернуть").performClick()
                assertTrue(state.isMinimized)
                // Лист открыт — окно всё равно можно закрыть.
                s.app.overlay.sheet("Лист") {}
                waitForIdle()
                onNodeWithContentDescription("Закрыть окно").performClick()
                assertTrue(closed)
            }
        }
    }

    @Test fun широкое_окно() = frame("wide", 1240, Settings.Theme.LIGHT)
    @Test fun узкое_окно() = frame("narrow", 480, Settings.Theme.DARK)
}
