package ua.chudo.shared.print

import io.ktor.network.selector.SelectorManager
import io.ktor.network.sockets.aSocket
import io.ktor.network.sockets.openWriteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withTimeout

/** Сирий TCP (порт 9100), як на Android: з'єднання й запис — до 20 с. */
actual suspend fun sendToPrinter(ip: String, port: Int, bytes: ByteArray) {
    val selector = SelectorManager(Dispatchers.IO)
    try {
        withTimeout(20_000) {
            val socket = aSocket(selector).tcp().connect(ip, port)
            try {
                val out = socket.openWriteChannel(autoFlush = false)
                out.writeFully(bytes)
                out.flushAndClose()
            } finally {
                socket.close()
            }
        }
    } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
        throw PrintException("Принтер $ip не відповідає — перевірте, що він увімкнений і в тій самій Wi-Fi", e)
    } catch (e: PrintException) {
        throw e
    } catch (e: Exception) {
        throw PrintException("Не вдалося з'єднатися з принтером $ip", e)
    } finally {
        selector.close()
    }
}

actual val printsViaSystemDialog: Boolean = false
actual suspend fun prepareSystemPrint(pages: List<MonoImage>) = Unit
actual fun openSystemPrint() = Unit
