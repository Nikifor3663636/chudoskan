package ua.chudo.shared.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.yield
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Запит застосунку до GraphQL сайту → що з ним робити без інтернету (як OfflineGraphql на Android).
 * Відповідаємо у форматі сайту — ядро розбирає копію так само, як живу відповідь.
 */
object OfflineGraphql {
    sealed interface Ask
    data class Search(val query: String, val limit: Int) : Ask
    data class Details(val urlKey: String) : Ask
    data class Category(val id: Int, val limit: Int) : Ask
    data class Route(val path: String) : Ask
    /** Фільтри категорії: без інтернету — порожньо, і пункт меню з фільтром шукається за назвою (як і зараз). */
    data object FilterOptions : Ask

    private val json = Json { ignoreUnknownKeys = true }

    fun parse(body: String): Ask? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val query = (root["query"] as? JsonPrimitive)?.contentOrNull ?: return null
        val vars = root["variables"] as? JsonObject ?: JsonObject(emptyMap())
        fun str(k: String) = (vars[k] as? JsonPrimitive)?.contentOrNull
        fun int(k: String, default: Int) = ((vars[k] as? JsonPrimitive)?.intOrNull ?: default).coerceIn(1, 500)
        return when {
            "route(url:" in query -> str("u")?.let { Route(routePath(it)) }
            "aggregations" in query -> FilterOptions
            "url_key:{eq:\$k}" in query -> str("k")?.let(::Details)
            "filter:{category_uid:{eq:\$c}}," in query -> str("c")?.let(::categoryId)?.let { Category(it, int("n", 60)) }
            "products(search:\$q" in query -> str("q")?.takeIf { it.isNotBlank() }?.let { Search(it, int("n", 20)) }
            else -> null
        }
    }

    /** uid категорії сайту — base64(id): «Mjc=» → 27. */
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    fun categoryId(uid: String): Int? = runCatching { kotlin.io.encoding.Base64.decode(uid).decodeToString().toInt() }.getOrNull()

    fun routePath(url: String): String = url.substringBefore('?').substringBefore('#').trim('/').removeSuffix(".html")

    fun key(s: String): String = s.filter(Char::isLetterOrDigit).lowercase()

    fun words(query: String): List<String> = query.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }

    fun merge(summary: JsonObject, details: JsonObject?): JsonObject = if (details == null) summary else JsonObject(summary + details)

    fun products(items: List<JsonObject>, total: Int = items.size): String = buildJsonObject {
        put("data", buildJsonObject { put("products", buildJsonObject { put("total_count", total); put("items", JsonArray(items)) }) })
    }.toString()

    fun route(uid: String?, count: Int): String = buildJsonObject {
        put("data", buildJsonObject {
            put("route", if (uid == null) JsonNull else buildJsonObject { put("__typename", "CategoryTree"); put("uid", uid); put("product_count", count) })
        })
    }.toString()

    const val NO_FILTERS = """{"data":{"products":{"aggregations":[]}}}"""
}

/** Рядок public.site_catalog_changes. */
@Serializable
data class SiteCopyRow(
    val id: Int,
    @SerialName("url_key") val urlKey: String,
    val article: String = "",
    val name: String = "",
    val summary: JsonObject,
    val details: JsonObject? = null,
    @SerialName("updated_at") val updatedAt: String,
)

/** Товар у копії для пошуку: id, url_key, ключ артикула, артикул і назва малими, категорії «,27,30,», товар зі списку. */
@Serializable
data class SiteCopyEntry(val id: Int, val u: String, val k: String, val a: String, val n: String, val c: String, val s: String)

@Serializable
private data class SiteCopyMeta(val at: String? = null, val id: Int = 0, val syncedAt: Long = 0, val count: Int = 0, val withDetails: Int = 0)

/**
 * Повна копія каталогу сайту на пристрої (веб — IndexedDB): без інтернету пошук, каталог і картки
 * по всіх ~26 тис. товарах, а не лише по відкритих раніше. Фото — лише ті, що вже бачили.
 * Сховище поділене на [BUCKETS] частин (товари для пошуку й повні картки окремо), щоб не тримати десятки МБ одним записом.
 */
