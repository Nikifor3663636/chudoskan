package ua.chudo.shared.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ua.chudo.shared.core.ProductSummary

/**
 * Товари акції мережі. Переліку артикулів у таблиці немає, тож підбираємо на сайті: ТМ акції,
 * а поки вона діє — лише товари зі знижкою, ще й у межах «від 18% до 43%», якщо так написано в умовах.
 * [saleOnly] = false — усі товари ТМ: акція завершилась або діє на весь асортимент (1+1=3).
 */
data class PromoGoods(val brands: List<String>, val saleOnly: Boolean, val percent: IntRange? = null) {
    /** Адреса списку для екрана каталогу: «promo:sale:18-43:LUKKY|Maisto». */
    val path: String
        get() = "$PREFIX${if (saleOnly) "sale" else "all"}:${percent?.let { "${it.first}-${it.last}" }.orEmpty()}:${brands.joinToString("|")}"

    val categoryUid: String get() = if (saleOnly) SALE_CATEGORY else ALL_CATEGORY

    /** Скільки сторінок по [SearchPages.SIZE] брати щонайбільше. */
    val maxPages: Int get() = if (saleOnly) 6 else 2

    /** Номери ТМ на сайті з відповіді на [BRANDS_BODY]. «GLO-UP» — це й «GLO-UP Girls». */
    fun brandIds(response: String): List<String> {
        val options = Json.parseToJsonElement(response).jsonObject.getValue("data").jsonObject.getValue("products").jsonObject
            .getValue("aggregations").jsonArray.map { it.jsonObject }
            .firstOrNull { it.getValue("attribute_code").jsonPrimitive.content == "torgovaya_marka" }
            ?.getValue("options")?.jsonArray.orEmpty()
            .map { it.jsonObject }.map { plain(it.getValue("label").jsonPrimitive.content) to it.getValue("value").jsonPrimitive.content }
        return brands.map(::plain).filter { it.isNotEmpty() }.flatMap { b ->
            options.filter { it.first == b }.ifEmpty { options.filter { b.length >= 5 && it.first.startsWith(b) } }
        }.map { it.second }.distinct()
    }

    /** Лише знижки з умов акції (сайт округлює — ±1%). Жодної такої — усі товари ТМ зі знижкою. */
    fun fitting(items: List<ProductSummary>): List<ProductSummary> {
        val range = percent ?: return items
        return items.filter { (it.price?.discountPercent ?: 0.0) in (range.first - 1.0)..(range.last + 1.01) }.ifEmpty { items }
    }

    /** ТМ немає серед фільтрів сайту — з пошуку за назвою беремо лише товари, де вона є в назві. */
    fun named(items: List<ProductSummary>): List<ProductSummary> =
        items.filter { p -> brands.any { plain(it) in plain(p.name) } }.distinctBy { it.id }

    companion object {
        private const val PREFIX = "promo:"

        /** Категорії сайту «Акційний» і «Іграшки» (весь асортимент). */
        private const val SALE_CATEGORY = "NTQ5"
        internal const val ALL_CATEGORY = "MzA="
        const val BRANDS_BODY =
            """{"query":"{products(filter:{category_uid:{eq:\"MzA=\"}},pageSize:1){aggregations{attribute_code options{label value}}}}"}"""

        /** Українські назви ТМ у темах акцій → як на сайті. */
        private val NAMES = mapOf("лего" to "LEGO", "слюбан" to "Sluban", "стратег" to "Стратег", "наша сила" to "Наша Сила")
        private val MORE = Regex("\\s+та ще \\d+\\s*$")
        private val LATIN = Regex("[A-Za-z][A-Za-z-]{2,}")
        private val RANGE = Regex("від\\s*(\\d+)\\s*%\\s*до\\s*(\\d+)\\s*%")
        private val ONE = Regex("(\\d+)\\s*%")
        private val WHOLE = Regex("1\\+1=3|2=3|трьох товарів|[ву]сі товари|весь асортимент")

        internal fun plain(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

        fun parse(path: String): PromoGoods? {
            if (!path.startsWith(PREFIX)) return null
            val (kind, percent, brands) = path.removePrefix(PREFIX).split(":", limit = 3).takeIf { it.size == 3 } ?: return null
            val range = percent.split("-").mapNotNull(String::toIntOrNull).takeIf { it.size == 2 }?.let { it[0]..it[1] }
            return PromoGoods(brands.split("|").filter(String::isNotBlank), kind == "sale", range)
        }

        /** Що показати за кнопкою «Товари акції»; невідомо, які ТМ (квест тощо), — null, кнопки немає. */
        fun of(c: PromoCampaign, all: List<PromoCampaign>): PromoGoods? {
            val brands = split(c.brand).ifEmpty { fromTitle(c.title) }.ifEmpty { fromSupplier(c.title, all) }
            if (brands.isEmpty()) return null
            val terms = c.details.firstOrNull { it.first == "Умови" }?.second.orEmpty().lowercase()
            val running = c.status == "Діє" || c.status == "Розпродаж залишків"
            val saleOnly = running && !WHOLE.containsMatchIn("${c.title} $terms".lowercase())
            val percent = if (!saleOnly || "знижк" !in terms) null else RANGE.find(terms)?.let { it.groupValues[1].toInt()..it.groupValues[2].toInt() }
                ?: ONE.find(terms)?.let { it.groupValues[1].toInt()..it.groupValues[1].toInt() }
            return PromoGoods(brands, saleOnly, percent)
        }

        private fun split(brand: String) = brand.replace(MORE, "").split(",").map(String::trim).filter(String::isNotEmpty)

        private fun fromTitle(title: String): List<String> {
            val t = title.lowercase()
            return (NAMES.filterKeys { it in t }.values + LATIN.findAll(title).map { it.value }).distinct()
        }

        /** «Акція Тойдіко 03.12» без ТМ — ТМ інших акцій того самого постачальника. */
        private fun fromSupplier(title: String, all: List<PromoCampaign>): List<String> {
            val t = plain(title)
            return all.filter { o -> plain(o.supplier.substringBefore(',')).let { it.length >= 4 && it in t } }
                .flatMap { split(it.brand) }.distinctBy(::plain)
        }
    }
}
