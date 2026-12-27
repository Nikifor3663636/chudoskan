package app.ruststeps.core

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
data class TestLine(val name: String, val ok: Boolean, val message: String = "")

@Serializable
data class RunResult(
    val kind: Kind,
    val tests: List<TestLine> = emptyList(),
    /** Ошибки компилятора или вывод программы. */
    val output: String = "",
    /** Где выполнялось: «этот компьютер», «Rust Playground»… */
    val where: String = "",
) {
    enum class Kind {
        /** Все тесты прошли или программа отработала. */
        OK,
        FAILED,
        COMPILE,
        TIMEOUT,

        /** Проверить не вышло: нет сети или компилятора. Код ни при чём. */
        UNAVAILABLE,
    }

    val ok get() = kind == Kind.OK

    /** Коды ошибок вида E0382 — для ссылок на объяснения. */
    val codes: List<String> get() = Regex("error\\[(E\\d{4})]").findAll(output).map { it.groupValues[1] }.distinct().toList()
}

interface CodeRunner {
    val where: String

    /** @param test запускать тесты, а не `main` */
    suspend fun run(program: String, test: Boolean): RunResult
}

/** Разбор вывода rustc и тестов. */
object Output {
    private val testLine = Regex("""^test (?:tests::)?(\S+)(?: - should panic)? \.\.\. (ok|FAILED|ignored)""")
    private val cargoLine = Regex("""^\s*(Compiling|Finished|Running|Downloading|Downloaded|Blocking|Doc-tests) .*""")
    private const val LIMIT = 20_000

    fun compileError(stderr: String, where: String) = RunResult(RunResult.Kind.COMPILE, output = clean(stderr), where = where)

    fun finished(success: Boolean, stdout: String, stderr: String, test: Boolean, where: String): RunResult {
        val kind = if (success) RunResult.Kind.OK else RunResult.Kind.FAILED
        if (!test) {
            val text = listOf(stdout.trimEnd(), clean(stderr)).filter { it.isNotBlank() }.joinToString("\n")
            return RunResult(kind, output = text.take(LIMIT), where = where)
        }
        val messages = failures(stdout)
        val tests = stdout.lineSequence().mapNotNull(testLine::find).map {
            val name = it.groupValues[1]
            TestLine(name.replace('_', ' '), it.groupValues[2] != "FAILED", messages[name].orEmpty())
        }.sortedBy { it.ok }.toList()
        // Процесс упал целиком (например, переполнение стека) — тогда строк про тесты может не быть.
        val output = if (tests.isEmpty() || (!success && tests.all { it.ok })) (stdout + "\n" + clean(stderr)).trim() else ""
        return RunResult(kind, tests, output.take(LIMIT), where)
    }

    /** Раздел «---- tests::имя stdout ----» каждого упавшего теста. */
    private fun failures(stdout: String): Map<String, String> {
        val out = mutableMapOf<String, String>()
        var name: String? = null
        val text = StringBuilder()
        fun done() {
            name?.let { out[it] = tidyPanic(text.toString()) }
            text.clear()
            name = null
        }
        for (line in stdout.lineSequence()) {
            val head = Regex("""^---- (?:tests::)?(\S+) stdout ----$""").find(line)
            when {
                head != null -> { done(); name = head.groupValues[1] }
                line == "failures:" -> done()
                name != null -> text.append(line).append('\n')
            }
        }
        done()
        return out
    }

    private fun tidyPanic(text: String) = text.lineSequence()
        .filterNot { it.startsWith("note: run with `RUST_BACKTRACE") || it.startsWith("note: test did not panic") }
        .map { line -> if (line.startsWith("thread '") && " panicked at " in line) "" else line }
        .joinToString("\n").trim()

    fun clean(stderr: String) = stderr.lineSequence()
        .filterNot { cargoLine.matches(it) || it.startsWith("error: could not compile `playground`") || it.startsWith("For more information about") }
        .joinToString("\n").trim().take(LIMIT)
}

/** Проверка через официальный Rust Playground: нужен только интернет. */
class Playground(private val base: String = "https://play.rust-lang.org") : CodeRunner {
    override val where = "Rust Playground"

    @Serializable
    private data class Request(
        val channel: String, val mode: String, val edition: String, val crateType: String,
        val tests: Boolean, val code: String, val backtrace: Boolean,
    )

    @Serializable
    private data class Response(val success: Boolean, val exitDetail: String = "", val stdout: String = "", val stderr: String = "")

    override suspend fun run(program: String, test: Boolean): RunResult = withContext(Dispatchers.IO) {
        try {
            // Предупреждения о неиспользуемом коде только мешают читать ошибки. Та же строка — номера не сдвигаются.
            val code = "#![allow(warnings)] $program"
            val type = if (Regex("""(?m)^\s*(pub )?(async )?fn main\s*\(""").containsMatchIn(program)) "bin" else "lib"
            val body = AppJson.encodeToString(Request.serializer(), Request("stable", "debug", "2024", type, test, code, false))
            val c = URI("$base/execute").toURL().openConnection() as HttpURLConnection
            try {
                c.requestMethod = "POST"
                c.connectTimeout = 15_000
                c.readTimeout = 60_000
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
                if (c.responseCode != 200) return@withContext unavailable("Rust Playground ответил кодом ${c.responseCode}. Попробуйте позже.")
                val r = AppJson.decodeFromString(Response.serializer(), c.inputStream.use { it.readBytes().decodeToString() })
                when {
                    !r.success && Regex("""(?m)^error(\[E\d+])?: """).containsMatchIn(r.stderr) && "test result:" !in r.stdout && "panicked at" !in r.stderr ->
                        Output.compileError(r.stderr, where)
                    !r.success && "Killed" in r.exitDetail || "timeout" in r.exitDetail.lowercase() ->
                        RunResult(RunResult.Kind.TIMEOUT, output = "Программа работала слишком долго.", where = where)
                    else -> Output.finished(r.success, r.stdout, r.stderr, test, where)
                }
            } finally {
                c.disconnect()
            }
        } catch (_: IOException) {
            unavailable("Нет связи с Rust Playground. Проверьте интернет или подключите ПК.")
        } catch (_: IllegalArgumentException) {
            unavailable("Rust Playground прислал непонятный ответ. Попробуйте позже.")
        }
    }

    private fun unavailable(text: String) = RunResult(RunResult.Kind.UNAVAILABLE, output = text, where = where)
}
