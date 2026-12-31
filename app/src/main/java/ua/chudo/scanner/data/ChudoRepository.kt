package ua.chudo.scanner.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import uniffi.chudo_core.Lang
import uniffi.chudo_core.ProductDetails
import uniffi.chudo_core.ProductSummary
import uniffi.chudo_core.ShopAvailability
import uniffi.chudo_core.Category
import uniffi.chudo_core.buildCategoriesBody
import uniffi.chudo_core.buildCategoryProductsBody
import uniffi.chudo_core.buildDetailsBody
import uniffi.chudo_core.buildSearchBody
import uniffi.chudo_core.classifyQuery
import uniffi.chudo_core.isBarcode
import uniffi.chudo_core.parseCategories
import uniffi.chudo_core.parseDetails
import uniffi.chudo_core.parseSearch
import uniffi.chudo_core.parseShops
import uniffi.chudo_core.shopsUrl
import uniffi.chudo_core.upcCandidates
import uniffi.chudo_core.upcLookupUrl
import uniffi.chudo_core.upcTitle
import uniffi.chudo_core.MenuSection
import uniffi.chudo_core.buildFilterOptionsBody
import uniffi.chudo_core.buildFilteredProductsBody
import uniffi.chudo_core.buildRouteBody
import uniffi.chudo_core.homeUrl
import uniffi.chudo_core.menuTarget
import uniffi.chudo_core.parseRouteCategory
import uniffi.chudo_core.parseSiteMenu
import uniffi.chudo_core.parseTotalCount
import uniffi.chudo_core.resolveMenuFilters

/** Товари пункту меню; `total` — скільки всього (якщо сайт сказав). */
data class MenuProducts(val items: List<ProductSummary>, val total: Int?)

/** Как нашли товар — показываем пользователю, чтобы было понятно, чему верить. */
sealed interface Via {
    data object Direct : Via
    data object Remembered : Via
    data object StockArticle : Via
    /** У 1С немає артикула — однозначний товар сайту за назвою з 1С (розмір і колір збігаються). */
    data object StockName : Via
    data class UpcArticle(val article: String) : Via
    data class UpcTitle(val title: String) : Via
}

sealed interface LookupResult {
    val query: String
    /** Штрихкод, если искали по нему (для «Запомнить»). */
    val barcode: String?

    data class Single(
        override val query: String,
        override val barcode: String?,
        val urlKey: String,
        val via: Via,
    ) : LookupResult

    data class Many(
        override val query: String,
        override val barcode: String?,
        val items: List<ProductSummary>,
        val via: Via,
    ) : LookupResult

    data class NotFound(
        override val query: String,
        override val barcode: String?,
        val triedArticles: List<String>,
    ) : LookupResult
}

