package app.ruststeps

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import app.ruststeps.core.CodeRunner
import app.ruststeps.core.DesktopInfo
import app.ruststeps.core.Link
import app.ruststeps.core.Practice
import app.ruststeps.core.Progress
import app.ruststeps.core.RunResult
import app.ruststeps.core.Settings
import app.ruststeps.core.Spent
import app.ruststeps.core.Stamped
import app.ruststeps.core.SyncClient
import app.ruststeps.core.TimeTracker
import app.ruststeps.core.Toc
import app.ruststeps.desktop.LocalRunner
import app.ruststeps.ui.Root
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import javax.imageio.ImageIO
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking

private val book: Pair<Toc, Practice> by lazy { runBlocking { App.toc() to App.practice() } }

/** Прогресс человека, который занимается вторую неделю. */
fun sample(toc: Toc, practice: Practice): Progress {
    val now = LocalDate.now()
    val day = System.currentTimeMillis()
    val read = toc.all.take(24)
    val minutes = listOf(0, 12, 31, 26, 0, 40, 35, 18, 0, 22, 47, 38, 29, 18)
    return Progress(
        read = read.associate { it.id to Stamped(true, 1) },
        marks = listOf(read[12], read[20]).associate { it.id to Stamped(true, 1) },
        notes = mapOf(read[20].id to Stamped("Срез не владеет данными: пока он жив, строку менять нельзя.", 1)),
        last = Stamped(toc.all[24].id, 1),
        quiz = practice.quiz.take(31).associate { it.id to Stamped(true, 1) },
        done = practice.tasks.take(17).associate { it.id to day },
        tries = practice.tasks.drop(17).take(1).associate { it.id to mapOf("phone" to 2) },
        time = mapOf(
            "phone" to minutes.mapIndexed { i, m -> now.minusDays((minutes.size - 1L - i)).toString() to Spent(read = m * 36, practice = m * 12) }.toMap(),
            "pc" to minutes.mapIndexed { i, m -> now.minusDays((minutes.size - 1L - i)).toString() to Spent(practice = m * 4, ide = if (i % 3 == 1) m * 25 else 0) }.toMap(),
        ),
    )
}

/** Приложение на стенде: без Android и без окна, но со всеми настоящими экранами. */
class Stand(
    desktop: Boolean, progress: Progress? = null, link: Link = Link(Link.Phase.NONE), theme: Settings.Theme = Settings.Theme.LIGHT, runner: CodeRunner? = null,
    scanner: suspend () -> String? = { null },
) : AutoCloseable {
    val dir: File = Files.createTempDirectory("stand").toFile()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val opened = mutableListOf<String>()
    private val settings = App.settings(dir, if (desktop) "Мой ПК" else "Телефон").also { s -> s.update { it.copy(theme = theme) } }
    private val store = App.store(dir, settings)
    private val fakeLink = MutableStateFlow(link)
    private val local = runner ?: LocalRunner.find() ?: object : CodeRunner {
        override val where = "Стенд"
        override suspend fun run(program: String, test: Boolean) = RunResult(RunResult.Kind.UNAVAILABLE, output = "На стенде нет rustc")
    }
    private val phone = object : Phone(SyncClient(store, settings, scope)) {
        override val version = "26.12.30110"
        override val link = fakeLink
        override suspend fun scan() = scanner()
        override fun runners() = listOf(local)
        override fun openUrl(url: String) { opened += url }
    }
    private val pc = object : Device by phone {
        override val desktop = true
        @Composable override fun rustRoverReady() = true
        @Composable override fun ConnectionCard(app: App) {}
    }
    val app = App(book.first, book.second, store, settings, TimeTracker(store), if (desktop) pc else phone, scope)

    init {
        progress?.let(store::merge)
    }

    override fun close() {
        scope.cancel()
        dir.deleteRecursively()
    }

    companion object {
        val toc get() = book.first
        val practice get() = book.second
        val online = Link(Link.Phase.ONLINE, DesktopInfo("Мой ПК", "rustc 1.94.1 (e408947bf 2026-03-25)", true, true))
        private val shots = File(System.getenv("SHOTS") ?: "build/shots")

        @OptIn(ExperimentalTestApi::class)
        fun DesktopComposeUiTest.save(name: String) {
            waitForIdle()
            shots.mkdirs()
            ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", File(shots, "$name.png"))
        }
    }
}

const val PHONE_W = 390
const val PHONE_H = 844

/** Запускает стенд в окне [w]×[h] единиц с плотностью [k]. */
@OptIn(ExperimentalTestApi::class)
fun on(stand: Stand, w: Int = PHONE_W, h: Int = PHONE_H, k: Float = 1.5f, block: DesktopComposeUiTest.() -> Unit) = stand.use {
    runDesktopComposeUiTest((w * k).toInt(), (h * k).toInt()) {
        setContent { CompositionLocalProvider(LocalDensity provides Density(k)) { Root(stand.app) } }
        waitForIdle()
        block()
    }
}