class SiteCopy(private val store: TextStore, private val rpc: suspend (String, JsonObject) -> String, private val get: suspend (String) -> String) {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val lock = Mutex()
    private var index: List<SiteCopyEntry>? = null
    private var photos: Map<String, String>? = null
    private var byUrl: Map<String, SiteCopyEntry>? = null

    private val entries = ListSerializer(SiteCopyEntry.serializer())
    private val details = MapSerializer(String.serializer(), String.serializer())

    /** Метадані — у пам'яті після першого читання: фото й відповіді без інтернету читали їх зі сховища на кожен запит. */
    private var cachedMeta: SiteCopyMeta? = null
    private suspend fun meta(): SiteCopyMeta = cachedMeta
        ?: (store.get(META)?.let { runCatching { json.decodeFromString(SiteCopyMeta.serializer(), it) }.getOrNull() } ?: SiteCopyMeta())
            .also { cachedMeta = it }
    private suspend fun saveMeta(m: SiteCopyMeta) {
        store.put(META, json.encodeToString(SiteCopyMeta.serializer(), m))
        cachedMeta = m
    }

    suspend fun status(): Triple<Int, Int, Long> = meta().let { Triple(it.count, it.withDetails, it.syncedAt) }

    private fun bucket(id: Int) = ((id % BUCKETS) + BUCKETS) % BUCKETS

    private suspend fun loadEntries(b: Int): MutableMap<Int, SiteCopyEntry> =
        store.get("$PREFIX:s:$b")?.let { runCatching { json.decodeFromString(entries, it) }.getOrNull() }.orEmpty().associateByTo(LinkedHashMap()) { it.id }

    private suspend fun loadDetails(b: Int): MutableMap<String, String> =
        store.get("$PREFIX:d:$b")?.let { runCatching { json.decodeFromString(details, it) }.getOrNull() }.orEmpty().toMutableMap()

    /**
     * Пора оновити (12 год) — тихо забираємо зміни; помилка — наступного разу.
     * Копії ще немає — нічого не робимо: перше завантаження (десятки МБ) лише кнопкою «Оновити зараз»
     * в «Сканер і офлайн». Інакше кожен телефон сам качав і перебудовував увесь каталог — застосунок гальмував.
     */
    suspend fun syncIfDue(now: Long): Boolean {
        val m = meta()
        if (m.at == null && m.syncedAt == 0L) return false
        if (now - m.syncedAt < REFRESH_MS) return false
        return try { sync(now); true } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { false }
    }

    /** Зміни з бази сторінками; записуємо пачками по ~5000 товарів (перерване продовжиться з того ж місця). */
    suspend fun sync(now: Long): Int = lock.withLock {
        var m = meta()
        var got = 0
        val pending = ArrayList<SiteCopyRow>()
        while (true) {
            val page = json.decodeFromString(ListSerializer(SiteCopyRow.serializer()), rpc("site_catalog_changes", buildJsonObject {
                put("p_after_at", m.at); put("p_after_id", m.id); put("p_limit", PAGE)
            }))
            if (page.isNotEmpty()) {
                pending += page
                got += page.size
                m = m.copy(at = page.last().updatedAt, id = page.last().id)
            }
            if (pending.size >= FLUSH || page.size < PAGE) {
                write(pending)
                pending.clear()
                saveMeta(m)
            }
            if (page.size < PAGE) break
        }
        removeGone(json.decodeFromString(ListSerializer(Int.serializer()), rpc("site_catalog_ids", JsonObject(emptyMap()))))
        saveCategories()
        index = null
        photos = null
        prices = null
        byUrl = null
        var all = 0
        var withDetails = 0
        for (b in 0 until BUCKETS) {
            all += loadEntries(b).size
            withDetails += loadDetails(b).size
            yield()
        }
        saveMeta(m.copy(syncedAt = now, count = all, withDetails = withDetails))
        got
    }

