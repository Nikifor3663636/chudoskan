package ua.chudo.shared.data

import ua.chudo.shared.core.Price
import ua.chudo.shared.core.ProductSummary
import ua.chudo.shared.core.Spec

/** Мітки картки товару в порядку сайту. */
enum class CardLabel(val title: String) { NEW("Новинка"), PROMO("Акція"), HIT("Хіт") }

/** Мітки з сайту; «Новинка» — ще й якщо товар у новинках мережі (адмінка). */
fun cardLabels(site: List<String>, highlightNew: Boolean = false): List<CardLabel> {
    val titles = site.toSet() + if (highlightNew) setOf(CardLabel.NEW.title) else emptySet()
    return CardLabel.entries.filter { it.title in titles }
}

/** «Схожі товари»: без самого товару й повторів, не більше [limit]. */
fun similarOf(list: List<ProductSummary>, selfId: Long, limit: Int = SIMILAR_LIMIT): List<ProductSummary> =
    list.filter { it.id != selfId }.distinctBy { it.id }.take(limit)

const val SIMILAR_LIMIT = 12

/** Скільки характеристик видно до «Всі характеристики» (як на сайті). */
const val SPECS_SHORT = 4

fun visibleSpecs(specs: List<Spec>, expanded: Boolean): List<Spec> = if (expanded) specs else specs.take(SPECS_SHORT)

/** Ціна інтернет-магазину: поточна [price] і звичайна [old], яку сайт закреслює під час акції. */
data class InternetPrice(val price: Double, val old: Double? = null, val discount: Double = 0.0)

/** Ціна сайту; звичайна вища за поточну — акція. Нуль чи немає — `null`. */
fun Price?.internet(): InternetPrice? = this?.takeIf { it.finalPrice > 0 }?.let {
    InternetPrice(it.finalPrice, it.regularPrice.takeIf { r -> r > it.finalPrice + 0.001 }, it.discountPercent)
}

/** Ціна інтернет-магазину — як на сайті; сайт ціни не дав — з 1С («Розничная И»), без закресленої. */
fun internetPrice(site: Price?, oneC: Double?): InternetPrice? =
    site.internet() ?: oneC?.takeIf { it > 0 }?.let { InternetPrice(it) }
