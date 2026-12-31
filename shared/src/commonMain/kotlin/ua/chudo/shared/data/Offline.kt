package ua.chudo.shared.data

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
expect fun deviceOnline(): Boolean

/** Чи вміщає сховище копію сайту (десятки МБ): браузер (IndexedDB) — так; NSUserDefaults / KeyValueStore — ні. */
expect val bigStorage: Boolean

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

    /** Список «Залишки по магазинах» для свого магазину: сортуємо один раз (~20 тис. рядків), а не на кожне відкриття. */
    val ownLines: List<StoreLine> by lazy { StockRows.own(rows) }

    /**
     * Покажчики будуються один раз на знімок (~20 тис. рядків): раніше кожен скан і кожна літера в пошуку
     * перебирали всі рядки й щоразу нормалізували штрихкод, артикул, код і назву.
     */
    private val names: Array<String> by lazy { Array(rows.size) { rows[it].name.lowercase() } }
    private val exactIndex: Map<String, List<Int>> by lazy {
        val out = HashMap<String, MutableList<Int>>()
        rows.forEachIndexed { i, item ->
            listOf(item.barcode, item.article, item.code).map(::key).filter { it.isNotEmpty() }.distinct()
                .forEach { out.getOrPut(it) { mutableListOf() } += i }
        }
        out
    }
    private val barcodeIndex: Map<String, OfflineItem> by lazy {
        val out = HashMap<String, OfflineItem>(rows.size * 2)
        for (item in rows) out.getOrPut(item.barcode) { item }
        out
    }
    private val articleIndex: Map<String, OfflineItem> by lazy {
        val out = HashMap<String, OfflineItem>()
        for (item in rows) key(item.article).takeIf { it.isNotEmpty() }?.let { out.getOrPut(it) { item } }
        out
    }

    /** Спершу точний збіг штрихкоду, артикулу чи коду 1С, потім — назва, що містить усі слова запиту. */
    fun search(query: String): List<OfflineItem> {
        val normalized = query.trim().lowercase()
        if (normalized.isEmpty()) return emptyList()
        val words = normalized.split(WHITESPACE)
        val queryKey = key(normalized)
        val exactAt = (if (queryKey.isEmpty()) null else exactIndex[queryKey]).orEmpty().toHashSet()
        val named = mutableListOf<OfflineItem>()
        val n = names
        for (i in rows.indices) {
            if (i !in exactAt && words.all { it in n[i] }) named += rows[i]
        }
        return exactAt.sorted().map { rows[it] } + named
    }

    fun byBarcode(barcode: String): OfflineItem? = StockSearch.barcodeVariants(barcode).firstNotNullOfOrNull { barcodeIndex[it] }

    /** Рядок за артикулом сайту (картка товару: «у вашому магазині N шт»). */
    fun byArticle(article: String?): OfflineItem? {
        val k = key(article.orEmpty())
        return if (k.isEmpty()) null else articleIndex[k]
    }

    companion object {
        const val LIFETIME_MS = 3L * 24 * 60 * 60 * 1000
        private val WHITESPACE = Regex("\\s+")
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

    /** Збережене не давніше ніж [maxAgeMs] тому — його можна показати одразу, ще до відповіді сайту. */
    suspend fun fresh(key: String, now: Long, maxAgeMs: Long): Saved? = get(key)?.takeIf { now - it.savedAt in 0..maxAgeMs }

    /** Усі збережені відповіді, найновіші першими — для пошуку без інтернету. */
    suspend fun all(): List<Saved> = index().mapNotNull { runCatching { get(it) }.getOrNull() }

    /**
     * Спершу мережа: вдалося — зберігаємо; немає мережі — остання збережена (з часом збереження).
     * Інша помилка або нічого не збережено — та сама помилка.
     */
    suspend fun remember(key: String, now: Long, fetch: suspend () -> String): Saved = try {
        val body = fetch()
        runCatching { put(key, body, now) }
        Saved(body, 0)
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        (if (e.isNetworkFailure()) runCatching { get(key) }.getOrNull() else null) ?: throw e
    }

    private suspend fun index(): List<String> =
        store.get(indexKey)?.let { runCatching { json.decodeFromString(ListSerializer(String.serializer()), it) }.getOrNull() }.orEmpty()

    @Serializable
    data class Saved(val body: String, val savedAt: Long)
}

/**
 * Товари, що вже траплялися в збережених списках (пошук, каталог): усі слова запиту — в назві
 * або артикулі, точний артикул — першим. Один товар — один раз.
 */
fun <T> savedMatches(lists: List<List<T>>, query: String, id: (T) -> String, name: (T) -> String, article: (T) -> String?): List<T> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return emptyList()
    val words = q.split(Regex("\\s+"))
    fun key(s: String) = s.filter(Char::isLetterOrDigit).lowercase()
    val qKey = key(q)
    val seen = HashSet<String>()
    val exact = mutableListOf<T>()
    val named = mutableListOf<T>()
    for (list in lists) for (item in list) {
        if (!seen.add(id(item))) continue
        val art = article(item).orEmpty()
        when {
            qKey.isNotEmpty() && key(art) == qKey -> exact += item
            words.all { w -> name(item).lowercase().contains(w) || art.lowercase().contains(w) } -> named += item
        }
    }
    return exact + named
}
