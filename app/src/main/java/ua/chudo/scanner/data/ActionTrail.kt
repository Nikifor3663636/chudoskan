package ua.chudo.scanner.data

import kotlinx.coroutines.CancellationException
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
 * Стрічка дій співробітника для адмінки (`log_staff_activity`), як у веб-версії (shared ActionTrail):
 * пакет кожні [period] або одразу після [BURST] дій; без мережі — черга до [MAX_QUEUE] останніх.
 * IP і модель телефону сервер бере з перевіреної сесії пристрою, не зі слів застосунку.
 */
class ActionTrail(
    private val send: suspend (JsonArray) -> Unit,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val period: Duration = 5.seconds,
) {
    private val lock = Mutex()
    private val queue = ArrayDeque<JsonObject>()
    private var timer: Job? = null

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

    suspend fun pending(): Int = lock.withLock { queue.size }

    /** Надіслати все, що зібралося; помилка — дії лишаються в черзі й підуть разом з наступною дією. */
    suspend fun flush() {
        while (true) {
            val batch = lock.withLock { List(minOf(BATCH, queue.size)) { queue.removeFirst() } }
            if (batch.isEmpty()) return
            val sent = try {
                send(JsonArray(batch))
                true
            } catch (c: CancellationException) {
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

/** Що з дій на телефоні й відкритих екранів іде в стрічку адмінки. */
object Trail {
    /** Записи «Операцій»; оновлення залишків і стан принтерів — системні, не дії людини. */
    fun forActivity(kind: ActivityKind, title: String, detail: String): TrailEntry? = when (kind) {
        ActivityKind.SCAN -> TrailEntry("scan", mapOf("code" to detail, "mode" to "Товар"))
        ActivityKind.PRINT -> TrailEntry("tag_print", mapOf("name" to detail))
        ActivityKind.CART -> TrailEntry("order", mapOf("name" to title, "sum" to detail))
        ActivityKind.ORDER -> TrailEntry("order", mapOf("name" to title, "order" to detail))
        ActivityKind.STOCK, ActivityKind.PRINTER -> null
    }

    /** Відкритий екран (маршрут навігації й його аргументи) → дія. */
    fun forRoute(route: String?, arg: (String) -> String?): TrailEntry {
        val base = route.orEmpty().substringBefore('?').substringBefore('/')
        val q = arg("q")?.takeIf(String::isNotBlank)
        return when (base) {
            "results" -> when {
                !arg("link").isNullOrBlank() -> TrailEntry("catalog", mapOf("category" to q))
                q != null -> TrailEntry("search", mapOf("query" to q))
                else -> TrailEntry("screen", mapOf("screen" to "Пошук"))
            }
            "product" -> TrailEntry("product", mapOf(
                "code" to (arg("bc")?.takeIf(String::isNotBlank) ?: arg("scanned")?.takeIf(String::isNotBlank) ?: arg("urlKey")),
                "screen" to "Картка товару",
            ))
            "scan" -> TrailEntry("screen", mapOf("screen" to when (arg("mode")) {
                "price" -> "Сканер цінників"
                "stock" -> "Сканер залишків"
                "orders" -> "Сканер замовлення"
                "cart" -> "Сканер у кошик"
                else -> "Сканер"
            }))
            "highlights" -> TrailEntry("screen", mapOf("screen" to if (arg("kind") == "promo") "Акції" else "Новинки"))
            else -> TrailEntry("screen", mapOf("screen" to (SCREENS[base] ?: base.ifEmpty { "Екран" })))
        }
    }

    private val SCREENS = mapOf(
        "home" to "Головна", "catalog" to "Каталог", "stock" to "Залишки", "orders" to "Замовлення",
        "profile" to "Профіль", "scanner-settings" to "Налаштування сканера", "operations" to "Операції",
        "team" to "Колектив", "notifications" to "Сповіщення", "history" to "Історія", "cart" to "Кошик",
        "labels" to "Друк цінників", "printers" to "Принтери", "network-stock" to "Залишки мережі",
        "admin" to "Адміністрування мережі", "admin-shops" to "Адмінка: магазини", "admin-staff" to "Адмінка: співробітники",
        "admin-history" to "Адмінка: журнал", "admin-settings" to "Налаштування мережі", "my-shop" to "Мій магазин",
    )
}
