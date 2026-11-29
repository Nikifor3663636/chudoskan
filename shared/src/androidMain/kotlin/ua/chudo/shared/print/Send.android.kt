package ua.chudo.shared.print

actual suspend fun sendToPrinter(ip: String, port: Int, bytes: ByteArray): Unit =
    throw PrintException("Друк з цього пристрою недоступний")

actual val printsViaSystemDialog: Boolean = false
actual suspend fun prepareSystemPrint(pages: List<MonoImage>) = Unit
actual fun openSystemPrint() = Unit
