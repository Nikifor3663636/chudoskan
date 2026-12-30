package app.ruststeps

import app.ruststeps.core.CodeRunner
import app.ruststeps.core.DesktopInfo
import app.ruststeps.core.JsonFile
import app.ruststeps.core.Link
import app.ruststeps.core.Pairing
import app.ruststeps.core.RunResult
import app.ruststeps.core.Secret
import app.ruststeps.core.Settings
import app.ruststeps.core.Spent
import app.ruststeps.core.Store
import app.ruststeps.core.SyncClient
import app.ruststeps.core.TaskFile
import app.ruststeps.core.TimeTracker
import app.ruststeps.core.Wire
import app.ruststeps.desktop.LocalRunner
import app.ruststeps.desktop.RustRover
import app.ruststeps.desktop.SyncServer
import app.ruststeps.desktop.Workspace
import app.ruststeps.desktop.isWindows
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.GeneralSecurityException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test

class SyncTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val dir = tempDir()
    private val code = Secret.newCode()
    private val pc = Store(File(dir, "pc.json"), "pc")
    private var remoteRun = true
    private val opened = mutableListOf<String>()
    private val server = SyncServer(
        store = pc,
        info = { DesktopInfo("Мой ПК", rustc = "1.90.0", rustRover = true, remoteRun = remoteRun) },
        run = { program, _ -> RunResult(RunResult.Kind.OK, output = "получено ${program.length}", where = "Этот компьютер") },
        open = { opened += it; if (it == "нет") "нет такого задания" else null },
        firstPort = 48100,
        discoveryPort = 48199,
        silenceMs = 1_500,
    )

    private inner class Phone(name: String) {
        val store = Store(File(dir, "$name.json"), name)
        val settings = JsonFile(File(dir, "$name-settings.json"), Settings.serializer()) { Settings(device = name, name = name) }
        val sync = SyncClient(store, settings, scope)
        fun pairing(c: String = code, port: Int = server.port.value) = Pairing(c, listOf("127.0.0.1"), port, "ПК")
    }

    @After
    fun close() {
        scope.cancel()
        server.stop()
    }

    @Test
    fun `код и QR`() {
        assertTrue(Secret.isComplete(code))
        assertEquals(19, code.length)
        assertEquals(Secret.normalize("0123-1ABC"), Secret.normalize(" o123 iabc"))
        val p = Pairing(code, listOf("192.168.0.5", "10.0.0.2"), 47878, "Дом & офис=1")
        assertEquals(p, Pairing.parse(p.toUri()))
        for (bad in listOf("https://example.com", "ruststeps://pair?c=123&h=a&p=1", "ruststeps://pair?c=${Secret.normalize(code)}&p=99999&h=a")) assertNull(Pairing.parse(bad))
    }

    @Test
    fun `шифрование`() {
        val s = Secret(code)
        val box = s.seal("тайна", byteArrayOf(1))
        assertEquals("тайна", s.open(box, byteArrayOf(1)))
        assertArrayEquals(s.id, Secret(code.lowercase()).id)
        assertThrows(GeneralSecurityException::class.java) { s.open(box, byteArrayOf(2)) }
        assertThrows(GeneralSecurityException::class.java) { Secret(Secret.newCode()).open(box, byteArrayOf(1)) }
        box[20] = (box[20] + 1).toByte()
        assertThrows(GeneralSecurityException::class.java) { s.open(box, byteArrayOf(1)) }
        assertNotEquals(s.seal("a", byteArrayOf()).toList(), s.seal("a", byteArrayOf()).toList())
    }

    @Test
    fun `телефон и ПК видят изменения друг друга сразу`() = runBlocking {
        server.setCode(code)
        server.start()
        val phone = Phone("Телефон")
        phone.store.addTime("2026-12-27", Spent(read = 60))
        pc.setRead("ch01-01-installation", true)
        assertNull(phone.sync.pair(phone.pairing()))
        assertEquals("Мой ПК", phone.settings.value.desktopName)
        assertTrue(phone.store.value.isRead("ch01-01-installation"))
        assertEquals(60, pc.value.time["Телефон"]?.get("2026-12-27")?.read)
        assertEquals("Телефон", server.peers.value["Телефон"]?.name)

        var t = System.nanoTime()
        pc.checked("ch03-01-a", passed = true)
        waitFor(5, "решённое на ПК задание на телефоне") { phone.store.value.isDone("ch03-01-a") }
        assertTrue("долго", System.nanoTime() - t < 2_000_000_000)
        t = System.nanoTime()
        phone.store.setCode("ch03-01-b", "fn main() {}")
        waitFor(5, "код с телефона на ПК") { pc.value.code["ch03-01-b"]?.v == "fn main() {}" }
        assertTrue("долго", System.nanoTime() - t < 2_000_000_000)
        assertEquals(phone.store.value, pc.value)
        assertTrue("обычная правка не должна выглядеть как обрыв связи", phone.sync.link.value.online)
    }

    @Test
    fun `ПК знает, кто сейчас на связи`() = runBlocking {
        server.setCode(code)
        server.start()
        val phone = Phone("Телефон")
        assertNull(phone.sync.pair(phone.pairing()))
        Thread.sleep(3_000)
        assertEquals("молчит, но ждёт новостей", listOf("Телефон"), server.peers.value.values.map { it.name })
        phone.sync.stop()
        waitFor(5, "телефон ушёл") { server.peers.value.isEmpty() }
    }

    @Test
    fun `сохранение ждёт, пока файл освободится`() {
        // Вместо файла — непустая папка: записать поверх неё нельзя.
        val file = File(dir, "busy.json").apply { mkdirs(); File(this, "x").createNewFile() }
        val store = Store(file, "pc")
        val said = mutableListOf<String>()
        store.autosave(scope) { said += it }
        store.setGoal(45)
        waitFor(10, "предупреждение") { said.size == 1 }
        file.deleteRecursively()
        waitFor(5, "запись") { file.isFile && "45" in file.readText() }
        assertEquals(1, said.size)
    }

    @Test
    fun `изменение до начала автосохранения тоже записывается`() {
        val file = File(dir, "early.json")
        Store(file, "pc").apply { setGoal(30); assertNull(save()) }
        val store = Store(file, "pc")
        store.setGoal(45)
        store.autosave(scope)
        waitFor(5, "запись") { Store(file, "pc").value.goalMinutes == 45 }
    }

    @Test
    fun `проверка кода и открытие в RustRover с телефона`() = runBlocking {
        server.setCode(code)
        server.start()
        val phone = Phone("Телефон")
        assertNull(phone.sync.pair(phone.pairing()))
        val r = phone.sync.runner.run("fn main() {}", test = true)
        assertEquals("получено 12", r.output)
        assertEquals("Мой ПК", r.where)
        assertNull(phone.sync.openInRustRover("ch03-01-a"))
        assertEquals("нет такого задания", phone.sync.openInRustRover("нет"))
        assertEquals(listOf("ch03-01-a", "нет"), opened)
        remoteRun = false
        assertEquals(RunResult.Kind.UNAVAILABLE, phone.sync.runner.run("fn main() {}", test = true).kind)
    }

    @Test
    fun `чужой код не подходит, новый код отключает телефон`() = runBlocking {
        server.setCode(code)
        server.start()
        val phone = Phone("Телефон")
        val error = phone.sync.pair(phone.pairing(c = Secret.newCode()))
        assertNotNull(error)
        assertTrue(error!!, "не подошёл" in error)
        assertNull("неудачная привязка не запоминается", phone.settings.value.code)
        assertEquals(Link.Phase.NONE, phone.sync.link.value.phase)

        assertNull(phone.sync.pair(phone.pairing()))
        server.setCode(Secret.newCode())
        phone.store.setRead("ch02-00-guessing-game-tutorial", true)
        waitFor(10, "отключение") { phone.sync.link.value.phase == Link.Phase.OFFLINE }
        assertFalse(pc.value.isRead("ch02-00-guessing-game-tutorial"))
    }

    @Test
    fun `прерванная привязка возвращает прежний ПК`() = runBlocking {
        server.setCode(code)
        server.start()
        val phone = Phone("Телефон")
        assertNull(phone.sync.pair(phone.pairing()))
        // Другой ПК принял соединение и молчит, а человек закрыл окно привязки.
        ServerSocket(0).use { silent ->
            val attempt = launch(Dispatchers.Default) { phone.sync.pair(phone.pairing(Secret.newCode(), silent.localPort)) }
            silent.accept()
            attempt.cancelAndJoin()
        }
        assertEquals(code, phone.settings.value.code)
        pc.setRead("ch01-01-installation", true)
        waitFor(5, "связь с прежним ПК") { phone.sync.link.value.online && phone.store.value.isRead("ch01-01-installation") }
    }

    @Test
    fun `мусор и повтор сообщения сервер не принимает`() = runBlocking {
        server.setCode(code)
        server.start()
        Socket("127.0.0.1", server.port.value).use { s ->
            s.getOutputStream().write(ByteArray(64) { 0x7f })
            s.soTimeout = 5000
            val input = s.getInputStream()
            repeat(32) { input.read() } // приветствие
            assertEquals("соединение закрыто без ответа", -1, runCatching { input.read() }.getOrDefault(-1))
        }
        // Перехваченный кадр привязан к вызову другого соединения.
        val secret = Secret(code)
        val old = secret.seal("""{"type":"open","task":"ch03-01-a"}""", Wire.toDesktop(ByteArray(16)))
        Socket("127.0.0.1", server.port.value).use { s ->
            Wire.readHello(java.io.DataInputStream(s.getInputStream()))
            Wire.writeFrame(java.io.DataOutputStream(s.getOutputStream()), old)
            s.soTimeout = 5000
            assertEquals(-1, runCatching { s.getInputStream().read() }.getOrDefault(-1))
        }
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `ПК находится после смены адреса, связь восстанавливается`() = runBlocking {
        server.setCode(code)
        server.start()
        val found = Wire.discover(Secret(code).id, 2000, listOf(InetAddress.getByName("127.0.0.1")), 48199)
        assertEquals(server.port.value, found?.port)
        assertNull("чужой ПК не откликается как свой", Wire.discover(Secret(Secret.newCode()).id, 300, listOf(InetAddress.getByName("127.0.0.1")), 48199))

        val phone = Phone("Телефон")
        assertNull(phone.sync.pair(phone.pairing()))
        server.stop()
        phone.store.setRead("ch01-02-hello-world", true)
        waitFor(10, "потеря связи") { phone.sync.link.value.phase == Link.Phase.OFFLINE }
        server.start()
        phone.sync.retryNow()
        waitFor(15, "возврат связи") { pc.value.isRead("ch01-02-hello-world") }
    }

    @Test
    fun `RustRover — файлы проекта и прогресс`() = runBlocking {
        val rustc = LocalRunner.find()
        assumeNotNull(rustc)
        val root = File(dir, "project")
        var now = 1_800_000_000_000L
        val tracker = TimeTracker(pc)
        val ws = Workspace(root, toc, practice, pc, { rustc!! }, tracker, scope) { now }
        val task = practice.task("ch03-01-a")!!
        val job = ws.start()
        waitFor(10, "файлы проекта") { practice.tasks.all { ws.file(it).exists() } && File(root, "Cargo.toml").exists() }

        // Решили в RustRover и сохранили.
        val file = ws.file(task)
        file.writeText(file.readText().replace(task.start, task.solution))
        waitFor(20, "проверка после сохранения") { pc.value.isDone(task.id) }
        assertEquals(task.solution, pc.value.code[task.id]?.v)
        assertTrue(ws.results.value[task.id]!!.ok)
        assertTrue(pc.value.time["pc"]!!.values.single().ide > 0)

        // Второе сохранение через две минуты: считаем весь промежуток.
        val before = pc.value.time["pc"]!!.values.single().ide
        now += 120_000
        Thread.sleep(20)
        file.writeText(file.readText().replace("visitors += 2", "visitors += 3"))
        waitFor(20, "повторная проверка") { ws.results.value[task.id]?.ok == false }
        assertEquals(before + 120, pc.value.time["pc"]!!.values.single().ide)
        assertTrue("решённое остаётся решённым", pc.value.isDone(task.id))

        // Код пришёл с телефона.
        val other = practice.task("ch03-02-a")!!
        pc.setCode(other.id, "fn split_time(s: u32) -> (u32, u32) { (s / 60, s % 60) }")
        waitFor(5, "обновление файла") { "s % 60" in ws.file(other).readText() }
        assertFalse("код с телефона не считается работой в RustRover", ws.results.value.containsKey(other.id))
        job.cancel()
        job.join()

        // Пока приложение закрыто, правят и файл.
        val third = practice.task("ch03-03-a")!!
        ws.file(third).writeText(ws.file(third).readText().replace(third.start, third.solution))
        val again = Workspace(root, toc, practice, pc, { rustc!! }, tracker, scope)
        again.poll()
        waitFor(20, "правка без приложения замечена") { pc.value.isDone(third.id) }
    }

    @Test
    fun `правки в файле и в приложении не теряются`() {
        val root = File(dir, "edits")
        val sure = object : CodeRunner {
            override val where = "Стенд"
            override suspend fun run(program: String, test: Boolean) = RunResult(RunResult.Kind.OK, where = where)
        }
        val ws = Workspace(root, toc, practice, pc, { sure }, TimeTracker(pc), scope)
        val task = practice.task("ch03-02-a")!!
        val file = ws.file(task)
        fun history() = File(root, ".history").listFiles().orEmpty().map { it.readText() }
        ws.poll()

        // Печатают в приложении: файл обновляется, копии не копятся.
        for (text in listOf("fn a() {}", "fn ab() {}\n\n")) {
            pc.setCode(task.id, text)
            ws.poll()
            assertTrue(text.trim() in file.readText())
        }
        val written = file.lastModified()
        Thread.sleep(20)
        ws.poll()
        assertEquals("пустая строка в конце — не повод переписывать файл", written, file.lastModified())
        assertTrue(history().isEmpty())

        // Дописали в RustRover, потом на телефоне: в истории остаётся версия из RustRover, и только она.
        file.writeText(file.readText().replace("fn ab() {}", "fn ide() {}"))
        ws.poll()
        assertEquals("fn ide() {}", pc.value.code[task.id]?.v)
        for (i in 1..3) {
            pc.setCode(task.id, "fn phone$i() {}")
            ws.poll()
        }
        assertTrue("fn phone3() {}" in file.readText())
        assertTrue("fn ide() {}" in history().single())

        // Решение вставили поверх всего файла.
        file.writeText(task.solution + "\n")
        ws.poll()
        assertEquals(task.solution.trimEnd(), pc.value.code[task.id]?.v)
        waitFor(5, "проверка") { pc.value.isDone(task.id) }

        // Редактор на миг опустошил файл, чтобы записать его заново.
        file.writeText("")
        ws.poll()
        assertEquals(task.solution.trimEnd(), pc.value.code[task.id]?.v)
    }

    @Test
    fun `проект собирается Cargo целиком`() {
        val rustc = LocalRunner.find()
        assumeNotNull(rustc)
        val root = File(dir, "cargo")
        practice.tasks.forEach { pc.setCode(it.id, it.solution) }
        val ws = Workspace(root, toc, practice, pc, { rustc!! }, TimeTracker(pc), scope)
        val job = ws.start()
        waitFor(20, "файлы") { practice.tasks.all { ws.file(it).exists() } && File(root, "Cargo.toml").exists() }
        job.cancel()
        val p = ProcessBuilder("cargo", "check", "--offline", "--quiet", "--all-targets").directory(root).redirectErrorStream(true).start()
        val out = p.inputStream.readBytes().decodeToString()
        assertEquals(out, 0, p.waitFor())
        assertEquals("RustRover не должен показывать предупреждений", "", out.trim())
    }

    @Test
    fun `после перезапуска код из приложения не принимается за правку в RustRover`() {
        val task = practice.task("ch03-01-a")!!
        fun launch() = Workspace(File(dir, "again"), toc, practice, pc, { error("проверять нечего") }, TimeTracker(pc), scope).poll()
        pc.setCode(task.id, "\r\n\n// Пробую так\r\n${task.start}\n\n")
        launch()
        val before = pc.value
        launch()
        assertEquals(before, pc.value)
    }

    @Test
    fun `RustRover запускается на нужной строке`() {
        // Пробел в пути — обычное дело: в Windows так часто называется домашняя папка.
        val bin = File(dir, "my tools").apply { mkdirs() }
        val log = File(bin, "args.txt")
        val fake = if (isWindows) File(bin, "rustrover.cmd").apply {
            writeText("@echo off\r\n:next\r\nif \"%~1\"==\"\" exit /b\r\n>>\"%~dp0args.txt\" echo %~1\r\nshift /1\r\ngoto next\r\n")
        } else File(bin, "rustrover").apply { writeText("#!/bin/sh\nprintf '%s\\n' \"$@\" > '${log.path}'\n"); setExecutable(true) }
        val ide = RustRover.find(fake.path)!!
        val ws = Workspace(File(dir, "my project"), toc, practice, pc, { error("не нужен") }, TimeTracker(pc), scope)
        val task = practice.task("ch03-01-a")!!
        assertNull(ws.openIn(ide, task))
        waitFor(15, "запуск") { log.exists() && log.readLines().size == 4 }
        val args = log.readLines()
        assertEquals(ws.dir.path, args[0])
        assertEquals("--line", args[1])
        assertEquals(task.start.lines().first(), ws.file(task).readLines()[args[2].toInt() - 1])
        assertEquals(ws.file(task).path, args[3])
        assertEquals(TaskFile.extract(practice.mark, ws.file(task).readText()), task.start)
    }
}
