package ua.chudo.scanner.data

import android.content.Context
import androidx.core.content.contentValuesOf
import androidx.core.content.edit
import androidx.core.database.sqlite.transaction
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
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
import java.util.Locale

/** Рядок public.site_catalog_changes: товар сайту — як у списках ([summary]) і повна картка ([details]). */
@Serializable
internal data class SiteCatalogRow(
    val id: Int,
    @SerialName("url_key") val urlKey: String,
    val article: String = "",
    val name: String = "",
    val summary: JsonObject,
    val details: JsonObject? = null,
    @SerialName("updated_at") val updatedAt: String,
)

@Serializable
internal data class SiteCategoryRow(val uid: String, val id: Int, @SerialName("url_path") val urlPath: String)

/**
 * Запит застосунку до GraphQL сайту → що з ним робити без інтернету. Відповідаємо в тому ж форматі,
 * що й сайт, — тоді ядро (parseSearch / parseDetails / parseRouteCategory) розбирає копію так само.
 */
internal object OfflineGraphql {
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
        val query = root["query"]?.jsonPrimitive?.contentOrNull ?: return null
        val vars = root["variables"] as? JsonObject ?: JsonObject(emptyMap())
        fun str(k: String) = (vars[k] as? JsonPrimitive)?.contentOrNull
        fun int(k: String, default: Int) = ((vars[k] as? JsonPrimitive)?.intOrNull ?: default).coerceIn(1, 500)
        return when {
            "route(url:" in query -> str("u")?.let { Route(routePath(it)) }
            "aggregations" in query -> FilterOptions
            "url_key:{eq:\$k}" in query -> str("k")?.let(::Details)
            // Лише категорія, без фільтрів за атрибутами (їх без інтернету не відтворити).
            "filter:{category_uid:{eq:\$c}}," in query -> str("c")?.let(::categoryId)?.let { Category(it, int("n", 60)) }
            "products(search:\$q" in query -> str("q")?.takeIf { it.isNotBlank() }?.let { Search(it, int("n", 20)) }
            else -> null
        }
    }

    /** uid категорії сайту — base64(id): «Mjc=» → 27. */
    fun categoryId(uid: String): Int? =
        runCatching { String(java.util.Base64.getDecoder().decode(uid)).toInt() }.getOrNull()

    /** «/konstruktory.html?x» → «konstruktory» (url_path категорії). */
    fun routePath(url: String): String =
        url.substringBefore('?').substringBefore('#').trim('/').removeSuffix(".html")

    /** Ключ артикула: лише літери й цифри, малими. */
    fun key(s: String): String = s.filter(Char::isLetterOrDigit).lowercase(Locale.ROOT)

    fun words(query: String): List<String> = query.lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotBlank() }

    /** Картка = товар зі списку + повна картка (опис, характеристики, галерея, категорії з назвами). */
    fun merge(summary: JsonObject, details: JsonObject?): JsonObject =
        if (details == null) summary else JsonObject(summary + details)

    fun products(items: List<JsonObject>, total: Int = items.size): String = buildJsonObject {
        put("data", buildJsonObject {
            put("products", buildJsonObject {
                put("total_count", total)
                put("items", JsonArray(items))
            })
        })
    }.toString()

    fun route(uid: String?, count: Int): String = buildJsonObject {
        put("data", buildJsonObject {
            put("route", if (uid == null) JsonNull else buildJsonObject {
                put("__typename", "CategoryTree"); put("uid", uid); put("product_count", count)
            })
        })
    }.toString()

    const val NO_FILTERS = """{"data":{"products":{"aggregations":[]}}}"""
}

private val FINAL_PRICE = Regex(""""final_price":\{"value":([0-9]+(?:\.[0-9]+)?)""")

/** Ціна на сайті з товару копії (summary): `price_range.minimum_price.final_price.value`; немає чи 0 — `null`. */
internal fun siteFinalPrice(summary: String): Double? =
    FINAL_PRICE.find(summary)?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it > 0 }

