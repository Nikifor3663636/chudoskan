package app.ruststeps

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.ruststeps.core.Link
import app.ruststeps.core.RunResult
import app.ruststeps.core.Stats
import app.ruststeps.core.SyncClient
import app.ruststeps.core.TaskFile
import app.ruststeps.core.TimeTracker
import app.ruststeps.desktop.LocalRunner
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Телефон и ПК — настоящие, оба в одном процессе: от QR-кода на экране ПК до решённого задания. */
@OptIn(ExperimentalTestApi::class)
class PairTest {
    private val root: File = Files.createTempDirectory("pair").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val computer = Computer(scope)

    @After fun close() {
        runCatching { computer.stop() }
        scope.cancel()
        root.deleteRecursively()
    }

    private fun app(name: String, device: (dir: File, store: app.ruststeps.core.Store, settings: app.ruststeps.core.JsonFile<app.ruststeps.core.Settings>) -> Device): App {
        val dir = File(root, name).apply { mkdirs() }
        val settings = App.settings(dir, name)
        settings.update { it.copy(workspace = File(root, "project").path, rustRover = rover().path) }
        val store = App.store(dir, settings)
        return App(Stand.toc, Stand.practice, store, settings, TimeTracker(store), device(dir, store, settings), scope).also(App::start)
    }

    /** Подставной RustRover: записывает, что его просили открыть. */
    private fun rover() = File(root, "rustrover").apply {
        if (!exists()) { writeText("#!/bin/sh\necho \"$@\" >> '${root.path}/opened.txt'\n"); setExecutable(true) }
    }

    private fun scan(text: String): String {
        lateinit var read: String
        runDesktopComposeUiTest(240, 240) {
            setContent { Box(Modifier.padding(20.dp)) { QrCode(text, 180.dp) } }
            val image = onRoot().captureToImage().toAwtImage()
            val pixels = image.getRGB(0, 0, image.width, image.height, null, 0, image.width)
            read = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(image.width, image.height, pixels)))).text
        }
        return read
    }

    private suspend fun until(what: String, seconds: Int = 30, check: suspend () -> Boolean) {
        val from = System.nanoTime()
        repeat(seconds * 10) { if (check()) return println("$what: ${(System.nanoTime() - from) / 1_000_000} мс"); delay(100) }
        throw AssertionError("Не дождались: $what")
    }

    @Test fun от_кода_на_экране_до_решённого_задания() = runBlocking {
        assumeTrue("нужен rustc", LocalRunner.find() != null)
        assumeTrue("подставной RustRover — скрипт", !app.ruststeps.desktop.isWindows)
        val pc = app("Мой ПК") { _, _, _ -> computer }
        computer.start(pc)
        withTimeout(20_000) { computer.server.port.first { it != 0 } }
        pc.store.setRead("ch01-00-getting-started", true)

        val shown = app.ruststeps.core.Pairing(pc.settings.value.code!!, listOf("127.0.0.1"), computer.server.port.value, "Мой ПК").toUri()
        lateinit var phone: Phone
        val mobile = app("Телефон") { _, store, settings ->
            object : Phone(SyncClient(store, settings, scope)) {
                override val version = "проверочная"
                override suspend fun scan() = this@PairTest.scan(shown)
                override fun openUrl(url: String) {}
            }.also { phone = it }
        }
        phone.sync.start()
        mobile.store.setGoal(45)
        phone.scanAndPair(mobile).join()
        until("связь") { phone.link.value.phase == Link.Phase.ONLINE }
        assertEquals("Мой ПК", phone.link.value.desktop!!.name)
        until("прогресс с ПК на телефоне") { mobile.store.value.isRead("ch01-00-getting-started") }
        until("цель с телефона на ПК") { pc.store.value.goalMinutes == 45 }

        // Ссылку на чужой ПК могла открыть веб-страница: без согласия всё остаётся как было.
        phone.openLink(mobile, app.ruststeps.core.Pairing(app.ruststeps.core.Secret.newCode(), listOf("127.0.0.1"), 9, "Чужой").toUri())
        assertTrue("Чужой" in mobile.overlay.question!!.title)
        mobile.overlay.closeQuestion()
        assertEquals(pc.settings.value.code, mobile.settings.value.code)

        // Проверка с телефона идёт на ПК.
        val task = Stand.practice.task("ch03-01-a")!!
        val wrong = mobile.run(TaskFile.program(Stand.practice.mark, task, task.start), true)
        assertEquals(RunResult.Kind.COMPILE, wrong.kind)
        assertEquals("Мой ПК", wrong.where)
        assertTrue("E0384" in wrong.codes)

        // Код с телефона попадает в файл проекта, а «Открыть в RustRover» открывает именно его.
        until("проект") { computer.workspace.value?.file(task)?.exists() == true }
        mobile.store.setCode(task.id, task.solution)
        val file = computer.workspace.value!!.file(task)
        until("код в файле") { "let mut visitors" in file.readText() }
        assertNull(phone.openInRustRover(task))
        until("RustRover запущен") { File(root, "opened.txt").let { it.exists() && file.name in it.readText() } }

        // Сохранили верное решение в файле — оно засчитано на телефоне, и время занятия тоже.
        val other = Stand.practice.task("ch01-02-a")!!
        val path = computer.workspace.value!!.file(other)
        path.writeText(path.readText().replace("Привет, мир", "Привет, Rust!"))
        until("решение из RustRover на телефоне") { mobile.store.value.isDone(other.id) }
        until("время из RustRover на телефоне") { Stats.total(mobile.store.value).ide > 0 }

        // Код сменили — прежний телефон больше не подключается и знает почему.
        pc.settings.update { it.copy(code = app.ruststeps.core.Secret.newCode()) }
        computer.server.setCode(pc.settings.value.code!!)
        until("телефон отключён", 6) { phone.link.value.let { it.phase == Link.Phase.OFFLINE && "код" in it.message.orEmpty().lowercase() } }
    }
}
