package app.ruststeps.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.ruststeps.LocalApp
import app.ruststeps.core.Lang
import app.ruststeps.core.Settings
import app.ruststeps.progress
import app.ruststeps.res.Res
import app.ruststeps.ui.Route
import app.ruststeps.ui.book.TextSizeRow
import app.ruststeps.ui.kit.Card
import app.ruststeps.ui.kit.Cell
import app.ruststeps.ui.kit.Group
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Screen
import app.ruststeps.ui.kit.Segments
import app.ruststeps.ui.today.GoalPicker

const val VERSION = "1.0.0"

@Composable
fun SettingsScreen() {
    val app = LocalApp.current
    val c = Look.colors
    val settings by app.settings.state.collectAsState()
    val progress by app.progress()
    Screen("Настройки", plain = true, state = rememberLazyListState(), width = 640.dp) {
        app.device.connectionSettings(app, this)
        item("goal") {
            Group {
                Cell("Цель на день", value = "${progress.goalMinutes} мин", icon = Icons.Target, iconColor = c.accent, chevron = true, line = false) {
                    app.overlay.sheet("Цель на день") { GoalPicker(app) }
                }
            }
        }
        item("theme") {
            Group("Оформление") {
                Box(Modifier.padding(12.dp)) {
                    Segments(
                        listOf(Settings.Theme.AUTO to "Как в системе", Settings.Theme.LIGHT to "Светлое", Settings.Theme.DARK to "Тёмное"),
                        settings.theme, { v -> app.settings.update { it.copy(theme = v) } },
                    )
                }
            }
        }
        item("lang") {
            Group("Язык книги", footer = "Русский текст — перевод сообщества, английский — официальный и самый свежий. Переключить можно и на самой странице.") {
                Box(Modifier.padding(12.dp)) {
                    Segments(listOf(Lang.RU to "Русский", Lang.EN to "English"), settings.lang, { v -> app.settings.update { it.copy(lang = v) } })
                }
            }
        }
        item("size") { TextSizeRow(settings.textScale) { k -> app.settings.update { it.copy(textScale = k) } } }
        item("about") {
            Group("О приложении") {
                Cell("Источники и лицензии", icon = Icons.Info, iconColor = c.blue, chevron = true) { app.nav.open(Route.About) }
                Cell("Официальная книга", subtitle = "doc.rust-lang.org/book", icon = Icons.Globe, iconColor = c.ide, chevron = true) { app.device.openUrl("https://doc.rust-lang.org/book/") }
                Cell("Версия", value = VERSION, icon = Icons.CheckCircle, iconColor = c.secondary, line = false)
            }
        }
    }
}

private class Source(val name: String, val about: String, val url: String, val files: List<String>)

private val sources = listOf(
    Source("The Rust Programming Language", "Текст и рисунки официальной книги, авторы — Стив Клабник, Кэрол Николс, Крис Крайчо и сообщество Rust. MIT или Apache 2.0.", "https://github.com/rust-lang/book", listOf("MIT-RustBook.txt", "Apache-RustBook.txt")),
    Source("Перевод rust-lang-ru", "Русский перевод книги, сделанный сообществом. Те же условия, что у оригинала.", "https://github.com/rust-lang-ru/book", emptyList()),
    Source("Inter", "Шрифт интерфейса, Расмус Андерссон. SIL Open Font License.", "https://rsms.me/inter/", listOf("OFL-Inter.txt")),
    Source("JetBrains Mono", "Шрифт кода. SIL Open Font License.", "https://www.jetbrains.com/lp/mono/", listOf("OFL-JetBrainsMono.txt")),
    Source("Phosphor Icons", "Значки. MIT.", "https://phosphoricons.com", listOf("MIT-Phosphor.txt")),
    Source("Rust Playground", "Проверяет код, если рядом нет компьютера с Rust.", "https://play.rust-lang.org", emptyList()),
)

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val app = LocalApp.current
    val t = Look.type
    val c = Look.colors
    Screen("Источники и лицензии", onBack = onBack, width = 640.dp) {
        item("what") {
            Card {
                Label("«Rust по шагам» — неофициальное приложение: оно не связано с Rust Foundation. Книга, рисунки, шрифты и значки принадлежат их авторам. Вопросы и задания составлены для этого приложения.", t.subhead)
            }
        }
        items(sources) { s ->
            Group {
                Cell(s.name, subtitle = s.about, line = s.files.isNotEmpty(), chevron = true) { app.device.openUrl(s.url) }
                s.files.forEachIndexed { i, f ->
                    Cell("Текст лицензии${if (s.files.size > 1) " ${f.substringBefore('-')}" else ""}", color = c.accent, line = i < s.files.lastIndex) {
                        app.overlay.sheet(s.name) { LicenseText(f) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LicenseText(file: String) {
    val text by produceState("", file) { value = Res.readBytes("files/licenses/$file").decodeToString() }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Label(text, Look.type.footnote, color = Look.colors.secondary) }
}
