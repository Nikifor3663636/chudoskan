package ua.chudo.shared.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import ua.chudo.shared.core.ProductSummary
import ua.chudo.shared.core.ResolvedFilter
import ua.chudo.shared.core.StockStatus

/**
 * Мітки сайту, яких GraphQL не віддає (`product_labels` завжди порожній): «ЕКСКЛЮЗИВ», «Передзамовлення»
 * і акції брендів «1+1=3» / «2=3». «Ексклюзив» — товари з характеристикою «Тип: Ексклюзив».
 * «Передзамовлення» — товари сторінки акції сайту. Акцію бренду беремо зі сторінки бренду:
 * є там мітка — показуємо, зняли (акція скінчилась) — зникає й у нас.
 */
data class BrandPromo(
    val brand: String,
    /** «1+1=3» або «2=3» — текст із сайту. */
    val short: String,
    /** «Третій у подарунок». */
    val description: String,
    /** Мітка лише на товарах без знижки (так зараз у Trefl). */
    val fullPriceOnly: Boolean,
    val ids: Set<Long>,
)

data class SiteBadges(
    val exclusive: Set<Long> = emptySet(),
    val promos: List<BrandPromo> = emptyList(),
    /** Коли востаннє все прочитано із сайту. */
    val at: Long = 0,
    val preorder: Set<Long> = emptySet(),
) {
    fun isExclusive(id: Long) = id in exclusive

    fun isPreorder(id: Long) = id in preorder

    fun promo(id: Long, discounted: Boolean): BrandPromo? =
        promos.firstOrNull { id in it.ids && !(it.fullPriceOnly && discounted) }

    /** Давно не перевіряли — акція могла скінчитись, тож краще без мітки. «Ексклюзив» не старіє. */
    fun fresh(now: Long): SiteBadges =
        if (now - at in 0..PROMO_KEEP_MS) this else copy(promos = emptyList(), preorder = emptySet())

    fun encode(): String = buildList {
        add("$at")
        add(exclusive.joinToString(","))
        promos.forEach { add(listOf(it.brand, it.short, it.description, if (it.fullPriceOnly) "1" else "0", it.ids.joinToString(",")).joinToString("\t")) }
        add("preorder\t${preorder.joinToString(",")}")
    }.joinToString("\n")

    companion object {
        const val PROMO_KEEP_MS = 2 * 24 * 3_600_000L
        const val REFRESH_MS = 6 * 3_600_000L

        private fun ids(s: String) = s.split(',').mapNotNull { it.toLongOrNull() }.toSet()

        fun decode(s: String?): SiteBadges {
            val lines = s?.split('\n') ?: return SiteBadges()
            val at = lines[0].toLongOrNull() ?: return SiteBadges()
            val preorder = lines.firstOrNull { it.startsWith("preorder\t") }?.substringAfter('\t').orEmpty()
            return SiteBadges(
                ids(lines.getOrElse(1) { "" }),
                lines.drop(2).mapNotNull { l ->
                    l.split('\t').takeIf { it.size == 5 }?.let { BrandPromo(it[0], it[1], it[2], it[3] == "1", ids(it[4])) }
                },
                at,
                ids(preorder),
            )
        }
    }
}

internal fun ProductSummary.discounted() = price?.let { it.finalPrice < it.regularPrice } ?: false

/** Скільки товарів брендових акцій (1+1=3) піднімаємо в категорії понад її першу сторінку. */
internal const val PROMO_FIRST = 20

/** Запити «та сама категорія, лише позначені»: ексклюзиви й бренди з акцією. Фільтр, що вже є в пункту меню, не дублюємо. */
internal fun markedFilters(badges: SiteBadges, filters: List<ResolvedFilter>): List<ResolvedFilter> = listOfNotNull(
    EXCLUSIVE_FILTER.takeIf { badges.exclusive.isNotEmpty() },
    PROMO_BRANDS.filter { (brand, _) -> badges.promos.any { it.brand == brand } }.map { it.second }
        .takeIf { it.isNotEmpty() }?.let { ResolvedFilter("torgovaya_marka", it) },
).filter { f -> filters.none { it.code == f.code } }

