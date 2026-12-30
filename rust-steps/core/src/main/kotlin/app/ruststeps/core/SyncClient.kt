package app.ruststeps.core

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.GeneralSecurityException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Связь с ПК глазами телефона. */
data class Link(val phase: Phase, val desktop: DesktopInfo? = null, val message: String? = null) {
    enum class Phase { NONE, CONNECTING, ONLINE, OFFLINE }

    val online get() = phase == Phase.ONLINE
}

/** Телефон: держит прогресс одинаковым с ПК, пока приложение на экране. */
class SyncClient(private val store: Store, private val settings: JsonFile<Settings>, private val scope: CoroutineScope) {
    private val flow = MutableStateFlow(Link(if (settings.value.code == null) Link.Phase.NONE else Link.Phase.CONNECTING))
    val link: StateFlow<Link> = flow.asStateFlow()

    private var job: Job? = null
    @Volatile private var secret: Pair<String, Secret>? = null
    @Volatile private var address: InetSocketAddress? = null
    private val retry = MutableStateFlow(0)
    private val pairing = Mutex()

    /** Другой код или другой ПК: повторять без толку, нужно привязать заново. */
    class WrongCode : IOException("Код не подошёл. Привяжите телефон заново.")

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch { loop() }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    fun retryNow() {
        retry.value++
        start()
    }

    /** Проверяет код и адрес; при успехе запоминает ПК, а при ошибке и отмене остаётся прежний. @return текст ошибки или `null` */
    suspend fun pair(p: Pairing): String? = pairing.withLock {
        stop()
        val before = settings.value
        settings.update { it.copy(code = p.code, hosts = p.hosts, port = p.port, desktopName = p.name) }
        address = null
        flow.value = Link(Link.Phase.CONNECTING)
        var paired = false
        try {
            val reply = syncOnce()
            settings.update { it.copy(desktopName = reply.desktop.name) }
            paired = true
            null
        } catch (e: IOException) {
            explain(e)
        } finally {
            if (!paired) {
                settings.update { it.copy(code = before.code, hosts = before.hosts, port = before.port, desktopName = before.desktopName) }
                address = null
                flow.value = Link(if (before.code == null) Link.Phase.NONE else Link.Phase.CONNECTING)
            }
            start()
        }
    }

    fun unpair() {
        stop()
        address = null
        settings.update { it.copy(code = null, hosts = emptyList(), port = 0, desktopName = null) }
        flow.value = Link(Link.Phase.NONE)
    }

    /** Проверка кода на ПК. */
    val runner = object : CodeRunner {
        override val where get() = settings.value.desktopName ?: "Компьютер"

        override suspend fun run(program: String, test: Boolean): RunResult = try {
            when (val r = call(Request.Run(program, test), 120_000)) {
                is Reply.Ran -> r.result.copy(where = where)
                is Reply.Refused -> RunResult(RunResult.Kind.UNAVAILABLE, output = r.message, where = where)
                else -> RunResult(RunResult.Kind.UNAVAILABLE, output = "Компьютер ответил непонятно.", where = where)
            }
        } catch (e: IOException) {
            RunResult(RunResult.Kind.UNAVAILABLE, output = explain(e), where = where)
        }
    }

    /** @return текст ошибки или `null` */
    suspend fun openInRustRover(task: String): String? = try {
        when (val r = call(Request.Open(task), 15_000)) {
            is Reply.Opened -> r.error
            is Reply.Refused -> r.message
            else -> "Компьютер ответил непонятно."
        }
    } catch (e: IOException) {
        explain(e)
    }

