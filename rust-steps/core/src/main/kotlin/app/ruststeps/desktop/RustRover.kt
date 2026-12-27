package app.ruststeps.desktop

import java.io.File

/** Находит RustRover и открывает в нём файл задания. */
class RustRover(private val program: File) {
    val path: String get() = program.path

    /** @return текст ошибки или `null` */
    fun open(project: File, file: File, line: Int): String? = runCatching {
        val args = listOf(project.path, "--line", line.toString(), file.path)
        val command = when {
            isMac && program.name.endsWith(".app") -> listOf("open", "-na", program.path, "--args") + args
            isWindows && program.extension.lowercase() in setOf("cmd", "bat") -> listOf("cmd", "/c", program.path) + args
            else -> listOf(program.path) + args
        }
        ProcessBuilder(command)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        null
    }.getOrElse { "Не удалось запустить RustRover: ${it.message}" }

    companion object {
        /** @param custom путь из настроек; если он есть и рабочий, берём его */
        fun find(custom: String?): RustRover? {
            custom?.takeIf { it.isNotBlank() }?.let(::File)?.let(::resolve)?.let { return RustRover(it) }
            return candidates().firstNotNullOfOrNull(::resolve)?.let(::RustRover)
        }

        /** Папка установки → программа внутри неё. */
        private fun resolve(f: File): File? = when {
            isMac && f.name.endsWith(".app") && f.isDirectory -> f
            f.isFile -> f
            f.isDirectory -> listOf("bin/rustrover64.exe", "bin/rustrover", "bin/rustrover.sh").map { File(f, it) }.firstOrNull { it.isFile }
            else -> null
        }

        private fun candidates(): Sequence<File> = sequence {
            val toolbox = if (isWindows) File(System.getenv("LOCALAPPDATA") ?: "", "JetBrains/Toolbox")
            else if (isMac) File(home, "Library/Application Support/JetBrains/Toolbox")
            else File(home, ".local/share/JetBrains/Toolbox")
            if (isMac) for (dir in listOf(File("/Applications"), File(home, "Applications"))) yieldAll(installed(dir))
            for (dir in System.getenv("PATH").orEmpty().split(File.pathSeparator)) {
                yield(File(dir, if (isWindows) "rustrover64.exe" else "rustrover"))
            }
            if (isWindows) {
                System.getenv("LOCALAPPDATA")?.let { yieldAll(installed(File(it, "Programs"))) }
                for (root in listOf("ProgramFiles", "ProgramW6432", "ProgramFiles(x86)")) {
                    System.getenv(root)?.let { yieldAll(installed(File(it, "JetBrains"))) }
                }
                yield(File(toolbox, "scripts/rustrover.cmd"))
            } else {
                yield(File("/snap/bin/rustrover"))
                yield(File(toolbox, "scripts/rustrover"))
                for (dir in listOf(File("/opt"), home, File(home, "Applications"), File("/usr/local"))) yieldAll(installed(dir))
            }
            yieldAll(installed(File(toolbox, "apps")))
        }

        /** Самая новая версия — первой. */
        private fun installed(dir: File) =
            dir.listFiles { f -> f.name.startsWith("rustrover", ignoreCase = true) }.orEmpty().sortedByDescending { it.name }.asSequence()
    }
}
