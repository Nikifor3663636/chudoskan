package ua.chudo.scanner.data

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.util.Date

/** Кількість у магазині мережі. */
data class StoreQty(val code: String, val name: String, val qty: Double)

/** Що показати співробітнику по товару із залишків мережі. */
data class NetAvailability(
    val barcode: String,
    val item: NetItem,
    /** Код свого магазину в 1С; `null` — магазин ще не прив'язано до складу. */
    val ownCode: String?,
    /** Кількість у своєму магазині (0 — немає); `null`, якщо свій код невідомий. */
    val own: Double?,
    /** Магазини того самого міста з кількістю > 0, за спаданням кількості. */
    val city: List<StoreQty>,
    val cityName: String?,
    val updatedAt: Date?,
)

object NetworkAvailability {
    /**
     * Той самий товар під іншим записом штрихкоду: UPC-A з 12 цифр сканер і пошук перетворюють на EAN-13
     * з нулем попереду (840148225510 → 0840148225510), а 1С зберігає як є. Спершу — точний, потім — інший запис.
     */
    fun barcodeVariants(bc: String): List<String> = when {
        bc.length == 13 && bc[0] == '0' -> listOf(bc, bc.substring(1))
        bc.length == 12 -> listOf(bc, "0$bc")
        else -> listOf(bc)
    }

    /**
     * Свій магазин — за кодом 1С; «магазини міста» — склади з тим самим city (без свого), кількість > 0,
     * за спаданням кількості, при рівній — за кодом.
     */
    fun of(barcode: String, item: NetItem, ownCode: String?, stores: Map<String, StoreDoc>, updatedAt: Date?): NetAvailability {
        val cityName = ownCode?.let { stores[it]?.city }?.trim()?.takeIf { it.isNotEmpty() }
        val city = if (cityName == null) emptyList() else item.q
            .filter { (code, qty) -> code != ownCode && qty > 0 && stores[code]?.city?.trim().equals(cityName, ignoreCase = true) }
            .map { (code, qty) -> StoreQty(code, stores[code]?.name?.ifBlank { null } ?: "ЧО $code", qty) }
            .sortedWith(compareByDescending<StoreQty> { it.qty }.thenBy { it.code })
        return NetAvailability(barcode, item, ownCode, ownCode?.let { item.q[it] ?: 0.0 }, city, cityName, updatedAt)
    }

    /** Код свого магазину: прив'язка stores/{код}.shopId, інакше shops/{shopId}.code1C. */
    fun ownCode(shopId: String, stores: Map<String, StoreDoc>, code1C: String?): String? =
        stores.entries.firstOrNull { it.value.shopId == shopId }?.key ?: code1C?.trim()?.ifEmpty { null }

    private val CODE = Regex("^[A-Za-z]{3}\\d{6}$")

    /** «BOC022446» — код 1С (BOC/BUK/DPK/ODR…). */
    fun isCode(q: String) = CODE.matches(q.trim())

    /**
     * Для адміна: товар у всіх магазинах мережі, де він є, — по містах. Своє місто першим, далі за кількістю
     * в місті; усередині міста — за спаданням кількості, потім за кодом.
     */
    fun byCity(item: NetItem, stores: Map<String, StoreDoc>, ownCode: String?): List<CityStock> {
        val ownCity = ownCode?.let { stores[it]?.city }?.trim()?.lowercase()
        return item.q.filter { (_, qty) -> qty > 0 }
            .map { (code, qty) -> Triple(stores[code]?.city?.trim()?.ifEmpty { null } ?: "Інше", code, qty) }
            // «Київ» і « київ » — одне місто; назва — з великої літери, як у більшості складів.
            .groupBy { it.first.lowercase() }
            .map { (city, list) ->
                CityStock(
                    list.map { it.first }.groupingBy { it }.eachCount().entries
                        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { !it.key.first().isUpperCase() }).first().key,
                    list.map { (_, code, qty) -> StoreQty(code, stores[code]?.name?.ifBlank { null } ?: "ЧО $code", qty) }
                        .sortedWith(compareByDescending<StoreQty> { it.qty }.thenBy { it.code }),
                    own = city.lowercase() == ownCity,
                )
            }
            .sortedWith(compareByDescending<CityStock> { it.own }.thenByDescending { it.total }.thenBy { it.city })
    }

    /** Склади для вибору «Що в магазині»: за номером ЧО. */
    fun storeChoices(stores: Map<String, StoreDoc>): List<Pair<String, StoreDoc>> =
        stores.entries.sortedWith(compareBy({ it.key.toIntOrNull() ?: Int.MAX_VALUE }, { it.key })).map { it.key to it.value }
}