/**
 * Каталог: спершу «Ексклюзив», далі 1+1=3 / 2=3, новинки, хіти, знижки, решта — у порядку сайту.
 * [marked] — позначені товари категорії, яких може не бути на першій сторінці. Чого немає на сайті — нагору не піднімаємо.
 */
internal fun markedFirst(items: List<ProductSummary>, marked: List<ProductSummary>, badges: SiteBadges): List<ProductSummary> {
    fun rank(p: ProductSummary) = when {
        p.stock == StockStatus.OUT_OF_STOCK -> 5
        badges.isExclusive(p.id) -> 0
        badges.promo(p.id, p.discounted()) != null -> 1
        CardLabel.NEW.title in p.labels -> 2
        CardLabel.HIT.title in p.labels -> 3
        p.discounted() -> 4
        else -> 5
    }
    val known = items.map { it.id }.toSet()
    val extra = marked.filter { it.id !in known && rank(it) <= 1 }.distinctBy { it.id }
    val (exclusive, promo) = extra.partition { rank(it) == 0 }
    return (items + exclusive + promo.take(PROMO_FIRST)).sortedBy(::rank)
}

/** Бренди, для яких на сайті зроблено акційні мітки: слаг сторінки й значення фільтра `torgovaya_marka`. */
internal val PROMO_BRANDS = listOf("lukky" to "9259", "trefl" to "9776", "carioca" to "9291")
/** Значення характеристики «Тип» (`tip`) — «Ексклюзив». */
private const val EXCLUSIVE_OPTION = "41486"
internal val EXCLUSIVE_FILTER = ResolvedFilter("tip", listOf(EXCLUSIVE_OPTION))

/** Розділ каталогу «Ексклюзиви»: у меню сайту його немає, збираємо за міткою. Адреса — для екрана списку товарів. */
const val EXCLUSIVE_TITLE = "Ексклюзиви"
const val EXCLUSIVE_PATH = "exclusive:"

/** Розділ каталогу «Передзамовлення»: товари сторінки акції сайту, де все — під передзамовлення. Чого немає на тій сторінці — не показуємо. */
const val PREORDER_TITLE = "Передзамовлення"
const val PREORDER_PATH = "preorder:"
internal const val PREORDER_PAGE = "national-promo/novinki-f-brend-lego.html"
/** Сторінка сайту — по 24; беремо всі одразу, а не «перші 60». */
internal const val PREORDER_LIMIT = 200

/** Що видно на сторінці бренду. [short] = null — мітки немає; [sure] — далі сторінки можна не дивитись. */
internal data class BrandPage(val short: String?, val description: String, val fullPriceOnly: Boolean, val sure: Boolean)

/** Розбирає список товарів сторінки бренду; `null` — товарів немає (сторінка змінилась чи це не вона). */
internal fun parseBrandPage(html: String): BrandPage? {
    val cards = html.split("\"product-image-container product-image-container-").drop(1).map { it.substringBefore("</a>") }
    if (cards.isEmpty()) return null
    fun text(card: String, cls: String) = card.substringAfter("class=\"$cls\">", "").substringBefore('<').trim()
    fun sale(card: String) = "%</span>" in card
    val marked = cards.filter { text(it, "cho-badge__short").isNotEmpty() }
    val first = marked.firstOrNull()
    return BrandPage(
        short = first?.let { text(it, "cho-badge__short") },
        description = first?.let { text(it, "cho-badge__desc") }.orEmpty(),
        fullPriceOnly = marked.isNotEmpty() && marked.none(::sale) && cards.any(::sale),
        // Самі товари зі знижкою без мітки ще нічого не кажуть: мітка може бути лише на товарах без знижки.
        sure = marked.isNotEmpty() || cards.any { !sale(it) },
    )
}

