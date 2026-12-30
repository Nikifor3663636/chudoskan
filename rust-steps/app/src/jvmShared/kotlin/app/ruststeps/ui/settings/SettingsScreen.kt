package app.ruststeps.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.ruststeps.LocalApp
import app.ruststeps.core.Lang
import app.ruststeps.progress
import app.ruststeps.res.Res
import app.ruststeps.ui.Route
import app.ruststeps.ui.Tab
import app.ruststeps.ui.home.GoalPicker
import app.ruststeps.ui.kit.Cell
import app.ruststeps.ui.kit.Choice
import app.ruststeps.ui.kit.Group
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Line
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Screen
import app.ruststeps.ui.topic.TextSizeRow
import app.ruststeps.ui.topic.ThemeChoice

const val VERSION = "1.0.0"

@Composable
fun SettingsScreen() {
    val app = LocalApp.current
    val settings by app.settings.state.collectAsState()
    val progress by app.progress()
    Screen(Tab.SETTINGS.title, width = 640.dp, gap = 32.dp) {
        app.device.connectionSettings(app, this)
        item("goal") {
            Group("Занятия") { Cell("Цель на день", value = "${progress.goalMinutes} мин", chevron = true, line = false) { app.overlay.sheet("Цель на день") { GoalPicker(app) } } }
        }
        item("look") {
            Group("Вид") {
                Row("Тема") { ThemeChoice(app) }
                Line()
                Row("Язык книги") { Choice(listOf(Lang.RU to "Русский", Lang.EN to "English"), settings.lang, { v -> app.settings.update { it.copy(lang = v) } }) }
                Line()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) { TextSizeRow(settings.textScale) { k -> app.settings.update { it.copy(textScale = k) } } }
            }
        }
        item("about") {
            Group("О приложении") {
                Cell("Официальная книга", subtitle = "doc.rust-lang.org/book", chevron = true) { app.device.openUrl("https://doc.rust-lang.org/book/") }
                Cell("Источники и лицензии", chevron = true) { app.nav.open(Route.About) }
                Cell("Версия", value = VERSION, line = false)
            }
        }
    }
}

@Composable
private fun Row(title: String, content: @Composable () -> Unit) = Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
    Label(title)
    content()
}

private class Source(val name: String, val about: String, val url: String, val files: List<String>)

private val sources = listOf(
    Source("The Rust Programming Language", "Текст и рисунки книги: Стив Клабник, Кэрол Николс, Крис Крайчо и сообщество Rust. MIT или Apache 2.0.", "https://github.com/rust-lang/book", listOf("MIT-RustBook.txt", "Apache-RustBook.txt")),
    Source("Перевод rust-lang-ru", "Русский перевод книги, сделанный сообществом. Те же условия, что у оригинала.", "https://github.com/rust-lang-ru/book", emptyList()),
    Source("Roboto", "Шрифт интерфейса, Google. SIL Open Font License.", "https://github.com/googlefonts/roboto-classic", listOf("OFL-Roboto.txt")),
    Source("JetBrains Mono", "Шрифт кода. SIL Open Font License.", "https://www.jetbrains.com/lp/mono/", listOf("OFL-JetBrainsMono.txt")),
    Source("Phosphor Icons", "Значки. MIT.", "https://phosphoricons.com", listOf("MIT-Phosphor.txt")),
    Source("Rust Playground", "Проверяет код, если рядом нет компьютера с Rust.", "https://play.rust-lang.org", emptyList()),
)

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val app = LocalApp.current
    Screen("Источники и лицензии", onBack = onBack, width = 640.dp, gap = 12.dp) {
        item("what") {
            Label(
                "Неофициальное приложение, с Rust Foundation не связано. Книга, рисунки, шрифты и значки принадлежат их авторам. Вопросы и задания составлены для этого приложения.",
                Look.type.small, Modifier.padding(bottom = 8.dp), Look.colors.secondary,
            )
        }
        items(sources) { s ->
            Group {
                Cell(s.name, subtitle = s.about, line = s.files.isNotEmpty(), chevron = true) { app.device.openUrl(s.url) }
                s.files.forEachIndexed { i, f ->
                    Cell("Текст лицензии${if (s.files.size > 1) " ${f.substringBefore('-')}" else ""}", color = Look.colors.blue.ink, line = i < s.files.lastIndex) { app.overlay.sheet(s.name) { LicenseText(f) } }
                }
            }
        }
    }
}

@Composable
private fun LicenseText(file: String) {
    val text by produceState("", file) { value = Res.readBytes("files/licenses/$file").decodeToString() }
    Label(text, Look.type.small, color = Look.colors.secondary)
}
