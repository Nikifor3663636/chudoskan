package ua.chudo.shared.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Порядок «Новинок», як на сайті. [POPULAR] сервер ставить сам, тому окремо його не передаємо. */
enum class HighlightSort(val key: String, val title: String) {
    POPULAR("popular", "Популярні"),
    ADDED("added", "Нові"),
    NAME("name", "За алфавітом"),
    CHEAP("cheap", "Спершу дешевші"),
    EXPENSIVE("expensive", "Спершу дорожчі");

    /** Ці два вибирають у шторці «Ціна», окремих чипів для них немає. */
    val byPrice: Boolean get() = this == CHEAP || this == EXPENSIVE
}

/** Підпис чипа «Ціна» разом із порядком: «Спершу дешевші · до 500 ₴». */
fun priceChipLabel(price: PriceRange, sort: HighlightSort): String =
    if (!sort.byPrice) price.label else if (price.any) sort.title else "${sort.title} · ${price.label}"

/** Найменша й найбільша ціна «Новинок» — межі повзунка. */
@Serializable
data class PriceBounds(val lo: Double? = null, val hi: Double? = null) {
    /** Цілі гривні, щоб крайні товари теж входили; `null` — цін немає або вона одна. */
    fun whole(): IntRange? {
        val from = kotlin.math.floor(lo ?: return null).toInt()
        val to = kotlin.math.ceil(hi ?: return null).toInt()
        return if (from < to) from..to else null
    }
}

/** Вибрана ціна «від — до»; `null` — без межі. */
data class PriceRange(val from: Int? = null, val to: Int? = null) {
    val any: Boolean get() = from == null && to == null

    /** Підпис чипа. */
    val label: String
        get() = when {
            from != null && to != null -> "$from–$to ₴"
            from != null -> "від $from ₴"
            to != null -> "до $to ₴"
            else -> "Ціна"
        }

    companion object {
        /** З полів «від» і «до»: переплутані міняємо місцями, край діапазону — без межі. */
        fun of(from: String, to: String, all: IntRange): PriceRange {
            val a = (from.toIntOrNull() ?: all.first).coerceIn(all)
            val b = (to.toIntOrNull() ?: all.last).coerceIn(all)
            return PriceRange(minOf(a, b).takeIf { it > all.first }, maxOf(a, b).takeIf { it < all.last })
        }
    }
}

@Serializable
data class ProductHighlight(
    val kind: String,
    val barcode: String,
    val article: String,
    val name: String,
    @SerialName("starts_on") val startsOn: String? = null,
    @SerialName("ends_on") val endsOn: String? = null,
    @SerialName("promo_price") val promoPrice: Double? = null,
    /** Ціна на сайті; стара — лише коли є знижка. */
    @SerialName("site_price") val sitePrice: Double? = null,
    @SerialName("site_old_price") val siteOldPrice: Double? = null,
) {
    /** Стара ціна, якщо вона справді вища за теперішню. */
    val oldPrice: Double? get() = siteOldPrice?.takeIf { old -> sitePrice != null && old > sitePrice + 0.001 }

    /** Знижка у відсотках, як на сайті: дріб відкидаємо при показі. */
    val discount: Double get() = oldPrice?.let { (it - (sitePrice ?: it)) / it * 100 } ?: 0.0

    val label: String
        get() = if (kind == "new") "Новинка" else promoPrice?.let { "Акція · $it грн" } ?: "Акція"
}
