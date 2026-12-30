package app.ruststeps

import app.ruststeps.core.Playground
import app.ruststeps.core.RunResult.Kind
import app.ruststeps.core.TaskFile
import app.ruststeps.desktop.LocalRunner
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test

class RunnerTest {
    private val local = LocalRunner.find()
    private fun task(id: String) = practice.task(id)!!

    @Test
    fun `файл задания собирается и разбирается обратно`() {
        for (t in practice.tasks) {
            val text = TaskFile.render(practice.mark, t, toc.page(t.page), t.solution)
            assertEquals(t.solution.trimEnd(), TaskFile.extract(practice.mark, text))
            assertEquals("Windows сохраняет с CRLF", t.solution.trimEnd(), TaskFile.extract(practice.mark, text.replace("\n", "\r\n")))
            assertEquals(t.solution.lines().first(), text.lines()[TaskFile.codeLine(text) - 1])
        }
    }

    @Test
    fun `код находится и в файле без меток`() {
        val t = task("ch03-01-a")
        val solution = t.solution.trimEnd()
        val text = TaskFile.render(practice.mark, t, toc.page(t.page), t.solution)
        assertEquals("вставили поверх всего файла", solution, TaskFile.extract(practice.mark, "$solution\n"))
        assertEquals("стёрли нижнюю метку", solution, TaskFile.extract(practice.mark, text.replace(practice.mark, "")))
        val top = TaskFile.extract(practice.mark, text.lines().filterNot { "Ваш код" in it }.joinToString("\n"))
        assertTrue("стёрли верхнюю: условие остаётся комментарием", top.endsWith(solution) && top.startsWith("// ") && "mod tests" !in top)
    }

    @Test
    fun `решение проходит, заготовка нет`() = runBlocking {
        assumeNotNull(local)
        val t = task("ch08-03-b")
        val good = local!!.run(TaskFile.program(practice.mark, t, t.solution), test = true)
        assertEquals(Kind.OK, good.kind)
        assertEquals(2, good.tests.size)
        assertTrue(good.tests.all { it.ok })
        val bad = local.run(TaskFile.program(practice.mark, t, t.start), test = true)
        assertEquals(Kind.FAILED, bad.kind)
        assertTrue(bad.tests.first().message.contains("not yet implemented"))
    }

    @Test
    fun `понятно показывает расхождение`() = runBlocking {
        assumeNotNull(local)
        val t = task("ch03-05-a")
        val r = local!!.run(TaskFile.program(practice.mark, t, "fn fizzbuzz(n: u32) -> String { n.to_string() }"), test = true)
        val failed = r.tests.first()
        assertEquals("кратные", failed.name)
        assertEquals("assertion `left == right` failed\n  left: \"9\"\n right: \"Fizz\"", failed.message)
        assertEquals("обычное число", r.tests.last().name)
    }

    @Test
    fun `ошибка компиляции — с кодом и верной строкой`() = runBlocking {
        assumeNotNull(local)
        val t = task("ch03-01-a")
        val r = local!!.run(TaskFile.program(practice.mark, t, t.start), test = true)
        assertEquals(Kind.COMPILE, r.kind)
        assertEquals(listOf("E0384"), r.codes)
        val line = t.start.lines().indexOfFirst { "visitors += 1" in it } + 1
        assertTrue(r.output, "main.rs:$line:" in r.output)
    }

    @Test
    fun `программа без тестов и бесконечный вывод`() = runBlocking {
        assumeNotNull(local)
        assertEquals("привет\nмир", local!!.run("fn main() { println!(\"привет\"); eprintln!(\"мир\"); }", test = false).output)
        val r = local.run("fn main() { for i in 0..300000 { println!(\"строка {i}\"); } }", test = false)
        assertEquals(Kind.OK, r.kind)
        assertTrue(r.output.length <= 20_000)
    }

    @Test
    fun `отмена убивает зависшую программу`() = runBlocking {
        assumeNotNull(local)
        val name = "rs_hang_${System.nanoTime()}"
        val job = async { local!!.run("fn main() { let _ = \"$name\"; loop { std::thread::sleep(std::time::Duration::from_millis(5)); } }", test = false) }
        delay(2500)
        val before = ProcessHandle.current().descendants().filter { it.info().command().orElse("").contains("rust-steps") }.count()
        assertEquals(1, before)
        job.cancel()
        job.join()
        delay(200)
        assertEquals(0, ProcessHandle.current().descendants().filter { it.info().command().orElse("").contains("rust-steps") }.count())
    }

    /** Ответы записаны в том виде, в каком их отдаёт сервер rust-playground (ui/src/public_http_api.rs). */
    @Test
    fun `Playground отвечает по-разному`() = runBlocking {
        var reply = ""
        var status = 200
        var seen = ""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/execute") { x ->
            seen = x.requestBody.readBytes().decodeToString()
            val b = reply.toByteArray()
            x.sendResponseHeaders(status, b.size.toLong())
            x.responseBody.use { it.write(b) }
        }
        server.start()
        try {
            val p = Playground("http://127.0.0.1:${server.address.port}")
            val compiling = "   Compiling playground v0.0.1 (/playground)\\n    Finished `test` profile [unoptimized + debuginfo] target(s) in 0.42s\\n     Running unittests src/main.rs (target/debug/deps/playground-1)\\n"
            reply = """{"success":true,"exitDetail":"exit status: 0","stdout":"\nrunning 1 test\ntest tests::трое ... ok\n\ntest result: ok.","stderr":"$compiling"}"""
            val ok = p.run("fn main() {}", test = true)
            assertEquals(Kind.OK, ok.kind)
            assertEquals("трое", ok.tests.single().name)
            assertTrue(seen, "\"crateType\":\"bin\"" in seen && "\"edition\":\"2024\"" in seen && "\"tests\":true" in seen)

            reply = """{"success":false,"exitDetail":"exit status: 101","stdout":"","stderr":"   Compiling playground v0.0.1 (/playground)\nerror[E0384]: cannot assign twice\n --> src/main.rs:3:5\n\nerror: could not compile `playground` (bin \"playground\") due to 1 previous error\n"}"""
            val compile = p.run("fn f() {}", test = true)
            assertEquals(Kind.COMPILE, compile.kind)
            assertTrue(compile.output.startsWith("error[E0384]"))
            assertTrue(!compile.output.contains("could not compile"))
            assertTrue(seen, "\"crateType\":\"lib\"" in seen)

            reply = """{"success":false,"exitDetail":"exit status: 101","stdout":"test tests::a ... FAILED\n\nfailures:\n\n---- tests::a stdout ----\nthread 'tests::a' panicked at src/main.rs:9:5:\nбеда\nnote: run with `RUST_BACKTRACE=1`\n\n\nfailures:\n    tests::a\n\ntest result: FAILED.","stderr":"$compiling\nerror: test failed, to rerun pass `--bin playground`"}"""
            val failed = p.run("fn main() {}", test = true)
            assertEquals(Kind.FAILED, failed.kind)
            assertEquals("беда", failed.tests.single().message)

            status = 503
            assertEquals(Kind.UNAVAILABLE, p.run("fn main() {}", test = true).kind)
        } finally {
            server.stop(0)
        }
        assertEquals("сервера больше нет", Kind.UNAVAILABLE, Playground("http://127.0.0.1:1").run("fn main() {}", true).kind)
        assertNotNull(server)
    }
}
