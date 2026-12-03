package ua.chudo.shared.data

import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ua.chudo.shared.auth.AuthRepository
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Залишки свого магазину на пристрої — щоб пошук і картка товару працювали без Wi-Fi та інтернету.
 * Завантажуємо, поки мережа є (раз на [REFRESH_MS]), тримаємо 3 дні ([OfflineSnapshot.LIFETIME_MS]).
 */
@OptIn(ExperimentalTime::class)
class OfflineStock(private val auth: AuthRepository, private val store: TextStore) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private val _snapshot = MutableStateFlow<OfflineSnapshot?>(null)
    val snapshot: StateFlow<OfflineSnapshot?> = _snapshot.asStateFlow()

    private fun now() = Clock.System.now().toEpochMilliseconds()

    /** Знімок з пристрою (якщо ще свіжий); мережу не чіпає. */
    suspend fun load(shopId: String): OfflineSnapshot? {
        _snapshot.value?.takeIf { it.shopId == shopId && it.fresh(now()) }?.let { return it }
        val saved = runCatching { store.get(key(shopId)) }.getOrNull()
            ?.let { runCatching { json.decodeFromString(OfflineSnapshot.serializer(), it) }.getOrNull() }
            ?.takeIf { it.shopId == shopId && it.fresh(now()) }
        _snapshot.value = saved
        return saved
    }

    /**
     * Оновити, якщо знімка немає, він старший за [REFRESH_MS] або в базі вже новий звіт 1С
     * (тоді «Залишки» свого магазину одразу показують свіжі дані з телефону). Помилки мережі — тихо, лишається старий.
     */
    suspend fun refreshIfStale(shopId: String) {
        val current = load(shopId)
        if (current != null && now() - current.savedAt < REFRESH_MS) {
            val report = runCatching { reportDate() }.getOrNull()
            if (!needsNewReport(current, report)) return
        }
        runCatching { download(shopId) }
    }

    /** Завантажити свіжі залишки свого магазину й зберегти на пристрої. */
    suspend fun download(shopId: String): OfflineSnapshot = lock.withLock {
        val code = storeCode(shopId) ?: throw IllegalStateException("Магазин ще не прив'язано до складу 1С.")
        val updatedAt = reportDate() ?: throw IllegalStateException("Залишки мережі ще не завантажували.")
        val rows = mutableListOf<OfflineItem>()
        var after = ""
        while (true) {
            val page = parseStockPage(auth.restRpc("stock_offline_page", stockPageParams(code, after)), code)
            rows += page
            if (page.size < PAGE) break
            after = page.last().barcode
        }
        // Порожня копія — помилка, а не «офлайн працює»: не зберігаємо «0 товарів».
        check(rows.isNotEmpty()) { "У залишках магазину ЧО $code немає товарів — копію не збережено." }
        check(reportDate() == updatedAt) { "Залишки змінилися під час завантаження. Спробуйте ще раз." }
        val snapshot = OfflineSnapshot(shopId, code, updatedAt, now(), rows)
        // Спершу — у пам'ять: навіть якщо сховище браузера переповнене й запис не вдався, «Залишки» вже є до кінця сесії.
        _snapshot.value = snapshot
        try {
            store.put(key(shopId), json.encodeToString(OfflineSnapshot.serializer(), snapshot))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
        }
        snapshot
    }

    private val codes = HashMap<String, String?>()

    /**
     * Код «ЧО NN» свого магазину (для акцій окремих магазинів): з мережею — з бази, раз на сесію;
     * без мережі — із збережених залишків. Не вдалося — `null` (тоді показуємо лише акції всієї мережі).
     */
    suspend fun ownStoreCode(shopId: String): String? {
        if (shopId in codes) return codes[shopId]
        val code = try {
            storeCode(shopId)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return load(shopId)?.storeCode
        }
        codes[shopId] = code
        return code
    }

    /** Код «ЧО NN»: прив'язка stores.shop_id, інакше shops.code1c (як на Android). */
    private suspend fun storeCode(shopId: String): String? {
        if (shopId.isEmpty()) return null
        val id = shopId.encodeURLParameter()
        firstString(auth.restGet("stores?select=code&shop_id=eq.$id&limit=1"), "code")?.let { return it }
        return firstString(auth.restGet("shops?select=code1c&id=eq.$id&limit=1"), "code1c")?.takeIf { it.matches(Regex("[0-9]{1,4}")) }
    }

    private suspend fun reportDate(): Long? =
        firstString(auth.restGet("meta_stock?select=updated_at&limit=1"), "updated_at")
            ?.let { runCatching { Instant.parse(it).toEpochMilliseconds() }.getOrNull() }

    private fun firstString(body: String, field: String): String? =
        json.parseToJsonElement(body).jsonArray.firstOrNull()?.jsonObject?.get(field)?.jsonPrimitive?.contentOrNull?.trim()?.ifEmpty { null }

    /** Вимкнути офлайн: прибрати копію з пристрою. */
    suspend fun remove(shopId: String) {
        store.put(key(shopId), null)
        _snapshot.value = null
    }

    private fun key(shopId: String) = "offline-stock:$shopId"

    companion object {
        const val PAGE = 1000

        /** Звіт 1С у базі новіший за знімок на телефоні. Дату звіту не дізналися — не качаємо. */
        fun needsNewReport(snapshot: OfflineSnapshot, report: Long?): Boolean = report != null && report > snapshot.updatedAt
        const val REFRESH_MS = 6L * 60 * 60 * 1000

        /**
         * Товари з залишком у магазині [code], після штрихкоду [after] — функцією `stock_offline_page`.
         * Фільтр PostgREST «q->>22» сприймав код магазину як індекс масиву й давав 0 товарів.
         */
        fun stockPageParams(code: String, after: String): JsonObject = buildJsonObject {
            put("p_code", code); put("p_after", after); put("p_limit", PAGE)
        }

        /** Рядки PostgREST → рядки знімка з кількістю лише свого магазину. */
        fun parseStockPage(body: String, code: String): List<OfflineItem> =
            Json.parseToJsonElement(body).jsonArray.mapNotNull { e ->
                val o = e.jsonObject
                fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull.orEmpty()
                val barcode = s("barcode").ifEmpty { return@mapNotNull null }
                val qty = (o["q"] as? JsonObject)?.get(code)?.jsonPrimitive?.doubleOrNull ?: 0.0
                OfflineItem(barcode, s("name"), s("article"), s("code"), qty)
            }
    }
}
