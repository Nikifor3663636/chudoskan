package ua.chudo.shared.data

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import ua.chudo.shared.auth.AuthException
import ua.chudo.shared.core.CoreException

/** Запит не дійшов до сервера (немає мережі): у браузері fetch падає не Exception, а JS Error — перетворюємо. */
class NetworkException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Сховище для великих текстів (знімок залишків, збережені відповіді сайту). */
interface TextStore {
    suspend fun get(key: String): String?
    suspend fun put(key: String, value: String?)
}

/** Браузер — IndexedDB (localStorage замалий), Android / iOS — звичайне сховище ключ-значення. */
expect class LargeStore() : TextStore

/** Чи бачить пристрій мережу (у браузері — navigator.onLine). */
expect fun platformOnline(): Boolean

/**
 * «Офлайн-режим» з Профілю: застосунок не ходить у мережу (усі запити HttpClient зупиняються),
 * пошук, скан і залишки — зі збереженої копії. Значення дзеркалить [Prefs.offlineMode].
 */
object OfflineSwitch {
    var on: Boolean = false
}

/** Можна йти в мережу: пристрій її бачить і офлайн-режим вимкнено. */
fun deviceOnline(): Boolean = !OfflineSwitch.on && platformOnline()

/** Зупиняє запити клієнта, поки увімкнено офлайн-режим (як відсутність мережі — спрацьовують збережені дані). */
fun HttpClient.stopWhenOffline(): HttpClient = also { client ->
    client.plugin(HttpSend).intercept { request ->
        if (OfflineSwitch.on) throw NetworkException("Офлайн-режим")
        execute(request)
    }
}

/**
 * Помилка — це відсутність мережі, а не відповідь сервера: сайт заблокував, сервер повернув помилку,
 * ядро не розібрало відповідь чи вхід відхилено — це не «немає інтернету».
 */
fun Throwable.isNetworkFailure(): Boolean =
    this !is HttpException && this !is BlockedException && this !is CoreException && this !is AuthException

/** Рядок залишків свого магазину для роботи без мережі. */
@Serializable
data class OfflineItem(val barcode: String, val name: String, val article: String, val code: String, val qty: Double)

/** Знімок залишків свого магазину: [updatedAt] — дата звіту 1С, [savedAt] — коли збережено на пристрої. */
@Serializable
data class OfflineSnapshot(val shopId: String, val storeCode: String, val updatedAt: Long, val savedAt: Long, val rows: List<OfflineItem>) {
    /** Знімок діє 3 дні (як на Android): далі залишки вже надто старі, щоб їм вірити. */
    fun fresh(now: Long): Boolean = now - savedAt in 0..LIFETIME_MS

    /** Спершу точний збіг штрихкоду, артикулу чи коду 1С, потім — назва, що містить усі слова запиту. */
    fun search(query: String): List<OfflineItem> {
        val normalized = query.trim().lowercase()
        if (normalized.isEmpty()) return emptyList()
        val words = normalized.split(Regex("\\s+"))
        val queryKey = key(normalized)
        val exact = mutableListOf<OfflineItem>()
        val named = mutableListOf<OfflineItem>()
        for (item in rows) {
            if (queryKey.isNotEmpty() && listOf(item.barcode, item.article, item.code).any { key(it) == queryKey }) exact += item
            else if (item.name.lowercase().let { name -> words.all { it in name } }) named += item
        }
        return exact + named
    }

    fun byBarcode(barcode: String): OfflineItem? = rows.firstOrNull { it.barcode == barcode }

    /** Рядок за артикулом сайту (картка товару: «у вашому магазині N шт»). */
    fun byArticle(article: String?): OfflineItem? {
        val k = key(article.orEmpty())
        return if (k.isEmpty()) null else rows.firstOrNull { key(it.article) == k }
    }

    companion object {
        const val LIFETIME_MS = 3L * 24 * 60 * 60 * 1000
        private fun key(value: String) = value.filter(Char::isLetterOrDigit).lowercase()
    }
}

/**
 * Збережені відповіді сайту (картки товарів, результати пошуку): без мережі показуємо останнє, що бачили.
 * Тримаємо не більше [limit] записів — найдавніші витісняємо.
 */
class ResponseCache(private val store: TextStore, private val prefix: String, private val limit: Int) {
    private val json = Json { ignoreUnknownKeys = true }
    private val indexKey = "$prefix#index"

    suspend fun get(key: String): Saved? = store.get("$prefix:$key")?.let { runCatching { json.decodeFromString(Saved.serializer(), it) }.getOrNull() }

    suspend fun put(key: String, body: String, now: Long) {
        store.put("$prefix:$key", json.encodeToString(Saved.serializer(), Saved(body, now)))
        val keys = listOf(key) + index().filter { it != key }
        keys.drop(limit).forEach { store.put("$prefix:$it", null) }
        store.put(indexKey, json.encodeToString(ListSerializer(String.serializer()), keys.take(limit)))
    }

    private suspend fun index(): List<String> =
        store.get(indexKey)?.let { runCatching { json.decodeFromString(ListSerializer(String.serializer()), it) }.getOrNull() }.orEmpty()

    @Serializable
    data class Saved(val body: String, val savedAt: Long)
}