/** Магазини одного міста з кількістю товару. */
data class CityStock(val city: String, val stores: List<StoreQty>, val own: Boolean = false) {
    val total: Double get() = stores.sumOf { it.qty }
}

/** Товар у вибраному магазині: штрихкод, дані 1С і кількість саме там. */
data class StoreItem(val barcode: String, val item: NetItem, val qty: Double)

/**
 * Читання залишків мережі: товар — ОДНЕ читання `stock/{штрихкод}`; склади (`stores`), `meta/stock`
 * і код свого магазину читаються раз на сесію й тримаються в пам'яті.
 */
class NetworkStockLookup(
    private val db: FirebaseFirestore,
    /** Залишки мережі на телефоні: без інтернету (або запит не дійшов) — відповідь з копії. */
    private val copy: NetworkStockCopy? = null,
    private val online: () -> Boolean = { true },
) {
    /** Спершу база; без мережі чи помилка запиту — копія на телефоні (якщо вона вміє відповісти). */
    private suspend fun <T> live(fromCopy: suspend (NetworkStockIndex) -> T?, query: suspend () -> T): T {
        val c = if (copy != null && Backend.isSupabase) copy.index() else null
        if (c != null && !online()) fromCopy(c)?.let { return it }
        return try {
            query()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            c?.let { fromCopy(it) } ?: throw e
        }
    }

    private val lock = Mutex()
    private var stores: Map<String, StoreDoc>? = null
    private var updatedAt: Date? = null
    private var metaLoaded = false
    private val code1C = HashMap<String, String?>()

    /** Один запит на всі склади за сесію. */
    suspend fun stores(): Map<String, StoreDoc> = lock.withLock {
        stores ?: if (Backend.isSupabase) live({ it.stores.takeIf { s -> s.isNotEmpty() } }) { SupabaseStock.stores() }.also { stores = it } else db.collection(NetworkStockRepository.STORES).get().await().documents.associate {
            it.id to StoreDoc(it.getString("name").orEmpty(), it.getString("city").orEmpty(), it.getString("shopId")?.ifEmpty { null })
        }.also { stores = it }
    }

    private var changedAfter: com.google.firebase.Timestamp? = null

    private suspend fun loadMeta() = lock.withLock {
        if (!metaLoaded && Backend.isSupabase) {
            updatedAt = runCatching { live({ it.updatedAt }) { SupabaseStock.info()?.updatedAt } }.getOrNull()
            metaLoaded = true
        }
        if (!metaLoaded) {
            runCatching { db.collection(NetworkStockRepository.META).document(NetworkStockRepository.STOCK).get().await() }.getOrNull()?.let { d ->
                updatedAt = d.getTimestamp("updatedAt")?.toDate()
                changedAfter = d.getTimestamp("changedAfter")
            }
            metaLoaded = true
        }
    }

    private suspend fun updatedAt(): Date? { loadMeta(); return updatedAt }

    /**
     * Підсумок останнього завантаження залишків мережі (коли, хто, скільки товарів і магазинів) — для всіх
     * підтверджених співробітників, не лише адміна. `null` — ще не завантажували.
     */
    suspend fun info(): NetworkStockInfo? =
        if (Backend.isSupabase) SupabaseStock.info()
        else db.collection(NetworkStockRepository.META).document(NetworkStockRepository.STOCK).get().await().takeIf { it.exists() }?.let { d ->
            NetworkStockInfo(d.getTimestamp("updatedAt")?.toDate(), d.getString("updatedBy"), d.getLong("items")?.toInt() ?: 0, d.getLong("stores")?.toInt() ?: 0)
        }

    /** Коли востаннє завантажували залишки мережі (meta/stock.updatedAt); `null` — ще ні. */
    suspend fun lastUpdated(): Date? = updatedAt()

    /**
     * «Змінені з минулого завантаження», які є у своєму магазині: `stock where updatedAt > changedAfter`
     * (до [limit] читань). Першого завантаження ще не порівнювали — порожньо.
     */
    suspend fun changedSinceLastImport(shopId: String, limit: Long = 500): List<NetAvailability> {
        loadMeta()
        if (Backend.isSupabase) {
            val own = ownCode(shopId) ?: return emptyList()
            return SupabaseStock.changedLastImport(own, limit).map { availability(shopId, it.barcode, it.item()) }.sortedBy { it.item.name }
        }
        val after = changedAfter ?: return emptyList()
        val own = ownCode(shopId) ?: return emptyList()
        val docs = db.collection(NetworkStockRepository.STOCK).whereGreaterThan("updatedAt", after).limit(limit).get().await().documents
        return docs.mapNotNull { d -> d.toNetItem()?.takeIf { (it.q[own] ?: 0.0) > 0 }?.let { availability(shopId, d.id, it) } }
            .sortedBy { it.item.name }
    }

    /** Код «ЧО NN» магазину [shopId]; `null` — магазин не прив'язано до складу 1С. */
    suspend fun storeCode(shopId: String): String? = ownCode(shopId)

    private suspend fun ownCode(shopId: String): String? {
        val all = stores()
        all.entries.firstOrNull { it.value.shopId == shopId }?.let { return it.key }
        if (shopId.isEmpty()) return null
        val c = lock.withLock {
            if (shopId !in code1C) {
                code1C[shopId] = runCatching {
                    if (Backend.isSupabase) return@runCatching live({ it.file.ownCodes[shopId] }) { SupabaseStock.code1C(shopId) }
                    db.collection(NetworkStockRepository.SHOPS).document(shopId).get().await().getString("code1C")
                }.getOrNull()
            }
            code1C[shopId]
        }
        return NetworkAvailability.ownCode(shopId, all, c)
    }

    /** Після завантаження залишків — перечитати склади й дату. */
    suspend fun invalidate() = lock.withLock { stores = null; metaLoaded = false; code1C.clear() }

    /**
     * Товар за штрихкодом: із залишків 1С, а якщо його немає в жодному ЧО — з довідника номенклатури
     * (кількість 0, «немає в наявності»; лише з інтернетом). `null` — штрихкоду немає ні там, ні там.
     */
    suspend fun byBarcode(shopId: String, barcode: String): NetAvailability? =
        stockByBarcode(shopId, barcode)
            ?: runCatching { knownByBarcode(shopId, barcode) }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else null }

    /** Лише залишки 1С; `null` — товару з таким штрихкодом немає в залишках. */
    private suspend fun stockByBarcode(shopId: String, barcode: String): NetAvailability? {
        val digits = barcode.filter(Char::isDigit).ifEmpty { return null }
        // Скан — один запит за штрихкодом; інший запис UPC-A/EAN-13 — лише коли точного немає.
        for (bc in NetworkAvailability.barcodeVariants(digits)) {
            val item = if (Backend.isSupabase) live({ c -> c.barcode(bc)?.item() ?: NO_ITEM }) { SupabaseStock.byBarcode(bc) ?: NO_ITEM }.takeIf { it !== NO_ITEM }
            else db.collection(NetworkStockRepository.STOCK).document(bc).get().await().toNetItem()
            if (item != null) return availability(shopId, bc, item)
        }
        return null
    }

    /**
     * Товар за кодом 1С (BOC…): із залишків, інакше з довідника номенклатури (кількість 0).
     * Штрихкод — справжній із залишків чи довідника, щоб далі знайти товар на сайті й надрукувати цінник.
     */
    suspend fun byCodeOrKnown(shopId: String, code: String): NetAvailability? {
        val c = code.trim().uppercase()
        if (!NetworkAvailability.isCode(c)) return null
        byCode(shopId, c).firstOrNull()?.let { return it }
        val r = nomenclature(c).firstOrNull { it.code.equals(c, ignoreCase = true) } ?: return null
        for (b in r.barcodes) runCatching { stockByBarcode(shopId, b) }.getOrNull()?.let { return it }
        val bc = r.barcodes.firstNotNullOfOrNull { ua.chudo.scanner.print.Ean13.normalize(it) } ?: r.barcodes.firstOrNull().orEmpty()
        return availability(shopId, bc, NetItem(r.title, r.code, r.article, emptyMap()))
    }

    /** Пошук за кодом 1С (BOC…) або артикулом: `stock where code ==` / `article ==`. */
    suspend fun byCode(shopId: String, code: String): List<NetAvailability> =
        query(shopId, "code", code.trim().uppercase())

    /**
     * Кількість у своєму магазині для цілого списку товарів — пачками, з пам'яттю на 5 хв (Firestore — по 30).
     * Ключ — [stockArticleKey]; 0 — 1С знає товар, але в магазині його немає; невідомих 1С у відповіді немає.
     */
    suspend fun ownByArticles(shopId: String, articles: List<String>): Map<String, Double> {
        val code = ownCode(shopId) ?: return emptyMap()
        val clean = articles.map(String::trim).filter(String::isNotEmpty).distinct()
        if (clean.isEmpty()) return emptyMap()
        if (Backend.isSupabase) return ownSupabase(code, clean)
        val items = clean.chunked(30).flatMap { chunk ->
            db.collection(NetworkStockRepository.STOCK).whereIn("article", chunk).limit(300).get().await().documents.mapNotNull { it.toNetItem() }
        }
        return ownByArticle(items, code)
    }

    private val shopStock = ShopStockCache()

    private suspend fun ownSupabase(code: String, clean: List<String>): Map<String, Double> {
        val keys = clean.map(::stockArticleKey).filter(String::isNotEmpty).distinct()
        val ask = shopStock.missing(code, keys, System.currentTimeMillis())
        for (group in clean.filter { stockArticleKey(it) in ask }.chunked(ShopStockCache.CHUNK).chunked(ShopStockCache.PARALLEL)) {
            val parts = kotlinx.coroutines.coroutineScope { group.map { part -> async { part to ownPart(code, part) } }.awaitAll() }
            for ((part, found) in parts) shopStock.put(code, part.map(::stockArticleKey), found, System.currentTimeMillis())
        }
        return shopStock.known(code, keys)
    }

    private suspend fun ownPart(code: String, articles: List<String>): Map<String, Double> =
        live({ c -> ownByArticle(c.articles(articles).map { it.item() }, code) }) {
            val found = ownByArticle(SupabaseStock.byArticles(articles), code)
            val rest = articles.filter { stockArticleKey(it) !in found }
            if (rest.isEmpty()) return@live found
            val known = SupabaseStock.knownByArticles(rest)
            val barcodes = known.flatMap { it.barcodes }.flatMap(NetworkAvailability::barcodeVariants).distinct()
            val byBarcode = barcodes.chunked(150).flatMap { SupabaseStock.byBarcodes(it) }.associate { (b, item) -> b to (item.q[code] ?: 0.0) }
            found + ownOfKnown(known.map { it.article to it.barcodes }, byBarcode)
        }

    /** Довідник номенклатури 1С — коли в залишках мережі товару немає. Лише Supabase; не завантажували — порожньо. */
    /** Ціна магазину за кодом BOC…; без інтернету — з копії на телефоні; `null` — ціни немає. */
    suspend fun storePrice(code: String): Double? {
        val c = code.trim().uppercase().ifEmpty { return null }
        if (!Backend.isSupabase || !StorePriceAccess.visible) return null
        return live({ it.price(c) }) { SupabaseStock.storePrice(c) }
    }

    /** Ціна інтернет-магазину з 1С за кодом BOC…; без інтернету — з копії на телефоні; `null` — ціни немає. */
    suspend fun onlinePrice(code: String): Double? {
        val c = code.trim().uppercase().ifEmpty { return null }
        if (!Backend.isSupabase) return null
        return live({ it.onlinePrice(c) }) { SupabaseStock.onlinePrice(c) }
    }

    suspend fun nomenclature(query: String): List<SbNomenclatureRow> =
        if (Backend.isSupabase) SupabaseStock.nomenclature(query) else emptyList()

    /**
     * Штрихкоду немає в залишках (товару немає в жодному ЧО), але він є в довіднику номенклатури:
     * картка з назвою, кодом і артикулом з довідника, кількість 0 — «немає в наявності».
     */
    suspend fun knownByBarcode(shopId: String, barcode: String): NetAvailability? {
        val digits = barcode.filter(Char::isDigit).ifEmpty { return null }
        var bc = digits
        val r = NetworkAvailability.barcodeVariants(digits).firstNotNullOfOrNull { v -> nomenclature(v).firstOrNull { v in it.barcodes }?.also { bc = v } } ?: return null
        return availability(shopId, bc, NetItem(r.title, r.code, r.article, emptyMap()))
    }

    /**
     * Товару немає на жодному складі мережі: код 1С, артикул і штрихкод — з довідника номенклатури, кількість 0.
     * Так цінник і кошик отримують справжній штрихкод і код BOC навіть для товару без залишку.
     */
    suspend fun knownByArticle(shopId: String, article: String): List<NetAvailability> =
        nomenclature(cleanArticle(article)).filter { it.article.isNotBlank() }.map { r ->
            // У звіті 1С буває порожній артикул (лише штрихкод) — тоді залишок шукаємо за штрихкодами з довідника.
            r.barcodes.firstNotNullOfOrNull { runCatching { stockByBarcode(shopId, it) }.getOrNull() }?.let { found ->
                return@map found.copy(item = found.item.copy(code = found.item.code.ifBlank { r.code }, article = found.item.article.ifBlank { r.article }))
            }
            val bc = r.barcodes.firstNotNullOfOrNull { ua.chudo.scanner.print.Ean13.normalize(it) } ?: r.barcodes.firstOrNull().orEmpty()
            availability(shopId, bc, NetItem(r.title, r.code, r.article, emptyMap()))
        }

    suspend fun byArticle(shopId: String, article: String): List<NetAvailability> =
        query(shopId, "article", article.trim())

    private suspend fun query(shopId: String, field: String, value: String): List<NetAvailability> {
        if (value.isEmpty()) return emptyList()
        if (Backend.isSupabase) {
            val rows = live({ c -> c.field(field, value).map { it.barcode to it.item() } }) { SupabaseStock.byField(field, value) }
            return rows.map { (bc, it) -> availability(shopId, bc, it) }
        }
        val docs = db.collection(NetworkStockRepository.STOCK).whereEqualTo(field, value).limit(10).get().await().documents
        return docs.mapNotNull { d -> d.toNetItem()?.let { availability(shopId, d.id, it) } }
    }

    /** Склади мережі й код свого магазину — для «Залишків» адміна. */
    suspend fun storesWithOwn(shopId: String): Pair<Map<String, StoreDoc>, String?> = stores() to ownCode(shopId)

    /**
     * «Що в магазині ЧО NN» (адмін): товари з кількістю > 0 саме там, найбільші залишки першими.
     * Запит `stock where q.NN > 0 orderBy q.NN desc` — до [limit] читань.
     */
    suspend fun storeItems(code: String, limit: Long = 100): List<StoreItem> {
        if (Backend.isSupabase) return SupabaseStock.storeItems(code, limit).map { StoreItem(it.barcode, it.item(), it.q[code] ?: 0.0) }
        val field = com.google.firebase.firestore.FieldPath.of("q", code)
        return db.collection(NetworkStockRepository.STOCK).whereGreaterThan(field, 0)
            .orderBy(field, com.google.firebase.firestore.Query.Direction.DESCENDING).limit(limit).get().await().documents
            .mapNotNull { d -> d.toNetItem()?.let { StoreItem(d.id, it, it.q[code] ?: 0.0) } }
    }

    /**
     * Усі товари з кількістю > 0 у магазині «ЧО NN» (Supabase: stock_offline_page сторінками),
     * найбільші залишки першими, далі за назвою. Firestore — як раніше, до 1000 найбільших.
     */
    suspend fun allStoreItems(code: String, onProgress: (Int) -> Unit = {}): List<StoreItem> {
        if (!Backend.isSupabase) return sortStoreItems(storeItems(code, 1000))
        return allStorePages(SupabaseStock.OFFLINE_PAGE, { after ->
            SupabaseStock.offlinePage(code, after).map { StoreItem(it.barcode, it.item(), it.q[code] ?: 0.0) }
        }, onProgress)
    }

    private suspend fun availability(shopId: String, bc: String, item: NetItem) =
        NetworkAvailability.of(bc, item, ownCode(shopId), stores(), updatedAt())

    private fun DocumentSnapshot.toNetItem(): NetItem? {
        if (!exists()) return null
        @Suppress("UNCHECKED_CAST")
        val q = (get("q") as? Map<String, Any?>).orEmpty().mapNotNull { (k, v) -> (v as? Number)?.toDouble()?.let { k to it } }.toMap()
        return NetItem(getString("name").orEmpty(), getString("code").orEmpty(), getString("article").orEmpty(), q)
    }

    private companion object {
        /** «Товару немає» — щоб відрізнити від «копія не знає» (тоді не підставляємо стару відповідь). */
        val NO_ITEM = NetItem("", "", "", emptyMap())
    }
}

/** Товари магазину: лише з кількістю > 0, найбільші залишки першими, далі за назвою. */
internal fun sortStoreItems(items: List<StoreItem>): List<StoreItem> =
    items.filter { it.qty > 0 }.distinctBy { it.barcode }
        .sortedWith(compareByDescending<StoreItem> { it.qty }.thenBy { it.item.name.lowercase() })

/**
 * Усі сторінки товарів магазину за штрихкодом: [fetch] (після штрихкоду) повертає до [pageSize] рядків;
 * коротша сторінка — кінець. [onProgress] — скільки вже завантажено.
 */
internal suspend fun allStorePages(pageSize: Int, fetch: suspend (after: String) -> List<StoreItem>, onProgress: (Int) -> Unit = {}): List<StoreItem> {
    val rows = mutableListOf<StoreItem>()
    var after = ""
    while (true) {
        val page = fetch(after)
        rows += page
        onProgress(rows.size)
        if (page.size < pageSize || page.last().barcode == after) break
        after = page.last().barcode
    }
    return sortStoreItems(rows)
}
