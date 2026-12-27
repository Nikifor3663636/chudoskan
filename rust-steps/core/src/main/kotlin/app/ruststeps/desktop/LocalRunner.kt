package app.ruststeps.desktop

import app.ruststeps.core.CodeRunner
import app.ruststeps.core.Output
import app.ruststeps.core.RunResult
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

val isWindows = System.getProperty("os.name").startsWith("Windows")
val isMac = System.getProperty("os.name").startsWith("Mac")
internal val home = File(System.getProperty("user.home"))

/** Проверка на этом компьютере: `rustc --test`, без Cargo и без сети. */
class LocalRunner(private val rustc: File) : CodeRunner {
    override val where = "Этот компьютер"

    val version: String? by lazy {
        runCatching {
            val p = ProcessBuilder(rustc.path, "--version").redirectErrorStream(true).start()
            val text = p.inputStream.readBytes().decodeToString()
            if (p.waitFor(10, TimeUnit.SECONDS) && p.exitValue() == 0) text.trim().split(' ').getOrNull(1) else null
        }.getOrNull()
    }

    override suspend fun run(program: String, test: Boolean): RunResult = withContext(Dispatchers.IO) {
        val dir = Files.createTempDirectory("rust-steps").toFile()
        try {
            File(dir, "main.rs").writeText(program)
            val exe = File(dir, if (isWindows) "main.exe" else "main")
            val args = listOf(rustc.path, "--edition", "2024", "--color", "never", "-A", "warnings", "--diagnostic-width", "90") +
                (if (test) listOf("--test") else emptyList()) + listOf("-o", exe.path, "main.rs")
            val compile = exec(args, dir, 90_000) ?: return@withContext timeout("Компилятор работал слишком долго.")
            if (compile.code != 0) {
                val hint = if ("linker" in compile.stderr && "not found" in compile.stderr) {
                    "Rust установлен, но не хватает компоновщика. " +
                        (if (isWindows) "Поставьте Visual Studio Build Tools с компонентом «Разработка классических приложений на C++»." else "Поставьте gcc или clang.") + "\n\n"
                } else ""
                return@withContext Output.compileError(hint + compile.stderr, where)
            }
            val r = exec(listOf(exe.path) + if (test) listOf("--color", "never") else emptyList(), dir, 20_000)
                ?: return@withContext timeout("Программа работала дольше 20 секунд. Возможно, в ней бесконечный цикл.")
            Output.finished(r.code == 0, r.stdout, r.stderr, test, where)
        } catch (e: java.io.IOException) {
            RunResult(RunResult.Kind.UNAVAILABLE, output = "Не удалось запустить rustc: ${e.message}", where = where)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun timeout(text: String) = RunResult(RunResult.Kind.TIMEOUT, output = text, where = where)

    private class Finished(val code: Int, val stdout: String, val stderr: String)

    private suspend fun exec(command: List<String>, dir: File, timeoutMs: Long): Finished? {
        val process = ProcessBuilder(command).directory(dir).apply { environment()["RUST_BACKTRACE"] = "0" }.start()
        try {
            process.outputStream.close()
            val out = Collector(process.inputStream)
            val err = Collector(process.errorStream)
            val end = System.nanoTime() + timeoutMs * 1_000_000
            while (process.isAlive) {
                if (System.nanoTime() > end) return null
                delay(15)
            }
            return Finished(process.exitValue(), out.text(), err.text())
        } finally {
            // Сюда же попадаем при отмене: вместо устаревшей проверки уже запускается новая.
            process.descendants().forEach { it.destroyForcibly() }
            process.destroyForcibly()
        }
    }

    /** Читает поток до конца, но хранит не больше [MAX] байт: бесконечный println не съест память. */
    private class Collector(stream: InputStream) {
        private val bytes = java.io.ByteArrayOutputStream()
        private val reader = thread(isDaemon = true) {
            runCatching {
                val buffer = ByteArray(8192)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    if (bytes.size() < MAX) bytes.write(buffer, 0, n)
                }
            }
        }

        fun text(): String {
            reader.join(2_000)
            return bytes.toString(Charsets.UTF_8)
        }
    }

    companion object {
        private const val MAX = 256 * 1024

        fun find(): LocalRunner? {
            val name = if (isWindows) "rustc.exe" else "rustc"
            val dirs = System.getenv("PATH").orEmpty().split(File.pathSeparator).filter { it.isNotBlank() }.map(::File) +
                listOfNotNull(System.getenv("CARGO_HOME")?.let { File(it, "bin") }, File(home, ".cargo/bin")) +
                listOf("/usr/local/bin", "/opt/homebrew/bin", "/opt/homebrew/opt/rustup/bin").map(::File)
            return dirs.map { File(it, name) }.firstOrNull { it.canExecute() && it.isFile }?.let(::LocalRunner)?.takeIf { it.version != null }
        }
    }
}