class ChudoRepository(
    private val client: SiteClient,
    private val prefs: AppPrefs,
    /** Мітки сайту — щоб у каталозі позначені товари були першими. */
    private val badges: () -> SiteBadges = { SiteBadges() },
) {
    /** Застосунок лише українською — і дані сайту теж. */
    private val lang = Lang.UA
    private val seen = SeenProducts()

    /** Те саме [load], але лише зі збережених відповідей сайту, не старших за [maxAgeMs]; чогось бракує — null. */
    suspend fun <T> saved(maxAgeMs: Long = INSTANT_MS, load: suspend ChudoRepository.() -> T): T? = try {
        kotlinx.coroutines.withContext(SavedOnly(maxAgeMs)) { load() }
    } catch (_: NotSavedException) {
        null
    }

    /** Картка одразу, поки сайт відповідає: зі збережених і зі списків, які щойно показували; товар бачимо вперше — null. */
    suspend fun savedDetails(urlKey: String): ProductDetails? = instantCard(saved { details(urlKey) }, seen[urlKey])

    /** Фото товару зі списку: воно вже завантажене — видно в картці, поки вантажиться велике. */
    fun listedImage(urlKey: String): String? = seen[urlKey]?.image

    /** «Нещодавні», збережені до появи міток: доповнюємо мітками й ціною. Не вдалось — спитаємо наступного запуску. */
    suspend fun fillHistoryBadges() {
        val keys = HistoryBadges.missing(prefs.history.value, historyAsked)
        if (keys.isEmpty()) return
        historyAsked += keys
        try {
            val found = parseSearch(client.graphql(HistoryBadges.body(buildSearchBody("", 1u), keys), lang), "")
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
        parseSearch(StockMarks.merged(client.graphql(StockMarks.body(buildSearchBody("", 1u), queries), lang)), "")

    suspend fun search(query: String, pageSize: Int = 20): List<ProductSummary> =
        parseSearch(client.graphql(buildSearchBody(query, pageSize.toUInt()), lang), query).also(seen::add)

    /** Сторінка [page] (з 1) пошуку по [SearchPages.SIZE] і скільки всього знайшов сайт. */
    suspend fun searchPage(query: String, page: Int): Pair<List<ProductSummary>, Int?> {
        val response = client.graphql(SearchPages.body(buildSearchBody(query, SearchPages.SIZE.toUInt()), page), lang)
        return parseSearch(response, query).also(seen::add) to SearchPages.total(response)
    }

    suspend fun details(urlKey: String, refresh: Boolean = false): ProductDetails =
        parseDetails(client.graphql(buildDetailsBody(urlKey), lang, refresh))

    /** Категорії меню сайту з кількістю товарів (ядро прибирає приховані, тестові й повтори). */
    suspend fun categories(): List<Category> =
        parseCategories(client.graphql(buildCategoriesBody(), lang))

    /**
     * Пошук без інтернету: серед товарів, що вже траплялися в збережених відповідях сайту
     * (пошук, категорії, меню, новинки). Нічого не збережено — порожньо.
     */
    suspend fun savedSearch(query: String): List<ProductSummary> {
        val cache = client.cache ?: return emptyList()
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val lists = cache.all("g").mapNotNull { json -> runCatching { parseSearch(json, "") }.getOrNull()?.takeIf { it.isNotEmpty() } }
            savedMatches(lists, query, { it.urlKey }, { it.name }, { it.article })
        }
    }

    /** Товари категорії у порядку сайту. */
    suspend fun categoryProducts(uid: String, pageSize: Int = 60): List<ProductSummary> =
        parseSearch(client.graphql(buildCategoryProductsBody(uid, pageSize.toUInt()), lang), "").also(seen::add)

    /** «Схожі товари»: та сама категорія сайту ([ProductDetails.similarUid]), без самого товару. */
    suspend fun similar(p: ProductDetails): List<ProductSummary> =
        p.similarUid?.let { similarOf(categoryProducts(it, SIMILAR_LIMIT + 1), p.id) }.orEmpty()

    @Volatile private var menuCache: List<MenuSection>? = null

    /** Меню каталогу з головної сторінки сайту (розділ → група → пункт); тримаємо до кінця сесії. */
    suspend fun siteMenu(): List<MenuSection> = menuCache ?: run {
        val html = client.getHtml(homeUrl(lang))
        // Сторінка ~0,5 МБ — розбираємо не в головному потоці.
        val menu = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { parseSiteMenu(html) }
        if (menu.isEmpty()) throw IllegalStateException("Сайт не віддав меню каталогу")
        // Збережене меню — лише показати, поки сайт віддає свіже: до кінця сесії тримаємо свіже.
        if (kotlinx.coroutines.currentCoroutineContext()[SavedOnly] != null) return menu
        menu.also { menuCache = it }
    }

    /**
     * Товари пункту меню, як на сайті: категорія (`route`), категорія з фільтрами
     * (`/f/seriya:lego-ninjago`: значення шукаємо за слагом у фільтрах категорії) або бренд.
     * Що не вдалось зіставити — шукаємо за назвою пункту.
     */
    suspend fun menuProducts(path: String, title: String, pageSize: Int = 60): MenuProducts =
        siteMenuProducts(path, title, pageSize).also { seen.add(it.items) }

    private suspend fun siteMenuProducts(path: String, title: String, pageSize: Int): MenuProducts {
        PromoGoods.parse(path)?.let { return promoProducts(it) }
        if (path == EXCLUSIVE_PATH) {
            val json = client.graphql(buildFilteredProductsBody(PromoGoods.ALL_CATEGORY, listOf(EXCLUSIVE_FILTER), pageSize.toUInt()), lang)
            // Чого немає на сайті — у кінець.
            return MenuProducts(markedFirst(parseSearch(json, ""), emptyList(), badges()), parseTotalCount(json)?.toInt())
        }
        if (path == PREORDER_PATH) {
            // Сторінки немає (акцію прибрали) — порожньо, а не пошук за назвою.
            val page = parseRouteCategory(client.graphql(buildRouteBody(PREORDER_PAGE), lang)) ?: return MenuProducts(emptyList(), 0)
            return MenuProducts(categoryProducts(page.uid, maxOf(pageSize, PREORDER_LIMIT)), page.count.toInt())
        }
        val target = menuTarget(path)
        val category = target.category?.let { parseRouteCategory(client.graphql(buildRouteBody(it), lang)) }
            ?: return MenuProducts(search(title, pageSize), null)
        if (target.filters.isEmpty()) {
            return MenuProducts(withMarked(category.uid, emptyList(), categoryProducts(category.uid, pageSize)), category.count.toInt())
        }
        val options = buildFilterOptionsBody(category.uid)
        // Слаги сайт будує з російських назв значень, тому спершу — відповідь магазину ru.
        val ru = client.graphql(options, Lang.RU)
        val filters = resolveMenuFilters(listOf(ru), target.filters)
            ?: resolveMenuFilters(listOf(ru, client.graphql(options, lang)), target.filters)
            ?: return MenuProducts(search(title, pageSize), null)
        val json = client.graphql(buildFilteredProductsBody(category.uid, filters, pageSize.toUInt()), lang)
        return MenuProducts(withMarked(category.uid, filters, parseSearch(json, "")), parseTotalCount(json)?.toInt())
    }

    /** Товари акції мережі ([PromoGoods]): усі сторінки ТМ, далі — лише ті, що підходять за знижкою. */
    private suspend fun promoProducts(goods: PromoGoods): MenuProducts {
        val ids = goods.brandIds(client.graphql(PromoGoods.BRANDS_BODY, lang))
        if (ids.isEmpty()) return MenuProducts(goods.named(goods.brands.take(3).flatMap { search(it) }), null)
        val base = buildFilteredProductsBody(goods.categoryUid, listOf(uniffi.chudo_core.ResolvedFilter("torgovaya_marka", ids)), SearchPages.SIZE.toUInt())
        val first = client.graphql(SearchPages.body(base, 1), lang)
        val total = SearchPages.total(first) ?: 0
        val last = minOf(SearchPages.pages(total), goods.maxPages)
        val rest = (2..last).chunked(SearchPages.PARALLEL).flatMap { pages ->
            kotlinx.coroutines.coroutineScope { pages.map { p -> async { client.graphql(SearchPages.body(base, p), lang) } }.awaitAll() }
        }
        val items = (listOf(first) + rest).flatMap { parseSearch(it, "") }.distinctBy { it.id }
        val shown = markedFirst(goods.fitting(items), emptyList(), badges())
        return MenuProducts(shown, total.takeIf { goods.percent == null })
    }

    /** Позначені товари категорії — нагору, навіть якщо на сайті вони далеко. Не вдалось спитати — лише те, що є. */
    private suspend fun withMarked(uid: String, filters: List<uniffi.chudo_core.ResolvedFilter>, items: List<ProductSummary>): List<ProductSummary> {
        val site = badges()
        val marked = coroutineScope {
            markedFilters(site, filters).map { f ->
                async {
                    try {
                        parseSearch(client.graphql(buildFilteredProductsBody(uid, filters + f, 60u), lang), "")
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

    suspend fun shops(productId: Long, region: String): List<ShopAvailability> =
        parseShops(client.getJson(shopsUrl(lang, productId, region)))

    /**
     * Цепочка поиска:
     * 1. штрихкод, который пользователь уже привязал;
     * 2. поиск по сайту как есть (артикул, название или EAN, если он в названии);
     * 3. для штрихкода: UPCitemdb → вероятные артикулы → поиск каждого;
     * 4. для штрихкода: название из UPCitemdb → поиск по тексту.
     */
    suspend fun lookup(
        raw: String,
        stock: NetAvailability? = null,
        onStep: (String) -> Unit = {},
    ): LookupResult {
        val q = classifyQuery(raw)
        val code = q.normalized
        val barcode = code.takeIf { isBarcode(q.kind) }

        barcode?.let { bc ->
            prefs.rememberedProduct(bc)?.let { return LookupResult.Single(code, bc, it, Via.Remembered) }
        }

        if (stock != null && stock.barcode == barcode) {
            val article = stock.item.article.trim()
            if (article.isNotEmpty()) {
                onStep("Шукаємо артикул $article у залишках…")
                val exact = search(article).filter { it.exactMatch }.singleOrNull()
                if (exact != null) return LookupResult.Single(code, barcode, exact.urlKey, Via.StockArticle)
            }
            onStep("Шукаємо «$code» на сайті…")
            val exact = search(code).filter { it.exactMatch }.singleOrNull()
            if (exact != null) return LookupResult.Single(code, barcode, exact.urlKey, Via.Direct)
            // Артикула в 1С немає (або за ним не знайшли) — за назвою з 1С, лише однозначний збіг.
            NameMatch.query(stock.item.name)?.let { q ->
                onStep("Шукаємо за назвою в залишках…")
                val list = search(q)
                NameMatch.pick(stock.item.name, list.map { it.name to it.article })?.let { i ->
                    return LookupResult.Single(code, barcode, list[i].urlKey, Via.StockName)
                }
            }
            return LookupResult.NotFound(code, barcode, emptyList())
        }

        onStep("Шукаємо «$code» на сайті…")
        pick(code, barcode, search(code), Via.Direct)?.let { return it }
        if (barcode == null) return LookupResult.NotFound(code, null, emptyList())

        onStep("Сайт не знає штрихкодів — шукаємо у відкритій базі…")
        val upc = runCatching { client.getExternal(upcLookupUrl(barcode)) }.getOrNull()
            ?: return LookupResult.NotFound(code, barcode, emptyList())

        val articles = upcCandidates(upc, barcode, 4u)
        for (article in articles) {
            onStep("Пробуємо артикул $article…")
            pick(code, barcode, search(article), Via.UpcArticle(article))?.let { return it }
        }

        upcTitle(upc)?.let { title ->
            onStep("Шукаємо за назвою…")
            val short = title.split(' ').take(6).joinToString(" ")
            pick(code, barcode, search(short), Via.UpcTitle(title))?.let { return it }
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