    private suspend fun write(rows: List<SiteCopyRow>) {
        for ((b, part) in rows.groupBy { bucket(it.id) }) {
            val s = loadEntries(b)
            val d = loadDetails(b)
            for (r in part) {
                val cats = (r.summary["categories"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.get("id")?.jsonPrimitive?.intOrNull }
                s[r.id] = SiteCopyEntry(r.id, r.urlKey, OfflineGraphql.key(r.article), r.article.lowercase(), r.name.lowercase(),
                    cats.joinToString(",", ",", ","), r.summary.toString())
                if (r.details != null) d[r.id.toString()] = r.details.toString() else d.remove(r.id.toString())
            }
            store.put("$PREFIX:s:$b", json.encodeToString(entries, s.values.toList()))
            store.put("$PREFIX:d:$b", json.encodeToString(details, d))
            // Між частинами — віддати хід інтерфейсу: розбір і запис мегабайт JSON інакше блокує екран (веб — один потік).
            yield()
        }
    }

    /** Товари, яких уже немає в базі; підозріло короткий список (<90% копії) — нічого не видаляємо. */
    private suspend fun removeGone(ids: List<Int>) {
        val keep = ids.toHashSet()
        if (keep.isEmpty() || keep.size < 0.9 * meta().count) return
        for (b in 0 until BUCKETS) {
            val s = loadEntries(b)
            val gone = s.keys.filter { it !in keep }
            yield()
            if (gone.isEmpty()) continue
            gone.forEach { s.remove(it) }
            val d = loadDetails(b)
            gone.forEach { d.remove(it.toString()) }
            store.put("$PREFIX:s:$b", json.encodeToString(entries, s.values.toList()))
            store.put("$PREFIX:d:$b", json.encodeToString(details, d))
        }
    }

    @Serializable
    private data class Cat(val uid: String, @SerialName("url_path") val urlPath: String)

    private suspend fun saveCategories() {
        val all = mutableListOf<Cat>()
        while (true) {
            val page = json.decodeFromString(ListSerializer(Cat.serializer()), get("site_catalog_categories?select=uid,url_path&order=uid&limit=1000&offset=${all.size}"))
            all += page
            if (page.size < 1000) break
        }
        if (all.size >= 100) store.put("$PREFIX:cat", json.encodeToString(details, all.associate { it.urlPath to it.uid }))
    }

    private suspend fun all(): List<SiteCopyEntry> = index ?: (0 until BUCKETS).flatMap { loadEntries(it).values }.also { index = it }

    /**
     * Фото товару з копії сайту — без запиту на сайт: за кодом 1С (BOC… у назві файлу фото сайту) або артикулом.
     * `null` — копії немає або такого товару на сайті немає.
     */
    suspend fun photo(code: String, article: String): String? {
        if (meta().count == 0) return null
        val map = photos ?: photoIndex(all()).also { photos = it }
        val c = code.trim().lowercase()
        val a = OfflineGraphql.key(article)
        return (if (c.isNotEmpty()) map["c:$c"] else null) ?: if (a.isNotEmpty()) map["a:$a"] else null
    }

    /**
     * Ціна на сайті з копії — без запиту: за кодом 1С (з назви файлу фото) або артикулом.
     * Для товарів, яких немає у файлі цін магазину. `null` — копії немає або товару на сайті немає.
     */
    suspend fun price(code: String, article: String): Double? {
        if (meta().count == 0) return null
        val map = prices ?: priceIndex(all()).also { prices = it }
        val c = code.trim().lowercase()
        val a = OfflineGraphql.key(article)
        return (if (c.isNotEmpty()) map["c:$c"] else null) ?: if (a.isNotEmpty()) map["a:$a"] else null
    }
    private var prices: Map<String, Double>? = null

    /** Відповідь сайту на [body] з копії; `null` — копії немає або такий запит без інтернету не відтворити. */
    suspend fun answer(body: String): String? {
        val ask = OfflineGraphql.parse(body) ?: return null
        if (meta().count == 0) return null
        return when (ask) {
            is OfflineGraphql.Search -> search(ask.query, ask.limit)
            is OfflineGraphql.Details -> details(ask.urlKey)
            is OfflineGraphql.Category -> category(ask.id, ask.limit)
            is OfflineGraphql.Route -> route(ask.path)
            OfflineGraphql.FilterOptions -> OfflineGraphql.NO_FILTERS
        }
    }

    private fun obj(s: String): JsonObject = json.parseToJsonElement(s).jsonObject

    private suspend fun search(query: String, limit: Int): String {
        val key = OfflineGraphql.key(query)
        val words = OfflineGraphql.words(query).take(8)
        val items = all()
        val exact = if (key.isEmpty()) emptyList() else items.filter { it.k == key }
        val named = items.filter { e -> e.k != key && words.isNotEmpty() && words.all { w -> w in e.n || w in e.a } }
            .sortedWith(compareBy({ it.n.length }, { it.id }))
        return OfflineGraphql.products((exact + named).take(limit).map { obj(it.s) })
    }

    private suspend fun details(urlKey: String): String {
        // Покажчик url_key → товар — один раз на копію, а не перебір ~26 тис. товарів на кожну картку.
        val map = byUrl ?: all().let { list -> HashMap<String, SiteCopyEntry>(list.size * 2).also { m -> list.forEach { m.getOrPut(it.u) { it } } } }
            .also { byUrl = it }
        val e = map[urlKey] ?: return OfflineGraphql.products(emptyList())
        val d = loadDetails(bucket(e.id))[e.id.toString()]?.let(::obj)
        return OfflineGraphql.products(listOf(OfflineGraphql.merge(obj(e.s), d)))
    }

    private suspend fun category(id: Int, limit: Int): String {
        val tag = ",$id,"
        val found = all().filter { tag in it.c }
        return OfflineGraphql.products(found.sortedBy { it.n }.take(limit).map { obj(it.s) }, found.size)
    }

    private suspend fun route(path: String): String {
        val uid = store.get("$PREFIX:cat")?.let { runCatching { json.decodeFromString(details, it) }.getOrNull() }?.get(path)
        val count = uid?.let(OfflineGraphql::categoryId)?.let { id -> all().count { ",$id," in it.c } } ?: 0
        return OfflineGraphql.route(uid, count)
    }

    private companion object {
        const val PREFIX = "site-copy"
        const val META = "$PREFIX:meta"
        const val BUCKETS = 32
        const val PAGE = 500
        const val FLUSH = 5000
        const val REFRESH_MS = 12L * 60 * 60 * 1000
    }
}

// summary зберігається як JsonObject.toString() — без пробілів і без екранування «/».
private val SMALL_IMAGE = Regex(""""small_image":\{"url":"([^"]+)"""")
private val BOC_FILE = Regex("""/(boc[0-9]+)[_.][^/]*$""", RegexOption.IGNORE_CASE)

/**
 * Покажчик фото копії сайту: «c:boc335391» (код 1С із назви файлу фото) і «a:21276» (артикул) → адреса фото.
 * Заглушку сайту (placeholder) не беремо; з кількох товарів з одним кодом — перший.
 */
internal fun photoIndex(entries: List<SiteCopyEntry>): Map<String, String> {
    val out = HashMap<String, String>()
    for (e in entries) {
        val url = SMALL_IMAGE.find(e.s)?.groupValues?.get(1) ?: continue
        if ("placeholder" in url) continue
        BOC_FILE.find(url)?.groupValues?.get(1)?.lowercase()?.let { out.getOrPut("c:$it") { url } }
        if (e.k.isNotEmpty()) out.getOrPut("a:${e.k}") { url }
    }
    return out
}

private val FINAL_PRICE = Regex(""""final_price":\{"value":([0-9]+(?:\.[0-9]+)?)""")

/** Покажчик цін копії сайту: «c:boc335391» (код 1С з назви файлу фото) і «a:21276» (артикул) → ціна на сайті. */
internal fun priceIndex(entries: List<SiteCopyEntry>): Map<String, Double> {
    val out = HashMap<String, Double>()
    for (e in entries) {
        val price = FINAL_PRICE.find(e.s)?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it > 0 } ?: continue
        SMALL_IMAGE.find(e.s)?.groupValues?.get(1)?.let { BOC_FILE.find(it) }?.groupValues?.get(1)?.lowercase()
            ?.let { out.getOrPut("c:$it") { price } }
        if (e.k.isNotEmpty()) out.getOrPut("a:${e.k}") { price }
    }
    return out
}
