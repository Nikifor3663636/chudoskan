package ua.chudo.shared.print

actual suspend fun sendToPrinter(ip: String, port: Int, bytes: ByteArray): Unit =
    throw PrintException("Друк з цього пристрою недоступний")