    private suspend fun loop() {
        var pause = 2.seconds
        while (true) {
            if (settings.value.code == null) return
            try {
                var synced = syncOnce()
                pause = 2.seconds
                while (true) {
                    coroutineScope {
                        val remote = async { call(Request.Wait(synced.rev, settings.value.device), Wire.WAIT_MS + 15_000) }
                        val local = async {
                            store.state.first { it != synced.progress }
                            delay(400.milliseconds) // набранный код отправляем не по букве
                        }
                        select {
                            remote.onAwait {}
                            local.onAwait {}
                        }
                        remote.cancel()
                        local.cancel()
                    }
                    synced = syncOnce()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                flow.value = Link(Link.Phase.OFFLINE, flow.value.desktop, explain(e))
                if (e is WrongCode) return
                val seen = retry.value
                withTimeoutOrNull(pause) { retry.first { it != seen } }
                pause = (pause * 2).coerceAtMost(30.seconds)
            }
        }
    }

    private suspend fun syncOnce(): Reply.Synced {
        val s = settings.value
        val reply = call(Request.Sync(s.device, s.name, store.value), 20_000) as? Reply.Synced
            ?: throw IOException("Компьютер ответил непонятно.")
        store.merge(reply.progress)
        flow.value = Link(Link.Phase.ONLINE, reply.desktop)
        return reply
    }

    private suspend fun call(request: Request, timeoutMs: Long): Reply = withContext(Dispatchers.IO) {
        val s = settings.value
        val code = s.code ?: throw IOException("Телефон не привязан к ПК.")
        val secret = secret?.takeIf { it.first == code }?.second ?: Secret(code).also { secret = code to it }
        address?.let { known ->
            try {
                return@withContext exchange(known, secret, request, timeoutMs)
            } catch (e: ConnectFailed) {
                address = null
            }
        }
        var wrong: WrongCode? = null
        val saved = s.hosts.map { InetSocketAddress(it, s.port) }
        for (candidate in sequence { yieldAll(saved); Wire.discover(secret.id)?.let { yield(it) } }) {
            try {
                val reply = exchange(candidate, secret, request, timeoutMs)
                address = candidate
                val host = candidate.address?.hostAddress ?: candidate.hostString
                if (host != s.hosts.firstOrNull() || candidate.port != s.port) {
                    settings.update { it.copy(hosts = (listOf(host) + it.hosts).distinct().take(6), port = candidate.port) }
                }
                return@withContext reply
            } catch (_: ConnectFailed) {
                // пробуем следующий адрес
            } catch (e: WrongCode) {
                wrong = e // по старому адресу может быть уже чужой ПК
            }
        }
        throw wrong ?: ConnectFailed()
    }

    private class ConnectFailed : IOException("ПК не отвечает. Проверьте, что приложение на ПК запущено, оба устройства в одной сети, а брандмауэр ПК не закрывает доступ.")

    private suspend fun exchange(to: InetSocketAddress, secret: Secret, request: Request, timeoutMs: Long): Reply = coroutineScope {
        val socket = Socket()
        // Чтение из сокета не замечает отмену корутины — прерываем его закрытием.
        val guard = launch {
            try {
                awaitCancellation()
            } finally {
                runCatching { socket.close() }
            }
        }
        try {
            withContext(Dispatchers.IO) {
                try {
                    socket.connect(to, 2_500)
                } catch (_: IOException) {
                    throw ConnectFailed()
                }
                socket.tcpNoDelay = true
                socket.soTimeout = timeoutMs.toInt()
                val input = DataInputStream(socket.getInputStream().buffered())
                val out = DataOutputStream(socket.getOutputStream().buffered())
                val (id, challenge) = Wire.readHello(input)
                if (!id.contentEquals(secret.id)) throw WrongCode()
                Wire.writeFrame(out, secret.seal(AppJson.encodeToString(Request.serializer(), request), Wire.toDesktop(challenge)))
                try {
                    AppJson.decodeFromString(Reply.serializer(), secret.open(Wire.readFrame(input), Wire.toPhone(challenge)))
                } catch (_: GeneralSecurityException) {
                    throw WrongCode()
                } catch (_: IllegalArgumentException) {
                    throw IOException("Версии приложения на телефоне и ПК не совпадают. Обновите обе.")
                }
            }
        } catch (e: IOException) {
            // Сокет закрыли мы сами, отменив запрос: это не обрыв связи.
            currentCoroutineContext().ensureActive()
            throw e
        } finally {
            guard.cancel()
            runCatching { socket.close() }
        }
    }

    private fun explain(e: IOException): String = when (e) {
        is ConnectFailed, is WrongCode -> e.message!!
        is java.net.SocketTimeoutException -> "ПК не ответил вовремя."
        is java.net.SocketException, is java.io.EOFException -> "Связь с ПК прервалась."
        else -> e.message ?: "Связь с ПК прервалась."
    }
}
