package ua.chudo.shared.print

/** Браузер не відкриває TCP 9100 — друк цінників лише з iPhone і Android. */
actual suspend fun sendToPrinter(ip: String, port: Int, bytes: ByteArray): Unit =
    throw PrintException("У браузері друк на Brother недоступний — друкуйте з телефона")
