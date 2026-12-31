package ua.chudo.shared.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import ua.chudo.shared.KeyValueStore
import ua.chudo.shared.core.BlockKind
import ua.chudo.shared.core.Core
import ua.chudo.shared.core.ProductDetails
import ua.chudo.shared.core.ProductSummary
import ua.chudo.shared.core.Region
import ua.chudo.shared.core.ShopAvailability

class HttpException(val code: Int) : Exception("HTTP $code")
class BlockedException(val kind: BlockKind) : Exception("Сайт заблокував запит: $kind")

/** HTTP к сайту chudo-ostriv.com.ua (GraphQL + наличие по магазинам) и к UPCitemdb. */
class SiteClient(
    private val http: HttpClient,
    /** Повна копія каталогу сайту на пристрої: без інтернету відповідає на пошук, каталог і картки. */
    private val copy: () -> SiteCopy? = { null },
) {
    private val recent = RecentAnswers()

    @OptIn(kotlin.time.ExperimentalTime::class)
    private fun now() = kotlin.time.Clock.System.now().toEpochMilliseconds()

    suspend fun graphql(body: String, lang: ua.chudo.shared.core.Lang = ua.chudo.shared.core.Lang.UA): String {
        val key = "$lang $body"
        recent.get(key, now())?.let { return it }
        val local = copy()
        // Без мережі — одразу копія сайту; не вміє такий запит — як було (помилка й збережене раніше).
        if (local != null && !deviceOnline()) local.answer(body)?.let { return it }
        return try {
            val r = http.post(Core.graphqlUrl()) {
                header("Content-Type", "application/json")
                header("Accept", "application/json")
                header("Store", Core.storeHeader(lang))
                header("User-Agent", UA)
                setBody(body)
            }
            checked(r.status, r.bodyAsText()).also { recent.put(key, it, now()) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            // Мережа «є», але запит не дійшов — теж копія.
            if (local != null && e.isNetworkFailure()) local.answer(body)?.let { return it }
            throw e
        }
    }

    /** Сторінка сайту (меню каталогу — з головної). */
    suspend fun getHtml(url: String): String {
        val r = http.get(url) { header("Accept", "text/html"); header("User-Agent", UA) }
        return checked(r.status, r.bodyAsText())
    }

    suspend fun getJson(url: String): String {
        val r = http.get(url) {
            header("Accept", "application/json")
            header("X-Requested-With", "XMLHttpRequest")
            header("User-Agent", UA)
        }
        return checked(r.status, r.bodyAsText())
    }

    suspend fun getExternal(url: String): String {
        val r = http.get(url) { header("Accept", "application/json"); header("User-Agent", UA) }
        if (r.status.value == 429) throw BlockedException(BlockKind.RATE_LIMITED)
        if (r.status.value >= 400 && r.status != HttpStatusCode.NotFound) throw HttpException(r.status.value)
        return r.bodyAsText()
    }

    private fun checked(status: HttpStatusCode, text: String): String {
        Core.detectBlock(status.value, text)?.let { throw BlockedException(it) }
        if (status.value >= 400) throw HttpException(status.value)
        return text
    }

    private companion object {
        const val UA = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"
    }
}

@Serializable data class HistoryItem(
    val urlKey: String, val name: String, val article: String? = null, val image: String? = null, val priceKop: Long? = null,
    /** Для міток сайту: номер товару (null — збережено до появи міток), мітки й знижка у відсотках. */
    val id: Long? = null, val labels: List<String> = emptyList(), val discount: Double = 0.0,
)

enum class ThemePreference(val title: String) {
    SYSTEM("Як у системі"), LIGHT("Світла"), DARK("Темна"),
}

/** Місто, тема, нещодавні товари й прив'язані штрихкоди. */
class Prefs(private val kv: KeyValueStore) {
    private val json = Json { ignoreUnknownKeys = true }
    val allRegions: List<Region> = Core.regions()
    private val _theme = MutableStateFlow(ThemePreference.entries.firstOrNull { it.name == kv.get("theme") } ?: ThemePreference.SYSTEM)
    val theme: StateFlow<ThemePreference> = _theme.asStateFlow()

    fun setTheme(value: ThemePreference) {
        kv.put("theme", value.name)
        _theme.value = value
    }

    /** «Сканер і офлайн» — як на Android: звук вимкнений, вібрація й скан підряд увімкнені за замовчуванням. */
    private val _scanner = MutableStateFlow(
        ScannerOptions(kv.get("scan.sound") == "1", kv.get("scan.vibrate") != "0", kv.get("scan.continuous") != "0"),
    )
    val scanner: StateFlow<ScannerOptions> = _scanner.asStateFlow()

    fun setScanner(o: ScannerOptions) {
        kv.put("scan.sound", if (o.sound) "1" else "0")
        kv.put("scan.vibrate", if (o.vibrate) "1" else "0")
        kv.put("scan.continuous", if (o.continuous) "1" else "0")
        _scanner.value = o
    }

    private val _region = MutableStateFlow(regionByCode(kv.get("region")))
    val region: StateFlow<Region> = _region.asStateFlow()

    private val _history = MutableStateFlow(
        runCatching { json.decodeFromString(ListSerializer(HistoryItem.serializer()), kv.get("history") ?: "[]") }.getOrDefault(emptyList()),
    )
    val history: StateFlow<List<HistoryItem>> = _history.asStateFlow()

    fun setRegion(code: String) { kv.put("region", code); _region.value = regionByCode(code) }

    fun rememberedProduct(barcode: String): String? = kv.get("bc:$barcode")
    fun rememberBarcode(barcode: String, urlKey: String) = kv.put("bc:$barcode", urlKey)

    fun addToHistory(item: HistoryItem) {
        updateHistory { old -> (listOf(item) + old.filterNot { it.urlKey == item.urlKey }).take(20) }
    }

    fun updateHistory(change: (List<HistoryItem>) -> List<HistoryItem>) {
        _history.value = change(_history.value)
        kv.put("history", json.encodeToString(ListSerializer(HistoryItem.serializer()), _history.value))
    }

    fun clearHistory() { _history.value = emptyList(); kv.put("history", null) }

    private fun regionByCode(code: String?): Region =
        allRegions.firstOrNull { it.code == code } ?: allRegions.first { it.code == Core.defaultRegion() }
}

/** Как нашли товар — показываем пользователю, чтобы было понятно, чему верить. */
sealed interface Via {
    data object Direct : Via
    data object Remembered : Via
    data class UpcArticle(val article: String) : Via
    data class UpcTitle(val title: String) : Via
    /** Штрихкод є в залишках 1С — шукали на сайті за артикулом звідти (надійніше й без ліміту UPCitemdb). */
    data class StockArticle(val article: String) : Via
    /** У 1С немає артикула — знайшли однозначний товар сайту за назвою з 1С (розмір і колір збігаються). */
    data class StockName(val name: String) : Via
}

sealed interface LookupResult {
    val query: String
    val barcode: String?

    data class Single(override val query: String, override val barcode: String?, val urlKey: String, val via: Via) : LookupResult
    data class Many(override val query: String, override val barcode: String?, val items: List<ProductSummary>, val via: Via) : LookupResult
    data class NotFound(override val query: String, override val barcode: String?, val triedArticles: List<String>) : LookupResult
}

/** Поиск товара — та же цепочка, что в Android-версии. */
/** Дані з мережі ([savedAt] = null) або збережені раніше, коли мережі немає ([savedAt] — коли збережено). */
data class Loaded<T>(val value: T, val savedAt: Long? = null)

/** Збережені товари пункту меню каталогу. */
@Serializable data class MenuList(val items: List<ProductSummary>, val total: Int? = null)

@OptIn(kotlin.time.ExperimentalTime::class)
class ChudoRepository(
    private val client: SiteClient, private val prefs: Prefs, cache: TextStore? = null,
    /** Мітки сайту — щоб у каталозі позначені товари були першими. */
    private val badges: () -> SiteBadges = { SiteBadges() },
) {
    // Картки й пошук, які вже бачили, — щоб без мережі товар було видно.
    private val detailsCache = cache?.let { ResponseCache(it, "details", 300) }
    private val searchCache = cache?.let { ResponseCache(it, "search", 200) }
    // Меню каталогу й товари пунктів меню, які відкривали, — каталог без мережі.
    private val menuPageCache = cache?.let { ResponseCache(it, "menu-page", 2) }
    private val menuListCache = cache?.let { ResponseCache(it, "menu-list", 300) }
    private val seen = SeenProducts()
    private val listJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    private fun now() = kotlin.time.Clock.System.now().toEpochMilliseconds()

    /** «Нещодавні», збережені до появи міток: доповнюємо мітками й ціною. Не вдалось — спитаємо наступного запуску. */
    suspend fun fillHistoryBadges() {
        val keys = HistoryBadges.missing(prefs.history.value, historyAsked)
        if (keys.isEmpty()) return
        historyAsked += keys
        try {
            val found = Core.parseSearch(client.graphql(HistoryBadges.body(Core.buildSearchBody("", 1), keys)), "")
            prefs.updateHistory { HistoryBadges.merge(it, found) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            historyAsked -= keys.toSet()
            throw e
        } catch (_: Exception) {
        }
    }

    private var historyAsked = emptySet<String>()

    /** Кілька пошуків одним запитом: усі знайдені товари разом (для міток у «Залишках»). */
    suspend fun searchEach(queries: List<String>): List<ProductSummary> =
        Core.parseSearch(StockMarks.merged(client.graphql(StockMarks.body(Core.buildSearchBody("", 1), queries))), "")

    suspend fun search(query: String, pageSize: Int = 20): List<ProductSummary> = searchLoaded(query, pageSize).value

    /** Сторінка [page] (з 1) пошуку по [SearchPages.SIZE] і скільки всього знайшов сайт. */
    suspend fun searchPage(query: String, page: Int): Pair<List<ProductSummary>, Int?> {
        val response = client.graphql(SearchPages.body(Core.buildSearchBody(query, SearchPages.SIZE), page))
        return Core.parseSearch(response, query).also(seen::add) to SearchPages.total(response)
    }

    private var menuCache: List<ua.chudo.shared.core.MenuSection>? = null

    /** Меню каталогу з головної сторінки сайту (розділ → група → пункт); тримаємо до кінця сесії. */
    suspend fun siteMenu(): List<ua.chudo.shared.core.MenuSection> = menuCache ?: run {
        val url = Core.homeUrl()
        val html = menuPageCache?.remember(url, now()) { client.getHtml(url) }?.body ?: client.getHtml(url)
        val menu = Core.parseSiteMenu(html)
        if (menu.isEmpty()) throw IllegalStateException("Сайт не віддав меню каталогу")
        menu.also { menuCache = it }
    }

    /** Меню каталогу, збережене раніше, — показати, поки сайт віддає свіже (його головна сторінка велика). */
    suspend fun savedMenu(): List<ua.chudo.shared.core.MenuSection>? =
        menuPageCache?.fresh(Core.homeUrl(), now(), INSTANT_MENU_MS)?.let { Core.parseSiteMenu(it.body) }?.takeIf { it.isNotEmpty() }

    /**
     * Товари пункту меню, як на сайті: категорія, категорія з фільтрами (`/f/seriya:lego-ninjago`) або бренд.
     * Що не вдалось зіставити — шукаємо за назвою пункту. Друге значення — скільки всього товарів.
     */
    suspend fun menuProducts(path: String, title: String, pageSize: Int = 60): Pair<List<ProductSummary>, Int?> {
        val c = menuListCache ?: return menuProductsOnline(path, title, pageSize).also { seen.add(it.first) }
        val saved = c.remember("$path#$pageSize", now()) {
            menuProductsOnline(path, title, pageSize).let { (items, total) -> listJson.encodeToString(MenuList.serializer(), MenuList(items, total)) }
        }
        return listJson.decodeFromString(MenuList.serializer(), saved.body).let { it.items to it.total }.also { seen.add(it.first) }
    }

    /** Товари пункту меню з минулого разу — показати одразу, поки сайт відповідає. */
    suspend fun savedMenuProducts(path: String, pageSize: Int = 60): Pair<List<ProductSummary>, Int?>? =
        menuListCache?.fresh("$path#$pageSize", now(), INSTANT_MS)
            ?.let { listJson.decodeFromString(MenuList.serializer(), it.body) }?.let { it.items to it.total }?.also { seen.add(it.first) }

    private suspend fun menuProductsOnline(path: String, title: String, pageSize: Int): Pair<List<ProductSummary>, Int?> {
        PromoGoods.parse(path)?.let { return promoProducts(it) }
        if (path == EXCLUSIVE_PATH) {
            val body = client.graphql(Core.buildFilteredProductsBody(PromoGoods.ALL_CATEGORY, listOf(EXCLUSIVE_FILTER), pageSize))
            // Чого немає на сайті — у кінець.
            return markedFirst(Core.parseSearch(body, ""), emptyList(), badges()) to Core.parseTotalCount(body)
        }
        if (path == PREORDER_PATH) {
            // Сторінки немає (акцію прибрали) — порожньо, а не пошук за назвою.
            val page = Core.parseRouteCategory(client.graphql(Core.buildRouteBody(PREORDER_PAGE))) ?: return emptyList<ProductSummary>() to 0
            return Core.parseSearch(client.graphql(Core.buildCategoryProductsBody(page.uid, maxOf(pageSize, PREORDER_LIMIT))), "") to page.count
        }
        val target = Core.menuTarget(path)
        val category = target.category?.let { Core.parseRouteCategory(client.graphql(Core.buildRouteBody(it))) }
            ?: return search(title, pageSize) to null
        if (target.filters.isEmpty()) {
            val items = Core.parseSearch(client.graphql(Core.buildCategoryProductsBody(category.uid, pageSize)), "")
            return withMarked(category.uid, emptyList(), items) to category.count
        }
        val options = Core.buildFilterOptionsBody(category.uid)
        // Слаги сайт будує з російських назв значень, тому спершу — відповідь магазину ru.
        val ru = client.graphql(options, ua.chudo.shared.core.Lang.RU)
        val filters = Core.resolveMenuFilters(listOf(ru), target.filters)
            ?: Core.resolveMenuFilters(listOf(ru, client.graphql(options)), target.filters)
            ?: return search(title, pageSize) to null
        val body = client.graphql(Core.buildFilteredProductsBody(category.uid, filters, pageSize))
        return withMarked(category.uid, filters, Core.parseSearch(body, "")) to Core.parseTotalCount(body)
    }

    /** Товари акції мережі ([PromoGoods]): усі сторінки ТМ, далі — лише ті, що підходять за знижкою. */
    private suspend fun promoProducts(goods: PromoGoods): Pair<List<ProductSummary>, Int?> {
        val ids = goods.brandIds(client.graphql(PromoGoods.BRANDS_BODY))
        if (ids.isEmpty()) return goods.named(goods.brands.take(3).flatMap { search(it) }) to null
        val base = Core.buildFilteredProductsBody(goods.categoryUid, listOf(ua.chudo.shared.core.ResolvedFilter("torgovaya_marka", ids)), SearchPages.SIZE)
        val first = client.graphql(SearchPages.body(base, 1))
        val total = SearchPages.total(first) ?: 0
        val last = minOf(SearchPages.pages(total), goods.maxPages)
        val rest = (2..last).chunked(SearchPages.PARALLEL).flatMap { pages ->
            kotlinx.coroutines.coroutineScope { pages.map { p -> async { client.graphql(SearchPages.body(base, p)) } }.awaitAll() }
        }
        val items = (listOf(first) + rest).flatMap { Core.parseSearch(it, "") }.distinctBy { it.id }
        val shown = markedFirst(goods.fitting(items), emptyList(), badges())
        return shown to total.takeIf { goods.percent == null }
    }

    /** Позначені товари категорії — нагору, навіть якщо на сайті вони далеко. Не вдалось спитати — лише те, що є. */
    private suspend fun withMarked(uid: String, filters: List<ua.chudo.shared.core.ResolvedFilter>, items: List<ProductSummary>): List<ProductSummary> {
        val site = badges()
        val marked = kotlinx.coroutines.coroutineScope {
            markedFilters(site, filters).map { f ->
                async {
                    try {
                        Core.parseSearch(client.graphql(Core.buildFilteredProductsBody(uid, filters + f, 60)), "")
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }.awaitAll().flatten()
        }
        return markedFirst(items, marked, site)
    }

    /**
     * Пошук без інтернету: серед товарів сайту, що вже траплялися в збережених списках
     * (пошук, пункти каталогу). Нічого не збережено — порожньо.
     */
    suspend fun savedSearch(query: String): List<ProductSummary> {
        val found = runCatching { searchCache?.all() }.getOrNull().orEmpty()
            .mapNotNull { s -> runCatching { Core.parseSearch(s.body, "") }.getOrNull() }
        val menus = runCatching { menuListCache?.all() }.getOrNull().orEmpty()
            .mapNotNull { s -> runCatching { listJson.decodeFromString(MenuList.serializer(), s.body).items }.getOrNull() }
        return savedMatches(found + menus, query, { it.urlKey }, { it.name }, { it.article })
    }

    /** Пошук на сайті; немає мережі — збережена відповідь на той самий запит, якщо є. */
    suspend fun searchLoaded(query: String, pageSize: Int = 20): Loaded<List<ProductSummary>> {
        val key = query.trim().lowercase()
        return try {
            val body = client.graphql(Core.buildSearchBody(query, pageSize))
            val list = Core.parseSearch(body, query).also(seen::add)
            runCatching { searchCache?.put(key, body, now()) }
            Loaded(list)
        } catch (e: Exception) {
            val saved = if (e.isNetworkFailure()) runCatching { searchCache?.get(key) }.getOrNull() else null
            saved?.let { Loaded(Core.parseSearch(it.body, query), it.savedAt) } ?: throw e
        }
    }

    suspend fun details(urlKey: String): ProductDetails = detailsLoaded(urlKey).value

    /** Картка одразу, поки сайт відповідає: зі збережених і зі списків, які щойно показували; товар бачимо вперше — null. */
    suspend fun savedDetails(urlKey: String): ProductDetails? =
        instantCard(detailsCache?.fresh(urlKey, now(), INSTANT_MS)?.let { Core.parseDetails(it.body) }, seen[urlKey])

    /** Фото товару зі списку: воно вже завантажене — видно в картці, поки вантажиться велике. */
    fun listedImage(urlKey: String): String? = seen[urlKey]?.image

    /** «Схожі товари»: та сама категорія сайту ([ProductDetails.similarUid]), без самого товару. */
    suspend fun similar(p: ProductDetails): List<ProductSummary> = p.similarUid?.let { uid ->
        similarOf(Core.parseSearch(client.graphql(Core.buildCategoryProductsBody(uid, SIMILAR_LIMIT + 1)), ""), p.id)
    }.orEmpty().also(seen::add)

    /** Картка товару; немає мережі — збережена картка, якщо товар уже відкривали. */
    suspend fun detailsLoaded(urlKey: String): Loaded<ProductDetails> = try {
        val body = client.graphql(Core.buildDetailsBody(urlKey))
        val p = Core.parseDetails(body)
        runCatching { detailsCache?.put(urlKey, body, now()) }
        Loaded(p)
    } catch (e: Exception) {
        val saved = if (e.isNetworkFailure()) runCatching { detailsCache?.get(urlKey) }.getOrNull() else null
        saved?.let { Loaded(Core.parseDetails(it.body), it.savedAt) } ?: throw e
    }

    /**
     * Без мережі: збережена картка для рядка залишків — за прив'язаним штрихкодом
     * або за артикулом із пошуку, який уже робили.
     */
    suspend fun savedProductFor(barcode: String, article: String): Loaded<ProductDetails>? {
        val urlKey = prefs.rememberedProduct(barcode)
            ?: article.takeIf { it.isNotBlank() }?.let { a ->
                runCatching { searchCache?.get(a.trim().lowercase()) }.getOrNull()
                    ?.let { saved -> Core.parseSearch(saved.body, a).filter { it.exactMatch }.singleOrNull()?.urlKey }
            }
            ?: return null
        val saved = runCatching { detailsCache?.get(urlKey) }.getOrNull() ?: return null
        return Loaded(Core.parseDetails(saved.body), saved.savedAt)
    }

    suspend fun shops(productId: Long, region: String): List<ShopAvailability> =
        Core.parseShops(client.getJson(Core.shopsUrl(productId, region)))

    /**
     * 1. штрихкод, который уже привязали; 2. поиск по сайту как есть;
     * 3. для штрихкода: артикулы из залишков 1С ([articles]) — точнее и без лимита;
     * 4. UPCitemdb → вероятные артикулы; 5. название из UPCitemdb.
     * UPCitemdb (пробный тариф, ~100 запросов в сутки на всех через один proxy) — только если 1С не помогла.
     */
    suspend fun lookup(raw: String, onStep: (String) -> Unit = {}, articles: List<String> = emptyList(), names: List<String> = emptyList()): LookupResult {
        val q = Core.classifyQuery(raw)
        val code = q.normalized
        val barcode = code.takeIf { Core.isBarcode(q.kind) }

        barcode?.let { bc -> prefs.rememberedProduct(bc)?.let { return LookupResult.Single(code, bc, it, Via.Remembered) } }

        onStep("Шукаємо «$code» на сайті…")
        val known = articles.map { it.trim() }.filter { it.isNotEmpty() && !it.equals(code, ignoreCase = true) }.distinct()
        val direct = kotlinx.coroutines.coroutineScope {
            // Штрихкодів сайт здебільшого не знає — артикул із 1С питаємо одночасно, а не після порожньої відповіді
            // (вона лишається в пам'яті SiteClient, тож нижче — без другого запиту). Збіг за кодом однаково перший.
            val ahead = known.firstOrNull()?.takeIf { barcode != null }?.let { a -> async { runCatching { search(a) } } }
            search(code).also { if (pick(code, barcode, it, Via.Direct) != null) ahead?.cancel() else ahead?.join() }
        }
        pick(code, barcode, direct, Via.Direct)?.let { return it }
        if (barcode == null) return LookupResult.NotFound(code, null, emptyList())

        for (article in known) {
            onStep("Шукаємо за артикулом $article у залишках…")
            pick(code, barcode, search(article), Via.StockArticle(article))?.let { return it }
        }
        // Артикула в 1С немає (або за ним не знайшли) — за назвою з 1С, лише однозначний збіг.
        for (name in names.map { it.trim() }.filter { it.isNotEmpty() }.distinct()) {
            val q = NameMatch.query(name) ?: continue
            onStep("Шукаємо за назвою в залишках…")
            val list = search(q)
            NameMatch.pick(name, list.map { it.name to it.article })?.let { return LookupResult.Single(code, barcode, list[it].urlKey, Via.StockName(name)) }
        }

        onStep("Сайт не знає штрихкодів — шукаємо у відкритій базі…")
        val upc = runCatching { client.getExternal(Core.upcLookupUrl(barcode)) }.getOrNull()
            ?: return LookupResult.NotFound(code, barcode, emptyList())

        val articles = Core.upcCandidates(upc, barcode, 4)
        for (article in articles) {
            onStep("Пробуємо артикул $article…")
            pick(code, barcode, search(article), Via.UpcArticle(article))?.let { return it }
        }
        Core.upcTitle(upc)?.let { title ->
            onStep("Шукаємо за назвою…")
            pick(code, barcode, search(title.split(' ').take(6).joinToString(" ")), Via.UpcTitle(title))?.let { return it }
        }
        return LookupResult.NotFound(code, barcode, articles)
    }

    private fun pick(query: String, barcode: String?, list: List<ProductSummary>, via: Via): LookupResult? {
        if (list.isEmpty()) return null
        val exact = list.filter { it.exactMatch }
        return when {
            exact.size == 1 -> LookupResult.Single(query, barcode, exact.first().urlKey, via)
            list.size == 1 -> LookupResult.Single(query, barcode, list.first().urlKey, via)
            else -> LookupResult.Many(query, barcode, list, via)
        }
    }
}

/** Налаштування сканера, як на Android. */
data class ScannerOptions(val sound: Boolean = false, val vibrate: Boolean = true, val continuous: Boolean = true)

/** Дії на телефоні — як на Android: друк, замовлення, скани, кошик; сповіщення — залишки й принтери. */
enum class ActivityKind(val title: String) { PRINT("Друк"), ORDER("Замовлення"), SCAN("Скани"), CART("Кошик"), STOCK("Залишки"), PRINTER("Принтери") }

@kotlinx.serialization.Serializable
data class ShopActivity(val kind: ActivityKind, val title: String, val detail: String, val time: Long)

/** Червона точка на дзвіночку: є сповіщення, новіші за «Прочитати всі». */
fun hasUnreadNotifications(events: List<ShopActivity>, readAt: Long): Boolean = notificationEvents(events).any { it.time > readAt }

/** Що показуємо в «Сповіщеннях»: оновлення залишків і стан принтерів. */
fun notificationEvents(events: List<ShopActivity>): List<ShopActivity> =
    events.filter { it.kind == ActivityKind.STOCK || it.kind == ActivityKind.PRINTER }

/** Історія операцій співробітника на цьому пристрої (до 100 останніх), як на Android. */
class ActivityLog(private val kv: KeyValueStore) {
    private val json = Json { ignoreUnknownKeys = true }
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()
    private fun key(uid: String, shop: String) = "activity_${uid}_$shop"

    fun list(uid: String, shop: String): List<ShopActivity> = runCatching {
        json.decodeFromString(ListSerializer(ShopActivity.serializer()), kv.get(key(uid, shop)) ?: "[]")
    }.getOrDefault(emptyList())

    fun add(uid: String, shop: String, kind: ActivityKind, title: String, detail: String, time: Long) {
        val event = ShopActivity(kind, title, detail, time)
        val old = list(uid, shop)
        if (event in old) return
        kv.put(key(uid, shop), json.encodeToString(ListSerializer(ShopActivity.serializer()), (listOf(event) + old).sortedByDescending { it.time }.take(100)))
        _revision.value++
    }

    fun readAt(uid: String, shop: String): Long = kv.get(key(uid, shop) + "_read")?.toLongOrNull() ?: 0

    fun readAll(uid: String, shop: String, time: Long) {
        kv.put(key(uid, shop) + "_read", time.toString())
        _revision.value++
    }
}
