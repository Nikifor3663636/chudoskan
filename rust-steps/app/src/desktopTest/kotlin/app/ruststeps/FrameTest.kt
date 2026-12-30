package app.ruststeps

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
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
import com.jetbrains.WindowDecorations.CustomTitleBar
import java.lang.reflect.Proxy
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
        // Что ответили системе: `true` — под мышью кнопка, `false` — за это место таскают окно.
        var button: Boolean? = null
        val drag = Drag(Proxy.newProxyInstance(javaClass.classLoader, arrayOf(CustomTitleBar::class.java)) { _, m, args ->
            if (m.name == "forceHitTest") button = args[0] as Boolean
            null
        } as CustomTitleBar)
        s.use {
            runDesktopComposeUiTest(w * 2, 1400) {
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(2f)) { WindowFrame(drag, state, { closed = true }) { Root(s.app) } }
                }
                s.app.nav.open(Route.Read("ch04-01-what-is-ownership"), Tab.PLAN)
                waitForIdle()
                Thread.sleep(300)
                fun under(what: String) { onAllNodesWithContentDescription(what).onFirst().performMouseInput { moveTo(center) }; waitForIdle() }
                fun at(x: Int, y: Int) { onRoot().performMouseInput { moveTo(Offset(x * 2f, y * 2f)) }; waitForIdle() }
                for (what in listOf("Закрыть окно", "Свернуть", "Настройки".takeIf { w > 840 } ?: "Назад")) {
                    under(what)
                    assertEquals("мышь на кнопке «$what»", true, button)
                    at(if (w > 840) 700 else 200, 5)
                    assertEquals("мышь на свободном месте шапки", false, button)
                }
                if (w > 840) for ((x, about) in listOf(160 to "название приложения", 700 to "место между разделами и счётчиками")) {
                    at(x, 28)
                    assertEquals(about, false, button)
                    onNodeWithText("Практика").performMouseInput { moveTo(center) }
                    waitForIdle()
                    assertEquals("раздел в шапке", true, button)
                }
                at(w / 2, 400)
                assertEquals("под шапкой окно не таскают", true, button)
                // Нажатие само ничего не меняет: система решила раньше.
                at(if (w > 840) 700 else 200, 5)
                onRoot().performMouseInput { press(); release(); exit() }
                waitForIdle()
                assertEquals("после нажатия на шапку", false, button)
                button = null
                drag.mouseClicked(null)
                assertEquals("второй щелчок тоже достаётся шапке", false, button)
                under("Развернуть")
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
