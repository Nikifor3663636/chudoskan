package app.ruststeps.core

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Сообщения телефона компьютеру. Одно соединение — один вопрос и один ответ. */
@Serializable
sealed interface Request {
    /** Мой прогресс; в ответ — слитый с прогрессом ПК. */
    @Serializable @SerialName("sync")
    data class Sync(val device: String, val name: String, val progress: Progress) : Request

    /** Ответить, когда прогресс на ПК станет новее [rev] (или через [Wire.WAIT_MS]). */
    @Serializable @SerialName("wait")
    data class Wait(val rev: Long, val device: String = "") : Request

    @Serializable @SerialName("run")
    data class Run(val program: String, val test: Boolean) : Request

    /** Открыть задание в RustRover. */
    @Serializable @SerialName("open")
    data class Open(val task: String) : Request
}

@Serializable
data class DesktopInfo(val name: String, val rustc: String? = null, val rustRover: Boolean = false, val remoteRun: Boolean = false)

@Serializable
sealed interface Reply {
    @Serializable @SerialName("synced")
    data class Synced(val progress: Progress, val rev: Long, val desktop: DesktopInfo) : Reply

    @Serializable @SerialName("waited")
    data class Waited(val rev: Long) : Reply

    @Serializable @SerialName("ran")
    data class Ran(val result: RunResult) : Reply

    @Serializable @SerialName("opened")
    data class Opened(val error: String? = null) : Reply

    @Serializable @SerialName("refused")
    data class Refused(val message: String) : Reply
}

/**
 * Формат соединения.
 *
 * ПК → `RSTEPS01`, отпечаток кода (8 байт), случайный вызов (16 байт).
 * Затем в обе стороны: длина (4 байта) и зашифрованный кадр. Кадр привязан к вызову и направлению,
 * поэтому подслушанное сообщение нельзя отправить ещё раз.
 */
object Wire {
    const val PORT = 47878
    const val DISCOVERY_PORT = 47879
    const val WAIT_MS = 25_000L
    private const val MAX = 16 * 1024 * 1024
    private val HELLO = "RSTEPS01".toByteArray()
    private val ASK = "RSTEPS?1".toByteArray()

    fun writeHello(out: DataOutputStream, id: ByteArray, challenge: ByteArray) {
        out.write(HELLO)
        out.write(id)
        out.write(challenge)
        out.flush()
    }

    /** Отпечаток и вызов. */
    fun readHello(input: DataInputStream): Pair<ByteArray, ByteArray> {
        val hello = ByteArray(HELLO.size).also(input::readFully)
        if (!hello.contentEquals(HELLO)) throw IOException("это не «Rust по шагам»")
        return ByteArray(Secret.ID_SIZE).also(input::readFully) to ByteArray(16).also(input::readFully)
    }

    fun writeFrame(out: DataOutputStream, data: ByteArray) {
        out.writeInt(data.size)
        out.write(data)
        out.flush()
    }

    fun readFrame(input: DataInputStream): ByteArray {
        val size = input.readInt()
        if (size !in 1..MAX) throw IOException("неверная длина кадра: $size")
        return ByteArray(size).also(input::readFully)
    }

    fun toDesktop(challenge: ByteArray) = "phone".toByteArray() + challenge
    fun toPhone(challenge: ByteArray) = "desktop".toByteArray() + challenge

    /** Адреса этого устройства в локальной сети: сначала домашние, виртуальные адаптеры — в конце. */
    fun localAddresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
            .flatMap { nic -> nic.inetAddresses.toList().filterIsInstance<Inet4Address>().map { nic to it } }
            .filter { (_, a) -> !a.isLinkLocalAddress && !a.isLoopbackAddress }
            .sortedBy { (nic, a) ->
                val virtual = Regex("virtual|vmware|vbox|hyper-v|wsl|docker|veth|^br-", RegexOption.IGNORE_CASE)
                    .containsMatchIn("${nic.name} ${nic.displayName}")
                (if (virtual) 10 else 0) + if (a.hostAddress.orEmpty().startsWith("192.168.")) 0 else 1
            }
            .mapNotNull { it.second.hostAddress }
            .distinct()
    }.getOrDefault(emptyList())

    /** ПК отвечает на вопрос «кто здесь?» своим отпечатком и портом: так телефон находит его после смены адреса. */
    fun answerDiscovery(socket: DatagramSocket, id: () -> ByteArray, port: () -> Int) {
        val buffer = ByteArray(64)
        while (!socket.isClosed) {
            val packet = DatagramPacket(buffer, buffer.size)
            try {
                socket.receive(packet)
                if (packet.length != ASK.size || !buffer.copyOf(ASK.size).contentEquals(ASK)) continue
                val reply = HELLO + id() + byteArrayOf((port() shr 8).toByte(), port().toByte())
                socket.send(DatagramPacket(reply, reply.size, packet.socketAddress))
            } catch (_: IOException) {
                if (socket.isClosed) return
            }
        }
    }

    /** Ищет в сети ПК с отпечатком [id]. */
    fun discover(id: ByteArray, timeoutMs: Int = 1500, targets: List<InetAddress> = broadcastAddresses(), port: Int = DISCOVERY_PORT): InetSocketAddress? =
        runCatching {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                for (t in targets) runCatching { socket.send(DatagramPacket(ASK, ASK.size, t, port)) }
                val end = System.nanoTime() + timeoutMs * 1_000_000L
                val buffer = ByteArray(64)
                while (true) {
                    val left = ((end - System.nanoTime()) / 1_000_000).toInt()
                    if (left <= 0) return null
                    socket.soTimeout = left
                    val p = DatagramPacket(buffer, buffer.size)
                    socket.receive(p)
                    val at = HELLO.size + Secret.ID_SIZE
                    if (p.length == at + 2 && buffer.copyOf(HELLO.size).contentEquals(HELLO) && buffer.copyOfRange(HELLO.size, at).contentEquals(id)) {
                        return InetSocketAddress(p.address, ((buffer[at].toInt() and 255) shl 8) or (buffer[at + 1].toInt() and 255))
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                null
            }
        }.getOrNull()

    private fun broadcastAddresses(): List<InetAddress> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.interfaceAddresses }.mapNotNull { it.broadcast }
    }.getOrDefault(emptyList()) + InetAddress.getByName("255.255.255.255")
}