private val SMALL_IMAGE = Regex(""""small_image":\{"url":"([^"]+)"""")

/** Фото зі списку сайту (summary): `small_image.url`; заглушка сайту чи немає — `null`. */
internal fun siteSmallImage(summary: String): String? =
    SMALL_IMAGE.find(summary)?.groupValues?.get(1)?.replace("\\/", "/")?.takeIf { "/placeholder/" !in it }

/**
 * Повна копія каталогу сайту на телефоні (~26 тис. товарів з картками): без інтернету пошук, каталог
 * і картки працюють по всіх товарах, а не лише по відкритих раніше. Фото — лише ті, що вже бачили.
 * Копію щоночі оновлює база (public.site_catalog); телефон забирає зміни раз на 12 год, сам — лише по Wi-Fi.
 */
class SiteCatalog(context: Context, val online: () -> Boolean, private val unmetered: () -> Boolean) {
    private val db = Db(context.applicationContext)
    private val prefs = context.applicationContext.getSharedPreferences("site-catalog", Context.MODE_PRIVATE)
    private val syncLock = Mutex()

    val syncedAt: Long get() = prefs.getLong(SYNCED_AT, 0)

    suspend fun count(): Int = withContext(Dispatchers.IO) { scalar("select count(*) from p") }

    suspend fun withDetails(): Int = withContext(Dispatchers.IO) { scalar("select count(*) from p where details is not null") }

    private fun scalar(sql: String, vararg args: String): Int =
        db.readableDatabase.rawQuery(sql, args).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    /** Пора оновити (12 год) і є Wi-Fi — тихо забираємо зміни. Помилка — спробуємо наступного разу. */
    suspend fun syncIfDue(now: Long = System.currentTimeMillis()): Boolean {
        if (!Backend.isSupabase || now - syncedAt < REFRESH_MS || !unmetered()) return false
        return try {
            sync()
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    /** Забрати зміни з бази сторінками (перерване продовжиться з того ж місця), прибрати зняті з сайту. */
    suspend fun sync(): Int = syncLock.withLock {
        withContext(Dispatchers.IO) {
            val api = Supabase.client.postgrest
            var at = prefs.getString(CURSOR_AT, null)
            var id = prefs.getInt(CURSOR_ID, 0)
            var got = 0
            while (true) {
                val page = api.rpc("site_catalog_changes", buildJsonObject {
                    put("p_after_at", at); put("p_after_id", id); put("p_limit", PAGE)
                }).decodeList<SiteCatalogRow>()
                if (page.isEmpty()) break
                save(page)
                at = page.last().updatedAt
                id = page.last().id
                prefs.edit { putString(CURSOR_AT, at); putInt(CURSOR_ID, id) }
                got += page.size
                if (page.size < PAGE) break
            }
            removeGone(api.rpc("site_catalog_ids").decodeAs<List<Int>>())
            saveCategories()
            prefs.edit { putLong(SYNCED_AT, System.currentTimeMillis()) }
            got
        }
    }

    private fun save(rows: List<SiteCatalogRow>) {
        db.writableDatabase.transaction {
            for (r in rows) {
                val cats = (r.summary["categories"] as? JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonObject)?.get("id")?.jsonPrimitive?.intOrNull }
                insertWithOnConflict(
                    "p", null,
                    contentValuesOf(
                        "id" to r.id, "url_key" to r.urlKey, "art_key" to OfflineGraphql.key(r.article),
                        "art_lc" to r.article.lowercase(Locale.ROOT), "name_lc" to r.name.lowercase(Locale.ROOT),
                        "cats" to cats.joinToString(",", ",", ","), "summary" to r.summary.toString(), "details" to r.details?.toString(),
                    ),
                    SQLiteDatabase.CONFLICT_REPLACE,
                )
            }
        }
    }

    /** Товари, яких уже немає в базі. Підозріло короткий список (<90% копії) — нічого не видаляємо. */
    private fun removeGone(ids: List<Int>) {
        if (ids.isEmpty() || ids.size < 0.9 * scalar("select count(*) from p")) return
        db.writableDatabase.transaction {
            execSQL("create temp table if not exists keep (id integer primary key)")
            execSQL("delete from keep")
            val ins = compileStatement("insert or ignore into keep (id) values (?)")
            for (i in ids) { ins.bindLong(1, i.toLong()); ins.executeInsert() }
            execSQL("delete from p where id not in (select id from keep)")
        }
    }

    private suspend fun saveCategories() {
        val all = mutableListOf<SiteCategoryRow>()
        while (true) {
            val page = Supabase.client.from("site_catalog_categories").select {
                range(all.size.toLong(), all.size + 999L)
            }.decodeList<SiteCategoryRow>()
            all += page
            if (page.size < 1000) break
        }
        if (all.size < 100) return
        db.writableDatabase.transaction {
            delete("cat", null, null)
            for (c in all) insert("cat", null, contentValuesOf("uid" to c.uid, "id" to c.id, "url_path" to c.urlPath))
        }
    }

    /** Відповідь сайту на [body] з копії; `null` — копії немає або такий запит без інтернету не відтворити. */
    suspend fun answer(body: String): String? = withContext(Dispatchers.IO) {
        val ask = OfflineGraphql.parse(body) ?: return@withContext null
        if (scalar("select exists(select 1 from p)") == 0) return@withContext null
        when (ask) {
            is OfflineGraphql.Search -> search(ask.query, ask.limit)
            is OfflineGraphql.Details -> details(ask.urlKey)
            is OfflineGraphql.Category -> category(ask.id, ask.limit)
            is OfflineGraphql.Route -> route(ask.path)
            OfflineGraphql.FilterOptions -> OfflineGraphql.NO_FILTERS
        }
    }

    /**
     * Ціна на сайті з копії — без запиту: за артикулом або кодом 1С / назвою фото з 1С (у назві файлу фото сайту).
     * Для товарів, яких немає у файлі цін магазину. `null` — копії немає або товару на сайті немає.
     */
    suspend fun price(codes: List<String>, article: String): Double? = withContext(Dispatchers.IO) {
        val r = db.readableDatabase
        fun first(sql: String, vararg args: String): String? = r.rawQuery(sql, args).use { if (it.moveToFirst()) it.getString(0) else null }
        val key = OfflineGraphql.key(article)
        val byArticle = if (key.isEmpty()) null else first("select summary from p where art_key = ? limit 1", key)
        val summary = byArticle ?: codes.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.distinct().firstNotNullOfOrNull { c ->
            val esc = c.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
            first("select summary from p where summary like ? escape '\\' or summary like ? escape '\\' limit 1", "%/$esc\\_%", "%/$esc.%")
        }
        summary?.let(::siteFinalPrice)
    }

    /**
     * Фото товару з копії — без запиту в мережу: за назвою фото з 1С (є в назві файлу фото сайту),
     * далі за артикулом, якщо такий товар на сайті один. `null` — у копії не знайшли.
     */
    suspend fun image(photo: String?, article: String): String? = withContext(Dispatchers.IO) {
        val r = db.readableDatabase
        fun all(sql: String, vararg args: String): List<String> =
            r.rawQuery(sql, args).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        val byPhoto = photo?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }?.let { c ->
            val esc = c.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
            all("select summary from p where summary like ? escape '\\' or summary like ? escape '\\' limit 2", "%/$esc\\_%", "%/$esc.%")
                .mapNotNull(::siteSmallImage).distinct().singleOrNull()
        }
        val key = OfflineGraphql.key(article)
        byPhoto ?: if (key.isEmpty()) null else all("select summary from p where art_key = ? limit 2", key)
            .takeIf { it.size == 1 }?.firstOrNull()?.let(::siteSmallImage)
    }

    /** Фото всіх товарів копії (для пакета фото), сторінками за id. */
    suspend fun images(afterId: Int, limit: Int): List<Pair<Int, String>> = withContext(Dispatchers.IO) {
        db.readableDatabase.rawQuery("select id, summary from p where id > ? order by id limit $limit", arrayOf(afterId.toString())).use { c ->
            buildList { while (c.moveToNext()) add(c.getInt(0) to siteSmallImage(c.getString(1)).orEmpty()) }
        }
    }

    /** Як пошук сайту: спершу точний артикул, далі — усі слова запиту в назві чи артикулі (коротші назви вище). */
    private fun search(query: String, limit: Int): String {
        val r = db.readableDatabase
        val out = LinkedHashMap<Int, JsonObject>()
        val key = OfflineGraphql.key(query)
        if (key.isNotEmpty()) r.rawQuery("select id, summary from p where art_key = ? limit $limit", arrayOf(key)).use {
            while (it.moveToNext()) out[it.getInt(0)] = obj(it.getString(1))
        }
        val words = OfflineGraphql.words(query).take(8)
        if (words.isNotEmpty()) {
            val where = words.joinToString(" and ") { "(name_lc like ? escape '\\' or art_lc like ? escape '\\')" }
            val args = words.flatMap { w -> List(2) { "%" + w.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%" } }
            r.rawQuery("select id, summary from p where $where order by length(name_lc), id limit $limit", args.toTypedArray()).use {
                while (it.moveToNext() && out.size < limit) out.putIfAbsent(it.getInt(0), obj(it.getString(1)))
            }
        }
        return OfflineGraphql.products(out.values.toList())
    }

    private fun details(urlKey: String): String =
        db.readableDatabase.rawQuery("select summary, details from p where url_key = ? limit 1", arrayOf(urlKey)).use {
            OfflineGraphql.products(if (it.moveToFirst()) listOf(OfflineGraphql.merge(obj(it.getString(0)), it.getString(1)?.let(::obj))) else emptyList())
        }

    private fun category(id: Int, limit: Int): String {
        val like = "%,$id,%"
        val items = db.readableDatabase.rawQuery("select summary from p where cats like ? order by name_lc limit $limit", arrayOf(like)).use {
            buildList { while (it.moveToNext()) add(obj(it.getString(0))) }
        }
        return OfflineGraphql.products(items, scalar("select count(*) from p where cats like ?", like))
    }

    private fun route(path: String): String {
        val cat = db.readableDatabase.rawQuery("select uid, id from cat where url_path = ? limit 1", arrayOf(path)).use {
            if (it.moveToFirst()) it.getString(0) to it.getInt(1) else null
        }
        return OfflineGraphql.route(cat?.first, cat?.let { scalar("select count(*) from p where cats like ?", "%,${it.second},%") } ?: 0)
    }

    private fun obj(s: String): JsonObject = Supabase.json.parseToJsonElement(s).jsonObject

    private class Db(context: Context) : SQLiteOpenHelper(context, "site-catalog.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "create table p (id integer primary key, url_key text not null, art_key text not null, art_lc text not null, " +
                    "name_lc text not null, cats text not null, summary text not null, details text)",
            )
            db.execSQL("create index p_url on p (url_key)")
            db.execSQL("create index p_art on p (art_key)")
            db.execSQL("create table cat (uid text primary key, id integer not null, url_path text not null)")
            db.execSQL("create index cat_path on cat (url_path)")
        }

        override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = Unit
    }

    private companion object {
        const val PAGE = 500
        const val REFRESH_MS = 12L * 60 * 60 * 1000
        const val SYNCED_AT = "synced_at"
        const val CURSOR_AT = "cursor_at"
        const val CURSOR_ID = "cursor_id"
    }
}
