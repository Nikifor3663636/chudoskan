package ua.chudo.shared.data

import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import ua.chudo.shared.auth.AuthRepository
import ua.chudo.shared.localOffsetMinutes
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Залишки мережі (Supabase): товар — один запит `stock?barcode=eq.…`; склади, дата завантаження
 * й код свого магазину читаються раз на сесію. Доступ вирішує RLS — читає підтверджений співробітник.
 */
class NetworkStock(private val auth: AuthRepository) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private var stores: Map<String, StoreDoc>? = null
    private var updatedAt: String? = null
    private var metaLoaded = false
    private val code1C = HashMap<String, String?>()

    val available get() = auth.isSupabase

    suspend fun stores(): Map<String, StoreDoc> = lock.withLock {
        stores ?: json.decodeFromString<List<StoreRow>>(auth.supabaseGet("stores?select=code,name,city,shop_id"))
            .associate { it.code to it.doc() }.also { stores = it }
    }

    private suspend fun updatedAt(): String? = lock.withLock {
        if (!metaLoaded) {
            updatedAt = runCatching {
                json.decodeFromString<List<MetaStockRow>>(auth.supabaseGet("meta_stock?select=updated_at")).firstOrNull()?.updatedAt
            }.getOrNull()
            metaLoaded = true
        }
        updatedAt
    }

    /** Коли востаннє завантажували залишки мережі (timestamptz як є); `null` — ще ні. */
    suspend fun lastUpdated(): String? = updatedAt()

    /** Код «ЧО NN» магазину [shopId]; `null` — магазин не прив'язано до складу 1С. */
    suspend fun storeCode(shopId: String): String? {
        val all = stores()
        if (shopId.isEmpty()) return null
        all.entries.firstOrNull { it.value.shopId == shopId }?.let { return it.key }
        val c = lock.withLock {
            if (shopId !in code1C) {
                code1C[shopId] = runCatching {
                    json.decodeFromString<List<ShopCodeRow>>(auth.supabaseGet("shops?select=id,code1c&id=eq.${shopId.encodeURLParameter()}"))
                        .firstOrNull()?.code1c
                }.getOrNull()
            }
            code1C[shopId]
        }
        return NetworkAvailability.ownCode(shopId, all, c)
    }

    /**
     * Товар за штрихкодом: із залишків 1С, а якщо його немає в жодному ЧО — з довідника номенклатури
     * (кількість 0, «немає в наявності»). `null` — штрихкоду немає ні там, ні там.
     */
    suspend fun byBarcode(shopId: String, barcode: String): NetAvailability? =
        stockByBarcode(shopId, barcode)
            ?: runCatching { knownByBarcode(shopId, barcode) }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else null }

    /** Лише залишки 1С; `null` — товару з таким штрихкодом немає в залишках. */
    private suspend fun stockByBarcode(shopId: String, barcode: String): NetAvailability? {
        val bc = barcode.filter(Char::isDigit).ifEmpty { return null }
        for (v in StockSearch.barcodeVariants(bc)) {
            val row = json.decodeFromString<List<StockRow>>(auth.supabaseGet("stock?select=barcode,name,code,article,q&barcode=eq.$v&limit=1"))
                .firstOrNull() ?: continue
            return availability(shopId, row)
        }
        return null
    }

    /** Перший товар 1С з цим артикулом (сайт → 1С, коли штрихкоду немає). */
    suspend fun byArticle(shopId: String, article: String): NetAvailability? {
        val a = article.trim().ifEmpty { return null }
        val row = json.decodeFromString<List<StockRow>>(
            auth.supabaseGet("stock?select=barcode,name,code,article,q&article=eq.${a.encodeURLParameter()}&limit=1"),
        ).firstOrNull() ?: return null
        return availability(shopId, row)
    }

    /**
     * Кількість у своєму магазині для цілого списку товарів — пачками, з пам'яттю на 5 хв.
     * Ключ — [stockArticleKey]; 0 — 1С знає товар, але в магазині його немає; невідомих 1С у відповіді немає.
     */
    @OptIn(ExperimentalTime::class)
    suspend fun ownByArticles(shopId: String, articles: List<String>): Map<String, Double> {
        val code = storeCode(shopId) ?: return emptyMap()
        val clean = articles.map(String::trim).filter(String::isNotEmpty).distinct()
        if (clean.isEmpty()) return emptyMap()
        val keys = clean.map(::stockArticleKey).filter(String::isNotEmpty).distinct()
        val ask = shopStock.missing(code, keys, Clock.System.now().toEpochMilliseconds())
        for (group in clean.filter { stockArticleKey(it) in ask }.chunked(ShopStockCache.CHUNK).chunked(ShopStockCache.PARALLEL)) {
            val parts = kotlinx.coroutines.coroutineScope { group.map { part -> async { part to ownPart(code, part) } }.awaitAll() }
            for ((part, found) in parts) shopStock.put(code, part.map(::stockArticleKey), found, Clock.System.now().toEpochMilliseconds())
        }
        return shopStock.known(code, keys)
    }

    private val shopStock = ShopStockCache()

    private suspend fun ownPart(code: String, articles: List<String>): Map<String, Double> {
        val found = ownByArticle(rows("stock?select=barcode,name,code,article,q&article=${inList(articles)}&limit=500").map { it.item() }, code)
        val rest = articles.filter { stockArticleKey(it) !in found }
        if (rest.isEmpty()) return found
        val known = json.decodeFromString<List<NomenclatureRow>>(auth.supabaseGet("nomenclature?select=code,article,barcodes&article=${inList(rest)}&limit=500"))
        val barcodes = known.flatMap { it.barcodes }.flatMap(StockSearch::barcodeVariants).distinct()
        val byBarcode = barcodes.chunked(150).flatMap { rows("stock?select=barcode,name,code,article,q&barcode=${inList(it)}&limit=500") }
            .associate { it.barcode to (it.q[code] ?: 0.0) }
        return found + ownOfKnown(known.map { it.article to it.barcodes }, byBarcode)
    }

    private fun inList(values: List<String>): String =
        "in.(" + values.joinToString(",") { "\"" + it.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" }.encodeURLParameter() + ")"

    /** «Що в магазині ЧО NN»: товари з кількістю > 0, найбільші залишки першими (rpc stock_in_store). */
    suspend fun storeItems(code: String, limit: Int = 100): List<StoreItem> =
        json.decodeFromString<List<StockRow>>(auth.supabaseRpc("stock_in_store", buildJsonObject { put("p_code", code); put("p_limit", limit) }))
            .map { StoreItem(it.barcode, it.item(), it.q[code] ?: 0.0) }

    /**
     * Усі товари з кількістю > 0 у магазині «ЧО NN» (rpc stock_offline_page сторінками по 1000),
     * найбільші залишки першими. [onProgress] — скільки товарів уже завантажено.
     */
    @OptIn(ExperimentalTime::class)
    suspend fun allStoreLines(code: String, onProgress: (Int) -> Unit = {}): List<StoreLine> {
        val now = Clock.System.now().toEpochMilliseconds()
        storeLines.fresh(code, now)?.let { return it }
        val lines = StockRows.allPages(OfflineStock.PAGE, { after ->
            OfflineStock.parseStockPage(auth.supabaseRpc("stock_offline_page", OfflineStock.stockPageParams(code, after)), code)
        }, onProgress)
        storeLines.put(code, lines, now)
        return lines
    }

    /** Товари магазину вже завантажені за останні [StoreLinesCache.TTL_MS] — без запитів до бази. */
    @OptIn(ExperimentalTime::class)
    fun cachedStoreLines(code: String): List<StoreLine>? = storeLines.fresh(code, Clock.System.now().toEpochMilliseconds())

    /** Повторне відкриття «Залишків» не качає ~20 тис. товарів магазину заново (раніше — щоразу, і iPhone гальмував). */
    private val storeLines = StoreLinesCache()

    /**
     * Пошук у залишках 1С: штрихкод — один запит; код 1С (BOC…) і артикул — точний збіг;
     * інакше — назва містить слова запиту (до 30 товарів).
     */
    suspend fun search(shopId: String, query: String): List<NetAvailability> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        if (q.all(Char::isDigit) && q.length >= 8) return listOfNotNull(byBarcode(shopId, q))
        val select = "stock?select=barcode,name,code,article,q"
        val rows = when {
            StockSearch.isCode(q) -> rows("$select&code=eq.${q.uppercase().encodeURLParameter()}&limit=10")
            else -> rows("$select&${StockSearch.articleFilter(q) { it.encodeURLParameter() }}&limit=10").ifEmpty {
                rows("$select&name=ilike.${StockSearch.namePattern(q).encodeURLParameter()}&order=name&limit=30")
            }
        }
        return rows.map { availability(shopId, it) }
    }

    private suspend fun rows(path: String): List<StockRow> = json.decodeFromString(auth.supabaseGet(path))

    /**
     * Товару немає на жодному складі мережі: код 1С, артикул і штрихкод — з довідника номенклатури, кількість 0.
     * Так цінник і кошик отримують справжній штрихкод і код BOC навіть для товару без залишку.
     * Кілька товарів з тим самим артикулом — перший (як [byArticle]).
     */
    suspend fun knownByArticle(shopId: String, article: String): NetAvailability? {
        val r = nomenclature(cleanArticle(article)).firstOrNull { it.article.isNotBlank() } ?: return null
        // У звіті 1С буває порожній артикул (лише штрихкод) — тоді залишок шукаємо за штрихкодами з довідника.
        for (b in r.barcodes) stockByBarcode(shopId, b)?.let { found ->
            return found.copy(item = found.item.copy(code = found.item.code.ifBlank { r.code }, article = found.item.article.ifBlank { r.article }))
        }
        val bc = r.barcodes.firstNotNullOfOrNull { ua.chudo.shared.print.Ean13.normalize(it) } ?: r.barcodes.firstOrNull().orEmpty()
        return NetworkAvailability.of(bc, NetItem(r.title, r.code, r.article, emptyMap()), storeCode(shopId), stores(), updatedAt())
    }

    /**
     * Штрихкоду немає в залишках (товару немає в жодному ЧО), але він є в довіднику номенклатури:
     * картка з назвою, кодом і артикулом з довідника, кількість 0 — «немає в наявності».
     */
    suspend fun knownByBarcode(shopId: String, barcode: String): NetAvailability? {
        val digits = barcode.filter(Char::isDigit).ifEmpty { return null }
        var bc = digits
        val r = StockSearch.barcodeVariants(digits).firstNotNullOfOrNull { v -> nomenclature(v).firstOrNull { v in it.barcodes }?.also { bc = v } } ?: return null
        return NetworkAvailability.of(bc, NetItem(r.title, r.code, r.article, emptyMap()), storeCode(shopId), stores(), updatedAt())
    }

    /**
     * Товар за кодом 1С (BOC…): із залишків, інакше з довідника номенклатури (кількість 0).
     * Штрихкод — справжній із залишків чи довідника, щоб далі знайти товар на сайті й надрукувати цінник.
     */
    suspend fun byCodeOrKnown(shopId: String, code: String): NetAvailability? {
        val c = code.trim().uppercase()
        if (!StockSearch.isCode(c)) return null
        rows("stock?select=barcode,name,code,article,q&code=eq.${c.encodeURLParameter()}&limit=1").firstOrNull()?.let { return availability(shopId, it) }
        val r = nomenclature(c).firstOrNull { it.code.equals(c, ignoreCase = true) } ?: return null
        for (b in r.barcodes) stockByBarcode(shopId, b)?.let { return it }
        val bc = r.barcodes.firstNotNullOfOrNull { ua.chudo.shared.print.Ean13.normalize(it) } ?: r.barcodes.firstOrNull().orEmpty()
        return NetworkAvailability.of(bc, NetItem(r.title, r.code, r.article, emptyMap()), storeCode(shopId), stores(), updatedAt())
    }

    /**
     * Довідник номенклатури 1С — коли в залишках мережі нічого не знайшли (товару зараз немає на жодному складі).
     * Код 1С, штрихкод або артикул; довідник ще не завантажували — порожньо.
     */
    suspend fun nomenclature(query: String): List<NomenclatureRow> {
        val path = NomenclatureSearch.path(query) { it.encodeURLParameter() } ?: return emptyList()
        return json.decodeFromString(auth.supabaseGet(path))
    }

    /** Ціна магазину (роздрібна 1С) за кодом BOC…; `null` — ціни немає. */
    suspend fun storePrice(code: String): Double? {
        val c = StorePrices.key(code).ifEmpty { return null }
        _prices.value.let { if (c in it) return it[c] }
        loadPrices(listOf(c))
        return _prices.value[c]
    }

    /**
     * Ціни магазину для цілого списку — запитами по [StorePrices.BATCH] кодів; уже відомі не питаємо.
     * Рядки списку читають їх із [prices], тож прокрутка «Залишків» — кілька запитів, а не запит на рядок.
     */
    suspend fun loadPrices(codes: Collection<String>) {
        for (part in StorePrices.missing(codes, _prices.value).chunked(StorePrices.BATCH)) {
            val rows = json.decodeFromString<List<StorePriceRow>>(auth.supabaseGet(StorePrices.path(part) { it.encodeURLParameter() }))
            val got = StorePrices.merge(part, rows)
            _prices.update { it + got }
        }
    }

    /** Ціна інтернет-магазину з 1С («Розничная И», `online_prices`) за кодом BOC…; `null` — ціни немає. */
    suspend fun onlinePrice(code: String): Double? {
        val c = StorePrices.key(code).ifEmpty { return null }
        _online.value.let { if (c in it) return it[c] }
        val rows = json.decodeFromString<List<StorePriceRow>>(auth.supabaseGet(StorePrices.path(listOf(c), "online_prices") { it.encodeURLParameter() }))
        val got = StorePrices.merge(listOf(c), rows)
        _online.update { it + got }
        return got[c]
    }
    private val _online = kotlinx.coroutines.flow.MutableStateFlow<Map<String, Double?>>(emptyMap())

    /** Ціни магазину, вже прочитані за сесію (код 1С великими → ціна; `null` — ціни немає). */
    private val _prices = kotlinx.coroutines.flow.MutableStateFlow<Map<String, Double?>>(emptyMap())
    val prices: kotlinx.coroutines.flow.StateFlow<Map<String, Double?>> = _prices

    /** Коли, хто й скільки завантажив востаннє (meta_stock); `null` — ще не завантажували або немає доступу. */
    suspend fun info(): StockInfo? =
        json.decodeFromString<List<StockInfo>>(auth.supabaseGet("meta_stock?select=updated_at,updated_by,items,stores")).firstOrNull()

    /** «Оновлено сьогодні» / «Оновлено 25.11» у місцевому часі. */
    @OptIn(ExperimentalTime::class)
    fun updatedTitle(updatedAt: String?): String {
        val offset = localOffsetMinutes()
        return NetworkAvailability.updatedTitle(updatedAt, localDate(Clock.System.now().toEpochMilliseconds(), offset), offset)
    }

    /** Головна: «Залишки з 1С оновлено о 09:30» / «… оновлено 25.11». */
    @OptIn(ExperimentalTime::class)
    fun homeStamp(updatedAt: String?): String? {
        val offset = localOffsetMinutes()
        return NetworkAvailability.homeStamp(updatedAt, localDate(Clock.System.now().toEpochMilliseconds(), offset), offset)
    }

    /** «Залишки оновлено» — без дати, часу й «1С» (рішення власника 04.12, 05.12); не завантажено — null. */
    fun stamp(updatedAt: String?): String? = stampDated(updatedAt)?.let { STOCK_UPDATED }

    /** «Залишки з 1С на сьогодні, 09:30» — лише для журналу дій адміна. */
    @OptIn(ExperimentalTime::class)
    fun stampDated(updatedAt: String?): String? {
        val offset = localOffsetMinutes()
        return NetworkAvailability.stamp(updatedAt, localDate(Clock.System.now().toEpochMilliseconds(), offset), offset)
    }

    private suspend fun availability(shopId: String, row: StockRow) =
        NetworkAvailability.of(row.barcode, row.item(), storeCode(shopId), stores(), updatedAt())
}