internal fun badgeIdsBody(attribute: String, option: String) =
    """{"query":"{products(filter:{$attribute:{eq:\"$option\"}},pageSize:300){items{id}}}"}"""

internal fun preorderRouteBody() =
    """{"query":"query(${'$'}u:String!){route(url:${'$'}u){__typename ... on CategoryTree{uid product_count}}}","variables":{"u":"$PREORDER_PAGE"}}"""

internal fun preorderIdsBody(uid: String) =
    """{"query":"query(${'$'}c:String!,${'$'}n:Int!){products(filter:{category_uid:{eq:${'$'}c}},pageSize:${'$'}n){items{id}}}","variables":{"c":"$uid","n":$PREORDER_LIMIT}}"""

/** Номери товарів із відповіді; `null` — сайт не віддав список. */
internal fun parseBadgeIds(json: String): Set<Long>? =
    if ("\"items\"" !in json) null
    else Regex("\"id\"\\s*:\\s*(\\d+)").findAll(json).mapNotNull { it.groupValues[1].toLongOrNull() }.toSet()

/** uid категорії зі сторінки передзамовлення; `null` — сторінки немає. */
internal fun parseRouteUid(json: String): String? =
    Regex("\"uid\"\\s*:\\s*\"([^\"]+)\"").find(json)?.groupValues?.get(1)?.takeIf { it.isNotEmpty() }

class SiteBadgesStore(
    private val load: () -> String?,
    private val save: (String) -> Unit,
    private val html: suspend (String) -> String,
    private val graphql: suspend (String) -> String,
    now: Long,
) {
    private var saved = SiteBadges.decode(runCatching(load).getOrNull())
    private val _state = MutableStateFlow(saved.fresh(now))
    val state: StateFlow<SiteBadges> = _state.asStateFlow()

    /** Раз на 6 годин читає мітки із сайту. Не вдалось — лишається те, що було (акції — не довше 2 діб). */
    suspend fun refreshIfDue(now: Long) {
        _state.value = saved.fresh(now)
        if (now - saved.at in 0 until SiteBadges.REFRESH_MS) return
        val exclusive = attempt { parseBadgeIds(graphql(badgeIdsBody("tip", EXCLUSIVE_OPTION))) }
        val preorder = attempt { preorderIds() }
        val promos = PROMO_BRANDS.map { (brand, option) -> attempt { Checked(brandPromo(brand, option)) } }
        val all = exclusive != null && preorder != null && promos.all { it != null }
        saved = SiteBadges(
            exclusive ?: saved.exclusive,
            if (promos.all { it != null }) promos.mapNotNull { it?.promo } else saved.promos,
            if (all) now else saved.at,
            preorder ?: saved.preorder,
        )
        _state.value = saved.fresh(now)
        runCatching { save(saved.encode()) }
    }

    private class Checked(val promo: BrandPromo?)

    /** Товари сторінки акції; сторінки немає — порожній список, а не стара мітка. */
    private suspend fun preorderIds(): Set<Long> {
        val json = graphql(preorderRouteBody())
        if ("\"route\"" !in json) error("Немає відповіді route")
        val uid = parseRouteUid(json) ?: return emptySet()
        return parseBadgeIds(graphql(preorderIdsBody(uid))) ?: error("Немає списку передзамовлень")
    }

    private suspend fun brandPromo(brand: String, option: String): BrandPromo? {
        for (n in 1..2) {
            val body = html("https://chudo-ostriv.com.ua/ua/brands/$brand" + if (n > 1) "?p=$n" else "")
            val page = withContext(Dispatchers.Default) { parseBrandPage(body) } ?: error("Сторінка бренду без товарів")
            if (page.short != null) {
                val ids = parseBadgeIds(graphql(badgeIdsBody("torgovaya_marka", option))) ?: error("Немає списку товарів бренду")
                return BrandPromo(brand, page.short, page.description, page.fullPriceOnly, ids)
            }
            if (page.sure) return null
        }
        return null
    }

    private suspend fun <T> attempt(block: suspend () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
