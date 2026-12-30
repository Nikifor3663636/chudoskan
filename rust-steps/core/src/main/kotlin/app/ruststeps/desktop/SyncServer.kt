package app.ruststeps.desktop

import app.ruststeps.core.AppJson
import app.ruststeps.core.DesktopInfo
import app.ruststeps.core.Progress
import app.ruststeps.core.Reply
import app.ruststeps.core.Request
import app.ruststeps.core.RunResult
import app.ruststeps.core.Secret
import app.ruststeps.core.Store
import app.ruststeps.core.Wire
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.security.GeneralSecurityException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** Телефон, который сейчас на связи. */
data class Peer(val name: String, val seenAt: Long)

/** ПК: принимает телефоны в домашней сети. Всё общение зашифровано кодом связи. */
class SyncServer(
    private val store: Store,
    private val info: () -> DesktopInfo,
    private val run: suspend (program: String, test: Boolean) -> RunResult,
    private val open: suspend (task: String) -> String?,
    private val firstPort: Int = Wire.PORT,
    private val discoveryPort: Int = Wire.DISCOVERY_PORT,
    /** Столько телефон может молчать, прежде чем мы решим, что он ушёл. */
    private val silenceMs: Long = 6_000,
) {
    @Volatile private var secret: Secret? = null
    private var server: ServerSocket? = null
    private var discovery: DatagramSocket? = null
    private val slots = Semaphore(MAX_CONNECTIONS)
    private val peersFlow = MutableStateFlow<Map<String, Peer>>(emptyMap())
    private val portFlow = MutableStateFlow(0)

    val peers: StateFlow<Map<String, Peer>> = peersFlow.asStateFlow()

    /** Порт, на котором ждём телефон; 0 — сервер не запущен. */
    val port: StateFlow<Int> = portFlow.asStateFlow()

    private var known = store.value to System.currentTimeMillis()

    /** Прогресс и номер его версии. Берём их вместе, чтобы телефон не пропустил изменение, случившееся между ними. */
    @Synchronized
    private fun current(): Pair<Progress, Long> {
        val now = store.value
        if (now != known.first) known = now to known.second + 1
        return known
    }

    private fun seen(device: String) = peersFlow.update { all -> all[device]?.let { all + (device to it.copy(seenAt = System.currentTimeMillis())) } ?: all }
    private fun forgetSilent() = peersFlow.update { all -> all.filterValues { System.currentTimeMillis() - it.seenAt < silenceMs } }

    /** Соединения телефонов: при смене кода их нужно закрыть, а не ждать, пока закроются сами. */
    private val sockets: MutableSet<Socket> = ConcurrentHashMap.newKeySet()

    /** Новый код сразу отключает все привязанные телефоны. */
    fun setCode(code: String) {
        secret = Secret(code)
        peersFlow.value = emptyMap()
        sockets.forEach { runCatching { it.close() } }
    }

    fun start() {
        if (server != null) return
        val socket = bind() ?: return
        socket.soTimeout = 1_000 // заодно замечаем, что телефон ушёл
        server = socket
        portFlow.value = socket.localPort
        thread(isDaemon = true, name = "sync-accept") {
            while (!socket.isClosed) {
                forgetSilent()
                val client = try {
                    socket.accept()
                } catch (_: IOException) {
                    continue
                }
                if (!slots.tryAcquire()) {
                    client.close()
                    continue
                }
                thread(isDaemon = true, name = "sync-client") {
                    sockets += client
                    try {
                        client.use(::serve)
                    } catch (_: IOException) {
                        // телефон ушёл из сети — обычное дело
                    } finally {
                        sockets -= client
                        slots.release()
                    }
                }
            }
        }
        discovery = runCatching { DatagramSocket(discoveryPort) }.getOrNull()?.also { udp ->
            thread(isDaemon = true, name = "sync-discovery") {
                Wire.answerDiscovery(udp, { secret?.id ?: ByteArray(Secret.ID_SIZE) }, { socket.localPort })
            }
        }
    }

    fun stop() {
        server?.close()
        discovery?.close()
        sockets.forEach { runCatching { it.close() } }
        server = null
        discovery = null
        portFlow.value = 0
    }

    private fun bind(): ServerSocket? {
        for (port in firstPort..firstPort + 10) {
            try {
                return ServerSocket().apply { bind(InetSocketAddress(port)) }
            } catch (_: SocketException) {
                // порт занят другой программой или закрыт системой — пробуем следующий
            }
        }
        return null
    }

    private fun serve(socket: Socket) {
        val secret = secret ?: return
        socket.soTimeout = 20_000
        socket.tcpNoDelay = true
        val input = DataInputStream(socket.getInputStream().buffered())
        val out = DataOutputStream(socket.getOutputStream().buffered())
        val challenge = Secret.nonce()
        Wire.writeHello(out, secret.id, challenge)
        val request = try {
            AppJson.decodeFromString(Request.serializer(), secret.open(Wire.readFrame(input), Wire.toDesktop(challenge)))
        } catch (_: GeneralSecurityException) {
            Thread.sleep(500) // перебирать код бессмысленно, но и помогать незачем
            return
        } catch (_: IllegalArgumentException) {
            return
        }
        val reply = runBlocking { answer(request) { isOpen(socket, input) } }
        Wire.writeFrame(out, secret.seal(AppJson.encodeToString(Reply.serializer(), reply), Wire.toPhone(challenge)))
    }

    /** Телефон уже всё спросил и только ждёт, поэтому прочитать можно лишь конец соединения. */
    private fun isOpen(socket: Socket, input: InputStream) = try {
        socket.soTimeout = 1
        input.read() >= 0
    } catch (_: SocketTimeoutException) {
        true
    } catch (_: IOException) {
        false
    }

    private suspend fun answer(request: Request, isOpen: () -> Boolean): Reply = when (request) {
        is Request.Sync -> {
            peersFlow.update { it + (request.device to Peer(request.name, System.currentTimeMillis())) }
            store.merge(request.progress)
            current().let { (progress, rev) -> Reply.Synced(progress, rev, info()) }
        }
        is Request.Wait -> {
            val end = System.nanoTime() + Wire.WAIT_MS * 1_000_000
            // Пока телефон ждёт новостей, он на связи.
            while (current().second == request.rev && System.nanoTime() < end && isOpen()) {
                seen(request.device)
                val before = store.value
                withTimeoutOrNull(1_000) { store.state.first { it != before } }
            }
            Reply.Waited(current().second)
        }
        is Request.Run ->
            if (info().remoteRun) Reply.Ran(run(request.program, request.test))
            else Reply.Refused("На ПК отключена проверка кода с телефона.")
        is Request.Open -> Reply.Opened(open(request.task))
    }

    private companion object {
        const val MAX_CONNECTIONS = 24
    }
}
