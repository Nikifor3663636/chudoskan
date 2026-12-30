package app.ruststeps

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.staticCompositionLocalOf
import app.ruststeps.core.AppJson
import app.ruststeps.core.CodeRunner
import app.ruststeps.core.JsonFile
import app.ruststeps.core.Link
import app.ruststeps.core.Practice
import app.ruststeps.core.Progress
import app.ruststeps.core.RunResult
import app.ruststeps.core.Settings
import app.ruststeps.core.Store
import app.ruststeps.core.Task
import app.ruststeps.core.TimeTracker
import app.ruststeps.core.Toc
import app.ruststeps.res.Res
import app.ruststeps.ui.Nav
import app.ruststeps.ui.kit.Overlay
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Чем телефон отличается от ПК с точки зрения экранов. */
interface Device {
    val desktop: Boolean

    /** Версия сборки: на телефоне и ПК лучше одинаковая. */
    val version: String

    /** Связь с ПК. На самом ПК всегда `NONE`. */
    val link: StateFlow<Link>

    /** Где проверить код: по порядку, пока кто-нибудь не ответит. */
    fun runners(): List<CodeRunner>

    /** Есть ли куда открыть задание в RustRover. */
    @Composable fun rustRoverReady(): Boolean

    /** @return текст ошибки или `null` */
    suspend fun openInRustRover(task: Task): String?

    /** Результат проверки файла, сохранённого в RustRover: только на ПК. */
    @Composable fun fileResult(task: Task): RunResult? = null

    fun openUrl(url: String)

    /** Системная кнопка «Назад». */
    @Composable fun OnBack(enabled: Boolean, run: () -> Unit) {}

    /** Место для поля с кодом: клавиатура телефона не должна исправлять в нём слова. */
    @Composable fun CodeInput(field: @Composable () -> Unit) = field()

    /** Короткий сигнал: задание решено, время вышло. */
    fun signal() {}

    /** Карточка связи на главной. */
    @Composable fun ConnectionCard(app: App) {}

    /** Раздел связи в настройках. */
    fun connectionSettings(app: App, list: LazyListScope) {}
}

/** Приложение целиком: данные, счётчик времени, навигация. */
class App(
    val toc: Toc,
    val practice: Practice,
    val store: Store,
    val settings: JsonFile<Settings>,
    val tracker: TimeTracker,
    val device: Device,
    val scope: CoroutineScope,
) {
    val nav = Nav()
    val overlay = Overlay()
    val focus = Focus(scope) {
        device.signal()
        overlay.toast("Таймер на $it мин закончился")
    }

    /** Проверяет программу: сначала лучшим способом, потом запасным. */
    suspend fun run(program: String, test: Boolean): RunResult {
        var last: RunResult? = null
        for (r in device.runners()) {
            val result = r.run(program, test)
            if (result.kind != RunResult.Kind.UNAVAILABLE) return result
            last = result
        }
        return last ?: RunResult(RunResult.Kind.UNAVAILABLE, output = "Проверить код негде: нет ни компилятора, ни интернета.")
    }

    /** Счётчик времени и сохранение на диск: запустить один раз. */
    fun start() {
        store.autosave(scope) { overlay.toast("Прогресс не сохраняется: $it") }
        settings.autosave(scope)
        scope.launch {
            while (isActive) {
                tracker.tick()
                delay(1_000)
            }
        }
    }

    /** Записать всё прямо сейчас: приложение уходит с экрана. */
    fun save() {
        tracker.flush()
        for (i in 1..3) {
            if (store.save() == null && settings.save() == null) return
            Thread.sleep(100)
        }
    }

    companion object {
        suspend fun toc() = withContext(Dispatchers.Default) {
            AppJson.decodeFromString(Toc.serializer(), Res.readBytes("files/book/toc.json").decodeToString())
        }

        suspend fun practice() = withContext(Dispatchers.Default) {
            AppJson.decodeFromString(Practice.serializer(), Res.readBytes("files/practice.json").decodeToString())
        }

        /** Настройки устройства; при первом запуске придумывает ему номер. */
        fun settings(dir: File, name: String) = JsonFile(File(dir, "settings.json"), Settings.serializer()) { Settings() }.also { s ->
            s.update { it.copy(device = it.device.ifEmpty { UUID.randomUUID().toString().take(8) }, name = it.name.ifEmpty { name }) }
        }

        fun store(dir: File, settings: JsonFile<Settings>) = Store(File(dir, "progress.json"), settings.value.device)
    }
}

val LocalApp = staticCompositionLocalOf<App> { error("App не задан") }

@Composable
fun App.progress(): State<Progress> = store.state.collectAsState()
