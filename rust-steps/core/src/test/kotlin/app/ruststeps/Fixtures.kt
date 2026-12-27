package app.ruststeps

import app.ruststeps.core.AppJson
import app.ruststeps.core.Practice
import app.ruststeps.core.Toc
import java.io.File
import java.nio.file.Files

val content = File(System.getProperty("content"))
val toc: Toc = AppJson.decodeFromString(File(content, "book/toc.json").readText())
val practice: Practice = AppJson.decodeFromString(File(content, "practice.json").readText())

fun tempDir(): File = Files.createTempDirectory("rust-steps-test").toFile().apply { deleteOnExit() }

fun waitFor(seconds: Int = 20, what: String, condition: () -> Boolean) {
    val end = System.nanoTime() + seconds * 1_000_000_000L
    while (!condition()) {
        if (System.nanoTime() > end) throw AssertionError("не дождались: $what")
        Thread.sleep(20)
    }
}
