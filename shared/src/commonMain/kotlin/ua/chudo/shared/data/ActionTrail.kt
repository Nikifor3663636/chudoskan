package ua.chudo.shared.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Дія для стрічки в адмінці: [kind] — як у `staff_activity.kind`, [detail] — подробиці (рядки й числа). */
data class TrailEntry(val kind: String, val detail: Map<String, Any?> = emptyMap())

/** `{ "kind": "scan", "d": { "code": "…" } }`; порожні значення не надсилаються, рядки — до 120 символів. */
fun TrailEntry.toJson(): JsonObject = buildJsonObject {
    put("kind", kind)
    put("d", buildJsonObject {
        for ((key, value) in detail) when (value) {
            null -> Unit
            is Int -> put(key, value)
            is Long -> put(key, value)
            is Double -> put(key, value)
            else -> value.toString().trim().take(120).takeIf(String::isNotEmpty)?.let { put(key, it) }
        }
    })
}

/**
 * Стрічка дій співробітника для адмінки (`log_staff_activity`): дії збираються в пакет і йдуть
 * на сервер кожні [period] або одразу, щойно набралося [BURST]. Без мережі пакет чекає (не більше
 * [MAX_QUEUE] останніх дій), тож робота в застосунку ніколи не гальмує через запис.
 */
class ActionTrail(
    private val send: suspend (JsonArray) -> Unit,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val period: Duration = 5.seconds,
) {
    private val lock = Mutex()
    private val queue = ArrayDeque<JsonObject>()
    private var timer: Job? = null

    /** Записати дію (не блокує). */
    fun add(entry: TrailEntry) {
        scope.launch { push(entry) }
    }

    fun add(kind: String, vararg detail: Pair<String, Any?>) = add(TrailEntry(kind, mapOf(*detail)))

    suspend fun push(entry: TrailEntry) {
        val full = lock.withLock {
            queue.addLast(entry.toJson())
            while (queue.size > MAX_QUEUE) queue.removeFirst()
            queue.size >= BURST
        }
        if (full) flush() else schedule()
    }

    /** Скільки дій чекає відправлення. */
    suspend fun pending(): Int = lock.withLock { queue.size }

    /** Надіслати все, що зібралося; помилка — дії лишаються в черзі й підуть разом з наступною дією. */
    suspend fun flush() {
        while (true) {
            val batch = lock.withLock { List(minOf(BATCH, queue.size)) { queue.removeFirst() } }
            if (batch.isEmpty()) return
            val sent = try {
                send(JsonArray(batch))
                true
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (_: Exception) {
                false
            }
            if (!sent) {
                lock.withLock {
                    batch.asReversed().forEach(queue::addFirst)
                    while (queue.size > MAX_QUEUE) queue.removeFirst()
                }
                return
            }
        }
    }

    private suspend fun schedule() {
        lock.withLock {
            if (timer?.isActive == true) return
            timer = scope.launch {
                delay(period)
                lock.withLock { timer = null }
                flush()
            }
        }
    }

    companion object {
        const val BATCH = 50
        const val BURST = 20
        const val MAX_QUEUE = 200
    }
}
