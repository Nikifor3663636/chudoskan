package app.ruststeps

import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.ruststeps.Stand.Companion.save
import app.ruststeps.core.Lang
import app.ruststeps.core.Settings
import app.ruststeps.ui.Route
import app.ruststeps.ui.Tab
import app.ruststeps.ui.book.Library
import org.junit.Test

/** Снимки всех экранов: складываются в build/shots, чтобы посмотреть глазами. */
@OptIn(ExperimentalTestApi::class)
class ShotsTest {
    private val people = sample(Stand.toc, Stand.practice)

    private fun shoot(name: String, desktop: Boolean, theme: Settings.Theme, w: Int, h: Int, k: Float, some: Boolean = false) {
        val s = Stand(desktop, people, Stand.online, theme)
        on(s, w, h, k) {
            val nav = s.app.nav
            for (tab in Tab.entries) {
                nav.select(tab)
                save("$name-${tab.name.lowercase()}")
            }
            fun step(shot: String, route: Route, tab: Tab = Tab.PLAN, then: DesktopComposeUiTest.() -> Unit = {}) {
                nav.open(route, tab)
                then()
                save("$name-$shot")
            }
            val page = "ch04-01-what-is-ownership"
            step("theory", Route.Read(page)) { waitUntil(timeoutMillis = 5_000) { Library.loaded(s.app.toc.page(page)!!, Lang.RU) != null } }
            val q = s.app.practice.quiz.first { it.page == "ch06-02-match" }
            step("quiz", Route.Ask(q.id))
            step("quiz-wrong", Route.Ask(q.id)) {
                onNodeWithText(q.options[1].replace("`", "")).performClick()
                onNodeWithText("Ответить").performClick()
            }
            step("quiz-right", Route.Ask(q.id)) {
                onNodeWithText(q.options[0].replace("`", "")).performClick()
                onNodeWithText("Ответить").performClick()
            }
            step("task", Route.Solve("ch05-01-a"), Tab.PRACTICE)
            if (some) return@on
            step("search", Route.Search)
            step("saved", Route.Saved)
            step("about", Route.About, Tab.SETTINGS)
        }
    }

    @Test fun phoneLight() = shoot("phone-light", false, Settings.Theme.LIGHT, PHONE_W, PHONE_H, 1.5f)
    @Test fun phoneDark() = shoot("phone-dark", false, Settings.Theme.DARK, PHONE_W, PHONE_H, 1.5f, true)
    @Test fun tablet() = shoot("tablet", false, Settings.Theme.LIGHT, 1000, 720, 1f, true)
    @Test fun landscape() = shoot("landscape", false, Settings.Theme.LIGHT, 860, 390, 1.5f, true)
    @Test fun small() = shoot("small", false, Settings.Theme.LIGHT, 320, 600, 1.5f, true)
    @Test fun pcLight() = shoot("pc-light", true, Settings.Theme.LIGHT, 1280, 820, 1f)
    @Test fun pcDark() = shoot("pc-dark", true, Settings.Theme.DARK, 1280, 820, 1f, true)
}
