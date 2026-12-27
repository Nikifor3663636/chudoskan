package app.ruststeps

import androidx.compose.ui.test.ExperimentalTestApi
import app.ruststeps.Stand.Companion.save
import app.ruststeps.core.Settings
import app.ruststeps.ui.Route
import app.ruststeps.ui.Tab
import org.junit.Test

/** Снимки всех экранов: складываются в build/shots, чтобы посмотреть глазами. */
@OptIn(ExperimentalTestApi::class)
class ShotsTest {
    private val people = sample(Stand.toc, Stand.practice)

    private fun phone(theme: Settings.Theme) {
        val s = Stand(false, people, Stand.online, theme)
        val t = theme.name.lowercase()
        on(s) {
            for (tab in Tab.entries) {
                s.app.nav.select(tab)
                save("phone-$t-${tab.name.lowercase()}")
            }
            s.app.nav.open(Route.Read("ch04-01-what-is-ownership"), Tab.BOOK)
            waitUntil(timeoutMillis = 5_000) { app.ruststeps.ui.book.Library.loaded(s.app.toc.page("ch04-01-what-is-ownership")!!, app.ruststeps.core.Lang.RU) != null }
            save("phone-$t-read")
            s.app.nav.open(Route.Solve("ch05-01-a"), Tab.PRACTICE)
            save("phone-$t-task")
        }
    }

    @Test fun phoneLight() = phone(Settings.Theme.LIGHT)
    @Test fun phoneDark() = phone(Settings.Theme.DARK)

    private fun pc(theme: Settings.Theme) {
        val s = Stand(true, people, theme = theme)
        val t = theme.name.lowercase()
        on(s, 1280, 820, 1f) {
            for (tab in Tab.entries) {
                s.app.nav.select(tab)
                waitForIdle()
                Thread.sleep(300)
                save("pc-$t-${tab.name.lowercase()}")
            }
            s.app.nav.open(Route.Solve("ch05-01-a"), Tab.PRACTICE)
            save("pc-$t-task")
        }
    }

    @Test fun pcLight() = pc(Settings.Theme.LIGHT)
    @Test fun pcDark() = pc(Settings.Theme.DARK)
}
